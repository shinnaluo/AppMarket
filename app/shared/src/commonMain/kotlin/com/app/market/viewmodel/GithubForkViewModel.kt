package com.app.market.viewmodel

import com.app.market.resources.Res
import com.app.market.resources.pack_state_failed
import com.app.market.resources.pack_state_success
import com.app.market.resources.fork_err_http
import com.app.market.resources.fork_err_no_workflow
import com.app.market.resources.fork_err_forbidden
import com.app.market.resources.fork_err_token
import org.jetbrains.compose.resources.getString
import com.app.market.resources.fork_check_done
import com.app.market.resources.fork_check_failed
import com.app.market.resources.fork_check_title
import com.app.market.resources.fork_comparing
import com.app.market.resources.fork_ff_done
import com.app.market.resources.fork_ff_failed
import com.app.market.resources.fork_ff_none
import com.app.market.resources.fork_ff_progress
import com.app.market.resources.fork_ff_start
import com.app.market.resources.fork_ff_summary
import com.app.market.resources.fork_pack_all_done
import com.app.market.resources.fork_pack_all_start
import com.app.market.resources.fork_pack_none
import com.app.market.resources.fork_pack_result
import com.app.market.resources.fork_pack_start
import com.app.market.resources.fork_pack_still_running
import com.app.market.resources.fork_pack_trigger_failed
import com.app.market.resources.fork_pack_triggered
import com.app.market.resources.fork_progress_prefix
import com.app.market.resources.fork_retry_failed
import com.app.market.resources.fork_retry_ok
import com.app.market.resources.fork_retry_still_failed
import com.app.market.resources.fork_summary_ff
import com.app.market.resources.fork_summary_identical
import com.app.market.resources.token_cleared
import com.app.market.resources.token_empty
import com.app.market.resources.token_save_failed
import com.app.market.resources.token_saved_verifying

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.market.domain.model.github.GithubFork
import com.app.market.domain.model.github.PackStatus
import com.app.market.domain.model.github.RepoKind
import com.app.market.domain.repository.GithubForkRepository
import com.app.market.platform.UiPlatform
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Clock

@Immutable
data class GithubForkUiState(
    val loading: Boolean = false,
    val forks: List<GithubFork> = emptyList(),
    val checked: Boolean = false,
    val error: String? = null,
    /** 上一次对比完成的时间（毫秒），0 表示还没比过。 */
    val lastCheckedAt: Long = 0,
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
            val checkedAt = runCatching { repo.lastCheckedAt() }.getOrDefault(0L)
            if (_uiState.value.forks.isEmpty()) {
                _uiState.value = _uiState.value.copy(
                    forks = if (cached.isNotEmpty()) cached.sortedForDisplay() else _uiState.value.forks,
                    checked = cached.isNotEmpty(),
                    lastCheckedAt = checkedAt,
                )
                // 上次点过打包、App 却被关掉的：只续查这一条自己派发的运行，不碰别的仓库
                cached.filter {
                    it.packRunId > 0L &&
                        (it.packStatus == PackStatus.QUEUED || it.packStatus == PackStatus.RUNNING)
                }.forEach { fork -> launch { pollPackage(fork, quiet = true) } }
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

    /** 仓库类型筛选：0 全部 / 1 APK / 2 模块 / 3 HA，与上面几档叠加。 */
    private val _kindFilter = MutableStateFlow(0)
    val kindFilter: StateFlow<Int> = _kindFilter.asStateFlow()

    fun setKindFilter(index: Int) {
        _kindFilter.value = index
    }

    private val _forwarding = MutableStateFlow<Set<String>>(emptySet())
    val forwarding: StateFlow<Set<String>> = _forwarding.asStateFlow()

    private val _packing = MutableStateFlow<Set<String>>(emptySet())
    val packing: StateFlow<Set<String>> = _packing.asStateFlow()

    /**
     * 手动打包：按仓库类型派发工作流，之后只轮询「这次派发出来的运行」。
     *
     * 不再读「仓库最近一次运行」——push 触发的 CI、别人在网页上跑的任务都会混进来，
     * 造成没点过打包也显示成功。
     */
    fun triggerPackage(fork: GithubFork) {
        val id = "${fork.owner}/${fork.repo}"
        if (id in _packing.value) return
        viewModelScope.launch {
            _packing.value = _packing.value + id
            _actionMessage.value = getString(Res.string.fork_pack_start, id)
            repo.triggerPackage(fork).fold(
                onSuccess = { started ->
                    patchFork(started)
                    _actionMessage.value = getString(Res.string.fork_pack_triggered, id)
                    pollPackage(started)
                },
                onFailure = {
                    _actionMessage.value = getString(
                        Res.string.fork_pack_trigger_failed,
                        id,
                        packFailureReason(it.message.orEmpty()),
                    )
                },
            )
            _packing.value = _packing.value - id
        }
    }

    /**
     * 一键打包当前筛选里的 APK 类型仓库。
     *
     * 只挑类型判定为应用的（模块、HA 集成、认不出类型的都不碰），派发完各自后台轮询，
     * 不阻塞界面；结束给一句汇总。
     */
    fun packApps() {
        val targets = _uiState.value.forks.filter { fork ->
            fork.kind == RepoKind.APP && "${fork.owner}/${fork.repo}" !in _packing.value
        }
        if (targets.isEmpty()) {
            viewModelScope.launch {
                _actionMessage.value = getString(Res.string.fork_pack_none)
            }
            return
        }
        viewModelScope.launch {
            _actionMessage.value = getString(Res.string.fork_pack_all_start, targets.size)
            var ok = 0
            var failed = 0
            for (fork in targets) {
                val id = "${fork.owner}/${fork.repo}"
                _packing.value = _packing.value + id
                repo.triggerPackage(fork).fold(
                    onSuccess = { started ->
                        patchFork(started)
                        ok++
                        launch { pollPackage(started, quiet = true) }
                    },
                    onFailure = { failed++ },
                )
                _packing.value = _packing.value - id
            }
            _actionMessage.value = getString(Res.string.fork_pack_all_done, ok, failed)
        }
    }

    /**
     * 每 10 秒看一次这次运行，最多 12 分钟。
     *
     * 派发后运行可能十几秒才出现在列表里，所以 runId 还是 0 时也要继续（仓库层会按
     * 工作流 + 基线继续定位），不能一进来就退出——那正是「打包完列表不刷新」的原因。
     */
    private suspend fun pollPackage(started: GithubFork, quiet: Boolean = false) {
        val id = "${started.owner}/${started.repo}"
        var current = started
        repeat(72) { round ->
            kotlinx.coroutines.delay(10_000)
            val refreshed = repo.refreshPackage(current).getOrNull() ?: return@repeat
            // 状态没变也回写：第一次定位到 run、拿到 html_url 都靠这一步
            current = refreshed
            patchFork(current)
            if (!quiet && round % 3 == 0 && current.packStatus != PackStatus.SUCCESS &&
                current.packStatus != PackStatus.FAILED
            ) {
                _actionMessage.value = getString(Res.string.fork_pack_still_running, id)
            }
            if (current.packStatus == PackStatus.SUCCESS || current.packStatus == PackStatus.FAILED) {
                val label = getString(
                    if (current.packStatus == PackStatus.SUCCESS) {
                        Res.string.pack_state_success
                    } else {
                        Res.string.pack_state_failed
                    },
                )
                if (!quiet) _actionMessage.value = getString(Res.string.fork_pack_result, id, label)
                return
            }
        }
        if (!quiet) _actionMessage.value = getString(Res.string.fork_pack_still_running, id)
    }

    /** 单条 fork 的最新状态写回列表并落缓存，别的条目不动。 */
    private fun patchFork(updated: GithubFork) {
        _uiState.update { state ->
            state.copy(forks = state.forks.map { if (it.repoUrl == updated.repoUrl) updated else it })
        }
        viewModelScope.launch { runCatching { repo.saveCachedForks(_uiState.value.forks) } }
    }

    /** 触发失败的原因编码翻成当前语言的短句，未知就原样给出。 */
    private suspend fun packFailureReason(raw: String): String = when {
        raw.startsWith("http_401") -> getString(Res.string.fork_err_token)
        raw.startsWith("http_403") -> getString(Res.string.fork_err_forbidden)
        raw.startsWith("http_404") -> getString(Res.string.fork_err_no_workflow)
        raw.startsWith("http_") -> getString(Res.string.fork_err_http, raw.removePrefix("http_"))
        else -> raw
    }

    fun fastForward(fork: GithubFork) {
        viewModelScope.launch {
            val id = "${fork.owner}/${fork.repo}"
            _forwarding.value = _forwarding.value + id
            _actionMessage.value = getString(Res.string.fork_ff_start, id)
            val result = repo.fastForward(fork)
            _forwarding.value = _forwarding.value - id
            result.fold(
                onSuccess = {
                    _actionMessage.value = getString(Res.string.fork_ff_done, id)
                    markForwarded(fork)
                    scheduleRecheck()
                },
                onFailure = { _actionMessage.value = getString(Res.string.fork_ff_failed, id, it.message.orEmpty()) },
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
                        current.copy(
                            behindBy = 0,
                            aheadBy = 0,
                            status = "identical",
                            error = null,
                            forwardedAt = Clock.System.now().toEpochMilliseconds(),
                        )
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
            viewModelScope.launch {
                val msg = getString(Res.string.fork_ff_none)
                _actionMessage.value = msg
            }
            return
        }
        viewModelScope.launch {
            var ok = 0
            var failed = 0
            for (fork in targets) {
                val id = "${fork.owner}/${fork.repo}"
                _forwarding.value = _forwarding.value + id
                _actionMessage.value = getString(Res.string.fork_ff_progress, ok + failed + 1, targets.size, id)
                repo.fastForward(fork).fold(
                    onSuccess = {
                        ok++
                        markForwarded(fork)
                    },
                    onFailure = { failed++ },
                )
                _forwarding.value = _forwarding.value - id
            }
            _actionMessage.value = getString(Res.string.fork_ff_summary, ok, failed)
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
                _uiState.value = _uiState.value.copy(lastCheckedAt = runCatching { repo.lastCheckedAt() }.getOrDefault(0L))
                _actionMessage.value = if (refreshed.error == null) {
                    getString(Res.string.fork_retry_ok, id)
                } else {
                    getString(Res.string.fork_retry_still_failed, refreshed.error.orEmpty())
                }
            }.onFailure { _actionMessage.value = getString(Res.string.fork_retry_failed, id, it.message.orEmpty()) }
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

    fun editTokenDraft(value: String) {
        _tokenDraft.value = value
        _tokenMessage.value = null
    }

    fun saveToken(value: String) {
        val token = value.trim()
        if (token.isEmpty()) {
            viewModelScope.launch {
                val msg = getString(Res.string.token_empty)
                _tokenMessage.value = msg
            }
            return
        }
        viewModelScope.launch {
            val savedMsg = getString(Res.string.token_saved_verifying)
            runCatching { repo.setToken(token) }
                .onSuccess {
                    _tokenMessage.value = savedMsg
                    refresh()
                }
                .onFailure { _tokenMessage.value = getString(Res.string.token_save_failed, it.message.orEmpty()) }
        }
    }

    fun clearToken() {
        viewModelScope.launch {
            repo.setToken("")
            _tokenDraft.value = ""
            _tokenMessage.value = getString(Res.string.token_cleared)
        }
    }

    fun refresh() {
        if (_uiState.value.loading) return
        job?.cancel()
        job = viewModelScope.launch {
            _uiState.update { it.copy(loading = true, error = null) }
            val checkTitle = getString(Res.string.fork_check_title)
            val progressPrefix = getString(Res.string.fork_progress_prefix)
            uiPlatform.showCheckProgress(checkTitle, getString(Res.string.fork_comparing), 0, 0, SESSION)
            var reported = false
            try {
                repo.forks { done, total ->
                    uiPlatform.showCheckProgress(checkTitle, "$progressPrefix $done/$total", done, total, SESSION)
                }
                    .onSuccess { forks ->
                        // compare 每次都新建对象：把「本 App 派发过的打包记录」按仓库地址接回来，
                        // 否则一检查就把打包状态清成「未发起」
                        val previous = _uiState.value.forks.associateBy { it.repoUrl }
                        val now = Clock.System.now().toEpochMilliseconds()
                        val sorted = forks.map { fresh ->
                            previous[fresh.repoUrl]?.let { old ->
                                // 刚快进过的条目：GitHub 的 compare 有服务端缓存，短时间内还会
                                // 报「落后 N 个提交」，照抄回列表就成了「快进成功却没刷新」。
                                // 15 分钟内以本地结论为准，之后再接受服务端结果。
                                val staleAfterForward = old.forwardedAt > 0L &&
                                    now - old.forwardedAt < 15 * 60_000L &&
                                    fresh.error == null &&
                                    fresh.behindBy > 0 && fresh.aheadBy == 0
                                if (staleAfterForward) {
                                    old.copy(
                                        packStatus = old.packStatus,
                                        packUrl = old.packUrl,
                                        packRequestedAt = old.packRequestedAt,
                                        packRunId = old.packRunId,
                                        packWorkflow = old.packWorkflow,
                                        packBaseline = old.packBaseline,
                                        kind = if (fresh.kind == RepoKind.OTHER) old.kind else fresh.kind,
                                    )
                                } else {
                                    fresh.copy(
                                        packStatus = old.packStatus,
                                        packUrl = old.packUrl,
                                        packRequestedAt = old.packRequestedAt,
                                        packRunId = old.packRunId,
                                        packWorkflow = old.packWorkflow,
                                        packBaseline = old.packBaseline,
                                        forwardedAt = old.forwardedAt,
                                        kind = if (fresh.kind == RepoKind.OTHER) old.kind else fresh.kind,
                                    )
                                }
                            } ?: fresh
                        }.sortedForDisplay()
                        _uiState.update {
                            it.copy(
                                loading = false,
                                forks = sorted,
                                checked = true,
                                lastCheckedAt = Clock.System.now().toEpochMilliseconds(),
                            )
                        }
                        runCatching { repo.saveCachedForks(sorted) }
                        reported = true
                        val ahead = sorted.count { it.canFastForward }
                        uiPlatform.showCheckResult(
                            getString(Res.string.fork_check_done),
                            if (ahead > 0) {
                                getString(Res.string.fork_summary_ff, sorted.size, ahead)
                            } else {
                                getString(Res.string.fork_summary_identical, sorted.size)
                            },
                            6,
                            SESSION,
                        )
                    }
                    .onFailure { error ->
                        _uiState.value = GithubForkUiState(
                            loading = false,
                            forks = _uiState.value.forks,
                            checked = true,
                            error = error.message ?: getString(Res.string.fork_check_failed),
                        )
                    }
            } finally {
                _uiState.update { it.copy(loading = false) }
                if (!reported) uiPlatform.clearCheckProgress(SESSION)
            }
        }
    }

    /** 用户中途取消：停掉这一轮，进度通知立刻收掉，列表保持上一次结果。 */
    fun cancelCheck() {
        job?.cancel()
        job = null
        _uiState.update { it.copy(loading = false) }
        uiPlatform.clearCheckProgress(SESSION)
    }

    fun openUrl(url: String) {
        uiPlatform.openUrl(url)
    }

    private companion object {
        /** 检测会话名：前台服务按会话计数，两个页面同时检测不会互相停掉对方。 */
        const val SESSION = "github-fork"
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
