package com.app.market.viewmodel

import com.app.market.resources.Res
import org.jetbrains.compose.resources.getString
import com.app.market.resources.github_need_keyword
import com.app.market.resources.github_search_no_result
import com.app.market.resources.github_track_failed
import com.app.market.resources.github_pkg_unreadable
import com.app.market.resources.github_tracked_ok
import com.app.market.resources.load_failed

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.market.domain.model.github.GithubRepoSummary
import com.app.market.domain.repository.GithubUpdateRepository
import com.app.market.domain.repository.SearchHistoryRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

@Immutable
data class GithubDiscoverUiState(
    val loading: Boolean = false,
    val mode: Int = 0, // 0 = 我的星标，1 = 搜索
    val query: String = "",
    val items: List<GithubRepoSummary> = emptyList(),
    val message: String? = null,
    /** 已跟踪的仓库：元素为 `owner/repo` 小写全名，与分组 keys 口径一致。 */
    val tracked: Set<String> = emptySet(),
    val username: String = "",
    val page: Int = 1,
    val hasMore: Boolean = false,
    /** 只看有 apk 的仓库 */
    val apkOnly: Boolean = false,
    /** 只看 30 天内更新过的仓库 */
    val recentOnly: Boolean = false,
    /** 语言筛选，空串表示不限 */
    val language: String = "",
    /** 已查过 Release 是否有 apk 的仓库 */
    val apkState: Map<String, Boolean?> = emptyMap(),
) {
    fun hasApk(repo: GithubRepoSummary): Boolean = apkState[repo.fullName] ?: repo.hasApk

    /** 判「同一个仓库」忽略大小写：GitHub 命名空间本来就不区分大小写。 */
    fun isTracked(repo: GithubRepoSummary): Boolean =
        "${repo.owner.trim().lowercase()}/${repo.name.trim().lowercase()}" in tracked

    /** 结果里出现过的语言，按名称排序，供语言 chip 轮换。 */
    val languages: List<String>
        get() = items.map { it.language }.filter { it.isNotBlank() }.distinct().sorted()

    val visible: List<GithubRepoSummary>
        get() = items.filter { repo ->
            (!apkOnly || hasApk(repo)) &&
                (!recentOnly || repo.updatedRecent) &&
                (language.isBlank() || repo.language.equals(language, ignoreCase = true))
        }
}

/** 搜索页的「GitHub」子页：星标仓库 + 仓库搜索，可直接加入更新跟踪。 */
class GithubDiscoverViewModel(
    private val repo: GithubUpdateRepository,
    private val historyStore: SearchHistoryRepository,
    private val probe: com.app.market.platform.GithubPackageProbe,
) : ViewModel() {

    private val _uiState = MutableStateFlow(GithubDiscoverUiState())
    val uiState: StateFlow<GithubDiscoverUiState> = _uiState.asStateFlow()

    /** 最近搜过的仓库关键词，和商店搜索共用同一份历史。 */
    private val _history = MutableStateFlow<List<String>>(emptyList())
    val history: StateFlow<List<String>> = _history.asStateFlow()

    /** 最近一次拉取（星标/搜索）的协程；新一轮发起前取消旧的，避免晚到的旧结果覆盖新列表。 */
    private var fetchJob: Job? = null

    /** 拉取代数：只让最后一次发起的那轮把结果写回界面，与商店侧搜索的 searchEpoch 同口径。 */
    private var fetchEpoch = 0

    /** 取消上一轮拉取并取下一轮代数；翻页不取消，沿用当前代数。 */
    private fun nextFetchEpoch(): Int {
        fetchJob?.cancel()
        return ++fetchEpoch
    }

    init {
        viewModelScope.launch { _history.value = historyStore.load() }
        // 回填已跟踪仓库：冷启动/重进搜索页时，早已跟踪的仓库要回显「已跟踪」，
        // 不能只靠本次会话内刚加的那几条；键统一小写 owner/repo，判同仓库忽略大小写。
        viewModelScope.launch {
            repo.tracked.collect { list ->
                val keys = list.map { "${it.owner.trim().lowercase()}/${it.repo.trim().lowercase()}" }.toSet()
                _uiState.update { it.copy(tracked = keys) }
            }
        }
    }

    fun removeHistory(keyword: String) {
        viewModelScope.launch {
            historyStore.remove(keyword)
            _history.value = historyStore.load()
        }
    }

    val enabled: StateFlow<Boolean> = repo.githubSearchEnabled

    fun setApkOnly(value: Boolean) {
        _uiState.update { it.copy(apkOnly = value) }
        if (value) enrichApk()
    }

    fun setRecentOnly(value: Boolean) {
        _uiState.update { it.copy(recentOnly = value) }
    }

    /** 语言 chip 点一下换下一个语言，轮完一圈回到「全部」。 */
    fun cycleLanguage() {
        val state = _uiState.value
        val options = listOf("") + state.languages
        val next = options.getOrNull(options.indexOf(state.language) + 1) ?: ""
        _uiState.update { it.copy(language = next) }
    }

    /** 查这个仓库最近一次 Release 里有没有 apk。 */
    fun checkApk(item: GithubRepoSummary) {
        viewModelScope.launch {
            _uiState.update { it.copy(apkState = it.apkState + (item.fullName to null)) }
            val result = repo.hasApkRelease(item.owner, item.name)
            _uiState.update {
                it.copy(apkState = it.apkState + (item.fullName to (result.getOrNull() ?: false)))
            }
        }
    }

    /**
     * 打开「有 apk」筛选后才批量补查：一次搜索最多三十个仓库，全查一遍要三十次接口调用，
     * 用户不筛就不花这个额度。并发限 4 路，边查边刷新列表。
     */
    private fun enrichApk() {
        val state = _uiState.value
        val pending = state.items.filter { it.fullName !in state.apkState }
        if (pending.isEmpty()) return
        viewModelScope.launch {
            val semaphore = Semaphore(4)
            coroutineScope {
                pending.map { item ->
                    async {
                        semaphore.withPermit {
                            val known = this@GithubDiscoverViewModel.repo
                                .hasApkRelease(item.owner, item.name)
                                .getOrNull() ?: false
                            _uiState.update { it.copy(apkState = it.apkState + (item.fullName to known)) }
                        }
                    }
                }.awaitAll()
            }
        }
    }

    private companion object {
        const val SEARCH_PAGE_SIZE = 30
    }

    init {
        loadStarred()
    }

    fun setMode(mode: Int) {
        _uiState.update { it.copy(mode = mode) }
        if (mode == 0 && _uiState.value.items.isEmpty()) loadStarred()
    }

    fun setQuery(value: String) {
        _uiState.update { it.copy(query = value) }
    }

    /**
     * 搜索页的「取消」。
     *
     * 商店源的 clearSearch 会清词 + 清结果，这里对齐同一口径：关键词和结果一起收掉，
     * 列表回到「输入关键词搜仓库」的引导态。星标数据（mode=0 的来源）不动。
     */
    fun clearSearch() {
        _uiState.update {
            it.copy(
                query = "",
                items = emptyList(),
                message = null,
                loading = false,
                page = 1,
                hasMore = false,
            )
        }
    }

    fun loadStarred() {
        if (_uiState.value.loading) return
        val epoch = nextFetchEpoch()
        fetchJob = viewModelScope.launch {
            _uiState.update { it.copy(loading = true, message = null, mode = 0) }
            val result = repo.starredRepos()
            if (epoch != fetchEpoch) return@launch
            _uiState.update {
                it.copy(
                    loading = false,
                    // 拉星标失败时保留上一次的列表，不要整页清空
                    items = result.getOrNull() ?: it.items,
                    message = result.exceptionOrNull()
                        ?.friendlyErrorMessage(getString(Res.string.load_failed)),
                )
            }
        }
    }

    /** 搜索页选 GitHub 源时走这里：按关键词搜仓库。 */
    fun searchQuery(keyword: String) {
        _uiState.update { it.copy(query = keyword) }
        search()
    }

    /** 搜索分页：往下追加，不覆盖已有结果。 */
    fun loadMore() {
        val state = _uiState.value
        if (state.loading || !state.hasMore) return
        val epoch = fetchEpoch
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true) }
            val next = state.page + 1
            val result = repo.searchRepos(state.query.trim(), next)
            if (epoch != fetchEpoch) return@launch
            _uiState.update {
                val more = result.getOrNull()
                it.copy(
                    loading = false,
                    items = it.items + (more ?: emptyList()),
                    // 这一页失败时保持原页码与「还有更多」，否则一次超时就把翻页卡死
                    page = if (more != null) next else it.page,
                    hasMore = more?.isNotEmpty() ?: it.hasMore,
                    message = result.exceptionOrNull()
                        ?.friendlyErrorMessage(getString(Res.string.load_failed)),
                )
            }
        }
    }

    fun search() {
        val q = _uiState.value.query.trim()
        if (q.isBlank()) {
            // 关键词清空：上一轮在途搜索也作废，避免它回来把引导态覆盖掉
            fetchJob?.cancel()
            fetchEpoch++
            viewModelScope.launch {
                val msg = getString(Res.string.github_need_keyword)
                _uiState.update { it.copy(mode = 1, message = msg) }
            }
            return
        }
        val epoch = nextFetchEpoch()
        fetchJob = viewModelScope.launch {
            _uiState.update { it.copy(loading = true, message = null, mode = 1, page = 1, hasMore = false) }
            historyStore.add(q)
            _history.value = historyStore.load()
            val result = repo.searchRepos(q)
            if (epoch != fetchEpoch) return@launch
            _uiState.update {
                val fresh = result.getOrNull()
                val items = fresh ?: it.items
                it.copy(
                    loading = false,
                    // 搜索失败时保留上一次的结果，只提示错误，避免看起来像「一条都没搜到」
                    items = items,
                    hasMore = fresh?.let { list -> list.size >= SEARCH_PAGE_SIZE } ?: it.hasMore,
                    message = result.exceptionOrNull()
                        ?.friendlyErrorMessage(getString(Res.string.load_failed))
                        ?: if (fresh != null && fresh.isEmpty()) {
                            getString(Res.string.github_search_no_result)
                        } else {
                            null
                        },
                )
            }
        }
    }

    /** 加入 GitHub 软件更新跟踪：先把包名读出来，读不出就不加，避免留一条永远判不出更新的死条目。 */
    fun track(item: GithubRepoSummary) {
        viewModelScope.launch {
            _uiState.update { it.copy(message = null) }
            // 早已在跟踪列表里：add 会因 sameTarget 命中返回 false，这是幂等成功，
            // 不能再报「加入跟踪失败」，回显已跟踪即可。
            if (_uiState.value.isTracked(item)) {
                _uiState.update { it.copy(message = getString(Res.string.github_tracked_ok, item.fullName)) }
                return@launch
            }
            val pkg = probe.probe(item.owner, item.name).getOrDefault("")
            if (pkg.isBlank()) {
                _uiState.update { it.copy(message = getString(Res.string.github_pkg_unreadable)) }
                return@launch
            }
            val ok = repo.add(item.owner, item.name, pkg, item.name)
            val already = _uiState.value.isTracked(item)
            val key = "${item.owner.trim().lowercase()}/${item.name.trim().lowercase()}"
            _uiState.update {
                it.copy(
                    tracked = if (ok || already) it.tracked + key else it.tracked,
                    message = when {
                        ok || already -> getString(Res.string.github_tracked_ok, item.fullName)
                        else -> getString(Res.string.github_track_failed)
                    },
                )
            }
        }
    }
}
