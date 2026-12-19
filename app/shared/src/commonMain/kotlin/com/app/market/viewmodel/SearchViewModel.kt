package com.app.market.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.market.domain.model.download.DownloadState
import com.app.market.domain.model.market.AppSource
import com.app.market.domain.model.market.MarketAppInfo
import com.app.market.domain.model.market.isDownloadBlocked
import com.app.market.domain.model.market.isReservation
import com.app.market.domain.repository.DownloadRepository
import com.app.market.domain.repository.MarketSourceRepository
import com.app.market.domain.repository.PackageRepository
import com.app.market.domain.repository.SearchHistoryRepository
import com.app.market.domain.repository.UpdatePreferencesRepository
import com.app.market.platform.UiPlatform
import com.app.market.ui.model.AppActionKind
import com.app.market.ui.model.SearchResultItem
import com.app.market.ui.model.resolveActionKind
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import com.app.market.resources.request_failed
import com.app.market.resources.download_failed
import com.app.market.resources.Res

/** 每个来源独立翻页，各自的结尾位置可能不同。 */
@Immutable
data class SourcePaging(val page: Int = 0, val hasMore: Boolean = false)

@Immutable
data class SearchUiState(
    val keyword: String = "",
    val loading: Boolean = false,
    val errorMessage: String = "",
    val showNoResults: Boolean = false,
    val results: List<SearchResultItem> = emptyList(),
    val history: List<String> = emptyList(),
    val selectedHistory: String? = null,
    /** Keyword the current [results] belong to (may differ from the live input [keyword]). */
    val activeKeyword: String = "",
    val paging: SourcePaging = SourcePaging(),
    val loadingMore: Boolean = false,
    /** 上一次翻页是不是失败了：界面上要把「加载更多」换成「加载失败，点击重试」。 */
    val loadMoreFailed: Boolean = false,
    /** Bumps on every completed search; used to invalidate an in-flight page load and reset scroll. */
    val searchEpoch: Int = 0,
    /** 当前生效的搜索来源；搜索永远只有一个来源。 */
    val source: AppSource = AppSource.Default.first(),
    /**
     * 当前来源没搜到东西时，其他来源首页命中数（源 → 条数）。
     *
     * 商店生态是割裂的：小众包只在某一家上架，用户默认源搜不到就真的走了。
     * 这里只报「有几条」，点一下才切过去，不额外拉详情、不合并列表。
     */
    val otherSourceHits: Map<AppSource, Int> = emptyMap(),
    /** 正在探其他来源（给一行「正在其他来源里找…」）。 */
    val probingOtherSources: Boolean = false,
) {
    val hasMore: Boolean get() = paging.hasMore
}

/** Cap pages fetched per load-more trigger so an all-duplicate tail can't spin indefinitely. */
private const val MAX_PAGES_PER_LOAD = 5

/** 跨源探测：同时问几个源，以及单个源最多等多久（秒级，用户还在等结果页）。 */
private const val PROBE_CONCURRENCY = 4
private const val PROBE_TIMEOUT_MS = 8_000L

class SearchViewModel(
    private val sources: MarketSourceRepository,
    private val historyStore: SearchHistoryRepository,
    private val updatePrefs: UpdatePreferencesRepository,
    private val packages: PackageRepository,
    private val downloads: DownloadRepository,
    private val uiPlatform: UiPlatform,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    val downloadStates: StateFlow<Map<String, DownloadState>> = downloads.states

    /** 搜索来源排序；搜索框右侧的来源选择器按此顺序展示。 */
    val searchSourceOrder: StateFlow<List<AppSource>> = updatePrefs.searchSourceOrder

    /** 切换搜索来源；会按新来源重跑当前关键词。 */
    fun setSearchSource(source: AppSource) {
        viewModelScope.launch { updatePrefs.setSearchSource(source) }
    }

    /** 搜索页是否停在 GitHub 源。持久化，冷启动不再回落到商店源。 */
    val githubMode: StateFlow<Boolean> = updatePrefs.githubSearchMode

    fun setGithubMode(value: Boolean) {
        viewModelScope.launch { updatePrefs.setGithubSearchMode(value) }
    }

    /** GitHub 源的搜索也会写同一份历史，切回商店源时需要重新读一次。 */
    fun refreshHistory() {
        viewModelScope.launch { reloadHistory() }
    }
    private val pendingDownloads = mutableSetOf<String>()
    private var searchJob: Job? = null
    private var probeJob: Job? = null

    init {
        viewModelScope.launch { reloadHistory() }
        viewModelScope.launch {
            updatePrefs.searchSource.collect { source ->
                val changed = _uiState.value.source != source
                _uiState.update { it.copy(source = source) }
                // 源变了旧结果就不作数，按当前关键词重搜
                if (changed) rerunActiveSearch()
            }
        }
        viewModelScope.launch {
            packages.changes.collect { change ->
                _uiState.update { state ->
                    state.copy(
                        results = state.results.map { item ->
                            if (item.app.packageName != change.packageName) item
                            else {
                                val installedVersionCode = change.installedVersionCode ?: 0L
                                val app = item.app.copy(
                                    installedVersionCode = installedVersionCode,
                                    installedVersionName = change.installedVersionName,
                                )
                                item.copy(
                                    app = app,
                                    actionKind = searchActionKind(app, installedVersionCode),
                                )
                            }
                        }
                    )
                }
            }
        }
    }

    fun setKeyword(value: String) {
        // Clearing the field drops results (history reappears) and resets pagination so infinite-scroll
        // won't refetch the old query; the in-flight search is cancelled so its late result can't repopulate.
        if (value.isBlank()) {
            searchJob?.cancel()
            searchJob = null
            probeJob?.cancel()
            _uiState.update {
                it.copy(
                    keyword = value,
                    loading = false,
                    results = emptyList(),
                    showNoResults = false,
                    errorMessage = "",
                    activeKeyword = "",
                    paging = SourcePaging(),
                    loadingMore = false,
                )
            }
        } else {
            _uiState.update { it.copy(keyword = value) }
        }
    }

    fun clearSearch() {
        // Cancel the in-flight search and drop loading; else the spinner stays up and the late result
        // repopulates the just-cancelled search.
        searchJob?.cancel()
        searchJob = null
        probeJob?.cancel()
        _uiState.update {
            it.copy(
                keyword = "",
                loading = false,
                results = emptyList(),
                showNoResults = false,
                errorMessage = "",
                selectedHistory = null,
                activeKeyword = "",
                paging = SourcePaging(),
                loadingMore = false,
            )
        }
    }

    fun searchWith(keyword: String) {
        _uiState.update { it.copy(keyword = keyword) }
        runSearch()
    }

    fun runSearch() {
        val keyword = _uiState.value.keyword.trim()
        // 上一次还没回来时不再静默丢弃这次点击：直接打断旧请求重搜
        if (keyword.isBlank()) return
        executeSearch(keyword, recordHistory = true, keepResults = keyword == _uiState.value.activeKeyword)
    }

    private fun rerunActiveSearch() {
        val keyword = _uiState.value.activeKeyword
        if (keyword.isBlank()) return
        executeSearch(keyword, recordHistory = false, keepResults = false)
    }

    private fun executeSearch(keyword: String, recordHistory: Boolean, keepResults: Boolean) {
        searchJob?.cancel()
        probeJob?.cancel()
        _uiState.update {
            it.copy(
                loading = true,
                loadingMore = false,
                errorMessage = "",
                showNoResults = false,
                results = if (keepResults) it.results else emptyList(),
                activeKeyword = if (keepResults) it.activeKeyword else "",
                paging = if (keepResults) it.paging else SourcePaging(),
                otherSourceHits = emptyMap(),
                probingOtherSources = false,
            )
        }
        if (recordHistory) {
            // 历史写入独立于 searchJob：清空搜索会取消 searchJob，不应连带丢掉刚搜过的词
            viewModelScope.launch {
                historyStore.add(keyword)
                reloadHistory()
            }
        }
        searchJob = viewModelScope.launch {
            val source = _uiState.value.source
            val result = runCatchingCancellable { sources.search(source, keyword, 0) }
            val page = result.getOrNull()
            if (page == null) {
                _uiState.update {
                    it.copy(
                            loading = false,
                            errorMessage = result.exceptionOrNull()
                                    ?.friendlyErrorMessage(getString(Res.string.request_failed))
                                    ?: getString(Res.string.request_failed),
                        )
                }
                return@launch
            }
            val items = toItems(mergeApps(emptyList(), page.items), emptyList())
            _uiState.update {
                it.copy(
                    loading = false,
                    results = items,
                    activeKeyword = keyword,
                    paging = SourcePaging(page = 0, hasMore = page.hasMore),
                    showNoResults = items.isEmpty(),
                    searchEpoch = it.searchEpoch + 1,
                )
            }
            if (items.isEmpty()) probeOtherSources(keyword, source)
        }
    }

    /**
     * 当前来源空手而归时，问一圈其他来源有没有货。
     *
     * 只取第一页、只要条数：4 路并发 + 8 秒硬超时，任何一个源卡住都不影响其余结果，
     * 也不会因为这里多拉了几页把「搜不到」变成「搜得慢」。
     */
    private fun probeOtherSources(keyword: String, exclude: AppSource) {
        probeJob?.cancel()
        val others = AppSource.entries.filter { it != exclude }
        if (others.isEmpty()) return
        _uiState.update { it.copy(probingOtherSources = true, otherSourceHits = emptyMap()) }
        probeJob = viewModelScope.launch {
            val gate = Semaphore(PROBE_CONCURRENCY)
            val hits = coroutineScope {
                others.map { source ->
                    async {
                        gate.withPermit {
                            val page = withTimeoutOrNull(PROBE_TIMEOUT_MS) {
                                runCatchingCancellable { sources.search(source, keyword, 0) }.getOrNull()
                            }
                            source to (page?.items?.size ?: 0)
                        }
                    }
                }.awaitAll()
            }
            val current = _uiState.value
            // 关键词或来源在探测途中变了：这轮结果属于上一次搜索，不能回写到新页面
            if (current.keyword.trim() != keyword || current.source != exclude) {
                _uiState.update { it.copy(probingOtherSources = false) }
                return@launch
            }
            _uiState.update {
                it.copy(
                    probingOtherSources = false,
                    // 命中多的源放前面，用户多半想点那个
                    otherSourceHits = hits.filter { (_, n) -> n > 0 }
                        .sortedByDescending { it.second }
                        .toMap(),
                )
            }
        }
    }

    /**
     * Appends the next page, skipping an all-duplicate page so each trigger makes progress. Aborts if a
     * newer search supersedes this one (tracked by [SearchUiState.activeKeyword] + [SearchUiState.searchEpoch]).
     */
    fun loadMore() {
        val snapshot = _uiState.value
        if (snapshot.loading || snapshot.loadingMore || !snapshot.paging.hasMore || snapshot.activeKeyword.isBlank()) return
        val baseKeyword = snapshot.activeKeyword
        val baseEpoch = snapshot.searchEpoch
        val source = snapshot.source
        _uiState.update { it.copy(loadingMore = true, loadMoreFailed = false) }
        viewModelScope.launch {
            fun superseded() = _uiState.value.let { it.activeKeyword != baseKeyword || it.searchEpoch != baseEpoch }
            var paging = snapshot.paging
            var addedAny = false
            var failed = false
            var attempts = 0
            while (!addedAny && attempts < MAX_PAGES_PER_LOAD && paging.hasMore && !superseded()) {
                attempts++
                val nextPage = paging.page + 1
                val result = runCatchingCancellable { sources.search(source, baseKeyword, nextPage) }
                val page = result.getOrNull()
                // 失败的页保留原页码，下次触发重试
                if (page == null) {
                    failed = true; break
                }
                paging = SourcePaging(page = nextPage, hasMore = page.hasMore)
                // Dedup + commit under the staleness guard: a superseded search flips it, so its page is dropped.
                val before = _uiState.value
                if (before.activeKeyword != baseKeyword || before.searchEpoch != baseEpoch) break
                val mergedApps = mergeApps(before.results.map { it.app }, page.items)
                addedAny = mergedApps.size > before.results.size
                val resolved = toItems(mergedApps, before.results)
                val committedPaging = paging
                _uiState.update { state ->
                    if (state.activeKeyword != baseKeyword || state.searchEpoch != baseEpoch) state
                    else state.copy(results = resolved, paging = committedPaging)
                }
            }
            // Stop the spinner; keep hasMore on a transient failure (retry), else end pagination when no new items.
            _uiState.update { state ->
                when {
                    state.activeKeyword != baseKeyword || state.searchEpoch != baseEpoch -> state
                    addedAny -> state.copy(loadingMore = false, loadMoreFailed = false)
                    failed -> state.copy(loadingMore = false, loadMoreFailed = true)
                    else -> state.copy(loadingMore = false, paging = state.paging.copy(hasMore = false))
                }
            }
        }
    }

    /** 同包名保留高版本；位置由先入者定，避免翻页补进来的条目把列表重排。 */
    private fun mergeApps(existing: List<MarketAppInfo>, incoming: List<MarketAppInfo>): List<MarketAppInfo> {
        val byPackage = LinkedHashMap<String, MarketAppInfo>(existing.size + incoming.size)
        existing.forEach { byPackage[it.packageName] = it }
        incoming.forEach { app ->
            val current = byPackage[app.packageName]
            if (current == null || app.versionCode > current.versionCode) byPackage[app.packageName] = app
        }
        return byPackage.values.toList()
    }

    /** Resolves each app's install/update/open action off-main (cached PackageManager lookup). */
    private suspend fun toItems(
        apps: List<MarketAppInfo>,
        existing: List<SearchResultItem>,
    ): List<SearchResultItem> {
        if (apps.isEmpty()) return emptyList()
        val known = existing.associateBy { it.app.packageName }
        // 只对新增或被替换的条目重查安装状态，翻页不整表重算
        val changed = apps.filter { known[it.packageName]?.app != it }
        if (changed.isEmpty()) return apps.mapNotNull { known[it.packageName] }
        val installed = packages.installedVersionCodes(changed.map { it.packageName })
        val resolved = changed.associate { app ->
            val cachedVersionCode = installed[app.packageName] ?: 0L
            // A stale package-list cache can make a system app that was just upgraded look older
            // than the store result. Verify only would-be updates with a direct PackageManager
            // lookup before exposing the update action.
            val installedVersionCode = if (cachedVersionCode in 1 until app.versionCode) {
                packages.freshInstalledVersionCode(app.packageName) ?: cachedVersionCode
            } else {
                cachedVersionCode
            }
            val resolvedApp = app.copy(installedVersionCode = installedVersionCode)
            app.packageName to SearchResultItem(
                resolvedApp,
                searchActionKind(resolvedApp, installedVersionCode),
            )
        }
        return apps.mapNotNull { resolved[it.packageName] ?: known[it.packageName] }
    }

    private fun searchActionKind(app: MarketAppInfo, installedVersionCode: Long): AppActionKind =
        if (app.isReservation()) AppActionKind.RESERVE
        else if (installedVersionCode > 0L && app.isDownloadBlocked()) AppActionKind.OPEN
        else resolveActionKind(installedVersionCode, app.versionCode)

    fun removeHistory(keyword: String) {
        _uiState.update { it.copy(selectedHistory = null) }
        viewModelScope.launch {
            historyStore.remove(keyword)
            reloadHistory()
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            historyStore.clear()
            reloadHistory()
        }
    }

    fun onAction(item: SearchResultItem) {
        if (item.actionKind == AppActionKind.RESERVE) return
        if (item.actionKind == AppActionKind.OPEN) {
            // OPPO/三星/华为的 openLink 只是商店深链回退，不是已安装应用的启动目标
            val opened = if (item.app.source.capabilities.prefersOpenLinkLaunch) {
                packages.openLink(item.app.openLink) || packages.openApp(item.app.packageName)
            } else {
                packages.openApp(item.app.packageName) || packages.openLink(item.app.openLink)
            }
            if (!opened) {
                uiPlatform.showToast(item.app.displayName)
            }
            return
        }
        download(item.app, item.actionKind == AppActionKind.UPDATE)
    }

    fun download(app: MarketAppInfo, update: Boolean = false) {
        startDownload(app, update)
    }

    private fun startDownload(app: MarketAppInfo, update: Boolean) {
        if (app.isDownloadBlocked()) return
        if (!pendingDownloads.add(app.packageName)) return
        viewModelScope.launch {
            try {
                runCatchingCancellable {
                    if (update) {
                        sources.downloadUpdateMeta(app.source, app)
                    } else {
                        sources.downloadMeta(app.source, app, _uiState.value.keyword)
                    }
                }
                    .onSuccess { downloads.start(it) }
                    .onFailure { uiPlatform.showToast(it.friendlyErrorMessage(getString(Res.string.download_failed))) }
            } finally {
                pendingDownloads.remove(app.packageName)
            }
        }
    }

    fun installDownloaded(packageName: String) = downloads.install(packageName)
    fun cancelDownload(packageName: String) = downloads.cancel(packageName)
    fun clearDownload(packageName: String) = downloads.clear(packageName)

    private suspend fun reloadHistory() {
        val history = historyStore.load()
        _uiState.update { it.copy(history = history) }
    }
}
