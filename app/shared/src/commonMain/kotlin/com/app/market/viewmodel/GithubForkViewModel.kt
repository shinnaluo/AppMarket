package com.app.market.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.market.domain.model.github.GithubFork
import com.app.market.domain.repository.GithubForkRepository
import com.app.market.platform.UiPlatform
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class GithubForkUiState(
    val loading: Boolean = false,
    val forks: List<GithubFork> = emptyList(),
    val checked: Boolean = false,
    val error: String? = null,
)

/** GitHub 页的「Fork 项目跟进」子页：列自家 fork 与上游的提交差。 */
class GithubForkViewModel(
    private val repo: GithubForkRepository,
    private val uiPlatform: UiPlatform,
) : ViewModel() {

    val token: StateFlow<String> = repo.token

    private val _uiState = MutableStateFlow(GithubForkUiState())
    val uiState: StateFlow<GithubForkUiState> = _uiState.asStateFlow()

    private var job: kotlinx.coroutines.Job? = null

    init {
        // 只铺上次的 fork 对比结果：切到这一页不自动联网对比，
        // 要刷新由用户下拉或点右上角按钮；设置里开了「进入页面自动刷新」才自动跑。
        viewModelScope.launch {
            val cached = runCatching { repo.cachedForks() }.getOrDefault(emptyList())
            if (cached.isNotEmpty() && _uiState.value.forks.isEmpty()) {
                _uiState.value = GithubForkUiState(forks = cached.sortedForDisplay(), checked = true)
            }
        }
    }

    /** 输入框草稿放在 ViewModel 里，避免列表重组时把没保存的内容清掉。 */
    private val _tokenDraft = MutableStateFlow("")
    val tokenDraft: StateFlow<String> = _tokenDraft.asStateFlow()

    /** 保存结果提示（成功/失败），保存后不清空输入框。 */
    private val _tokenMessage = MutableStateFlow<String?>(null)
    val tokenMessage: StateFlow<String?> = _tokenMessage.asStateFlow()

    /** 快进/一键快进的进度提示。 */
    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    /** Fork 列表的筛选档位与关键词：放 ViewModel 里，切子页不丢。 */
    private val _filter = MutableStateFlow(0)
    val filter: StateFlow<Int> = _filter.asStateFlow()

    private val _keyword = MutableStateFlow("")
    val keyword: StateFlow<String> = _keyword.asStateFlow()

    fun setFilter(index: Int) {
        _filter.value = index
    }

    fun setKeyword(value: String) {
        _keyword.value = value
    }

    private val _forwarding = MutableStateFlow<Set<String>>(emptySet())
    val forwarding: StateFlow<Set<String>> = _forwarding.asStateFlow()

    private val _packing = MutableStateFlow<Set<String>>(emptySet())
    val packing: StateFlow<Set<String>> = _packing.asStateFlow()

    /** 触发打包并轮询最近一次运行状态；状态文字回写到列表卡片。 */
    fun triggerPackage(fork: GithubFork) {
        val id = "${fork.owner}/${fork.repo}"
        viewModelScope.launch {
            _packing.value = _packing.value + id
            _actionMessage.value = "正在触发 $id 的打包工作流…"
            val result = repo.triggerPackage(fork)
            _actionMessage.value = result.fold(
                onSuccess = { "已触发 $id 打包，正在等运行结果" },
                onFailure = { "触发 $id 打包失败：${it.message}" },
            )
            if (result.isSuccess) {
                for (round in 1..6) {
                    kotlinx.coroutines.delay(10_000)
                    val refreshed = repo.refreshPackage(fork).getOrNull() ?: continue
                    _uiState.update { state ->
                        state.copy(
                            forks = state.forks.map {
                                if (it.repoUrl == refreshed.repoUrl) {
                                    it.copy(packStatus = refreshed.packStatus, packUrl = refreshed.packUrl)
                                } else {
                                    it
                                }
                            },
                        )
                    }
                    val status = refreshed.packStatus
                    if (status == "成功" || status == "失败") {
                        _actionMessage.value = "$id 打包${status}"
                        break
                    }
                    if (round == 6) _actionMessage.value = "$id 还在打包，稍后可在 GitHub 查看"
                }
            }
            _packing.value = _packing.value - id
        }
    }

    /** 只刷新打包状态，不触发。 */
    fun refreshPackages() {
        viewModelScope.launch {
            _uiState.value.forks.forEach { fork ->
                repo.refreshPackage(fork).getOrNull()?.let { refreshed ->
                    _uiState.update { state ->
                        state.copy(forks = state.forks.map { if (it.repoUrl == refreshed.repoUrl) it.copy(packStatus = refreshed.packStatus, packUrl = refreshed.packUrl) else it })
                    }
                }
            }
        }
    }

    fun fastForward(fork: GithubFork) {
        viewModelScope.launch {
            val id = "${fork.owner}/${fork.repo}"
            _forwarding.value = _forwarding.value + id
            _actionMessage.value = "正在快进 $id…"
            val result = repo.fastForward(fork)
            _forwarding.value = _forwarding.value - id
            result.fold(
                onSuccess = {
                    _actionMessage.value = "已把 $id 快进到上游最新提交"
                    markForwarded(fork)
                    scheduleRecheck()
                },
                onFailure = { _actionMessage.value = "快进 $id 失败：${it.message}" },
            )
        }
    }

    /**
     * 快进成功后直接把本地这条记录判定成「与上游一致」。
     *
     * 不再立刻整轮 refresh：GitHub 的 compare 结果有缓存，紧接着回读经常还是
     * 「落后 2 个提交」，看着像没生效。写操作已经成功，以本地为准更可靠。
     */
    private fun markForwarded(fork: GithubFork) {
        val id = "${fork.owner}/${fork.repo}"
        _uiState.update { state ->
            state.copy(
                forks = state.forks.map { current ->
                    if ("${current.owner}/${current.repo}" == id) {
                        current.copy(behindBy = 0, aheadBy = 0, status = "identical", error = null)
                    } else {
                        current
                    }
                }.sortedForDisplay(),
            )
        }
        viewModelScope.launch { runCatching { repo.saveCachedForks(_uiState.value.forks) } }
    }

    /** 把所有「可快进」的 fork 依次推上去。 */
    fun fastForwardAll() {
        val targets = _uiState.value.forks.filter { it.canFastForward }
        if (targets.isEmpty()) {
            _actionMessage.value = "没有可快进的 fork"
            return
        }
        viewModelScope.launch {
            var ok = 0
            var failed = 0
            for (fork in targets) {
                val id = "${fork.owner}/${fork.repo}"
                _forwarding.value = _forwarding.value + id
                _actionMessage.value = "快进中 ${ok + failed + 1}/${targets.size}：$id"
                repo.fastForward(fork).fold(
                    onSuccess = {
                        ok++
                        markForwarded(fork)
                    },
                    onFailure = { failed++ },
                )
                _forwarding.value = _forwarding.value - id
            }
            _actionMessage.value = "快进完成：成功 $ok，失败 $failed"
            if (ok > 0) scheduleRecheck()
        }
    }

    /** 单条重试：只重算失败的那一条，不动其它已成功的结果。 */
    fun retry(fork: GithubFork) {
        val id = "${fork.owner}/${fork.repo}"
        if (id in _forwarding.value) return
        viewModelScope.launch {
            _forwarding.value = _forwarding.value + id
            val result = repo.compareOne(fork)
            _forwarding.value = _forwarding.value - id
            result.onSuccess { refreshed ->
                _uiState.update { state ->
                    state.copy(
                        forks = state.forks.map {
                            if ("${it.owner}/${it.repo}" == id) {
                                it.copy(
                                    behindBy = refreshed.behindBy,
                                    aheadBy = refreshed.aheadBy,
                                    status = refreshed.status,
                                    error = refreshed.error,
                                )
                            } else {
                                it
                            }
                        }.sortedForDisplay(),
                    )
                }
                runCatching { repo.saveCachedForks(_uiState.value.forks) }
                _actionMessage.value = if (refreshed.error == null) {
                    "已重新对比 $id"
                } else {
                    "重试仍失败：${refreshed.error}"
                }
            }.onFailure { _actionMessage.value = "重试 $id 失败：${it.message}" }
        }
    }

    /**
     * 快进成功后延迟强制重查一遍：
     * GitHub 的 compare 有服务端缓存，紧接着查还是旧值，等几秒再拉才会返回一致。
     */
    private fun scheduleRecheck() {
        viewModelScope.launch {
            kotlinx.coroutines.delay(8_000)
            refresh()
        }
    }

    fun clearActionMessage() {
        _actionMessage.value = null
    }

    fun editTokenDraft(value: String) {
        _tokenDraft.value = value
        _tokenMessage.value = null
    }

    fun saveToken(value: String) {
        val token = value.trim()
        if (token.isEmpty()) {
            _tokenMessage.value = "令牌不能为空"
            return
        }
        viewModelScope.launch {
            runCatching { repo.setToken(token) }
                .onSuccess {
                    _tokenMessage.value = "已保存，开始校验…"
                    refresh()
                }
                .onFailure { _tokenMessage.value = "保存失败：${it.message}" }
        }
    }

    fun clearToken() {
        viewModelScope.launch {
            repo.setToken("")
            _tokenDraft.value = ""
            _tokenMessage.value = "已清除本机令牌"
        }
    }

    fun refresh() {
        if (_uiState.value.loading) return
        job?.cancel()
        job = viewModelScope.launch {
            _uiState.update { it.copy(loading = true, error = null) }
            uiPlatform.showCheckProgress("Fork 检测中", "正在对比 fork 与上游…", 0, 0)
            var reported = false
            try {
                repo.forks { done, total ->
                    uiPlatform.showCheckProgress("Fork 检测中", "已完成 $done/$total 个 fork", done, total)
                }
                    .onSuccess { forks ->
                        val sorted = forks.sortedForDisplay()
                        _uiState.value = GithubForkUiState(
                            loading = false,
                            forks = sorted,
                            checked = true,
                        )
                        runCatching { repo.saveCachedForks(sorted) }
                        reported = true
                        val ahead = sorted.count { it.canFastForward }
                        uiPlatform.showCheckResult(
                            "Fork 检测完成",
                            if (ahead > 0) "全部 ${sorted.size} · $ahead 个可快进" else "全部 ${sorted.size} 都已一致",
                            6,
                        )
                        // 列表里直接带上打包状态，不用再手动点「刷新打包状态」
                        if (sorted.isNotEmpty()) refreshPackages()
                    }
                    .onFailure { error ->
                        _uiState.value = GithubForkUiState(
                            loading = false,
                            forks = _uiState.value.forks,
                            checked = true,
                            error = error.message ?: "检查失败",
                        )
                    }
            } finally {
                _uiState.update { it.copy(loading = false) }
                if (!reported) uiPlatform.clearCheckProgress()
            }
        }
    }

    fun openUrl(url: String) {
        uiPlatform.openUrl(url)
    }

    /**
     * 列表顺序：
     * 1) 需要跟进的（落后上游，含可快进和需手动合并）在最前，按落后提交数从多到少；
     * 2) 不需要跟进的（已一致、领先上游）在后，按领先上游提交数从多到少；
     * 3) 检查失败的垫底；
     * 同一档内再按仓库名兜底，保证每次刷新的顺序固定。
     */
    private fun List<GithubFork>.sortedForDisplay(): List<GithubFork> = sortedWith(
        compareBy<GithubFork> { fork ->
            when {
                fork.error != null -> 2
                fork.behindBy > 0 -> 0
                else -> 1
            }
        }
            .thenByDescending { if (it.error == null && it.behindBy > 0) it.behindBy else 0 }
            .thenByDescending { if (it.error == null && it.behindBy <= 0) it.aheadBy else 0 }
            .thenBy { "${it.owner}/${it.repo}".lowercase() }
    )
}
