package com.app.market.viewmodel

import com.app.market.resources.check_updates_failed

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.market.domain.exception.InstalledPackagesUnavailableException
import com.app.market.domain.model.download.DownloadPhase
import com.app.market.domain.model.download.DownloadState
import com.app.market.domain.model.market.AppSource
import com.app.market.domain.model.market.MarketAppInfo
import com.app.market.domain.model.preference.HomePage
import com.app.market.domain.model.update.IgnoredUpdate
import com.app.market.domain.repository.DownloadRepository
import com.app.market.domain.repository.MarketSourceRepository
import com.app.market.domain.repository.PackageRepository
import com.app.market.domain.repository.UpdatePreferencesRepository
import com.app.market.platform.UiPlatform
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.Semaphore
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import org.jetbrains.compose.resources.getString
import com.app.market.resources.download_failed
import com.app.market.resources.update_failed_count
import com.app.market.resources.Res

@Immutable
data class UpdatesUiState(
    val loading: Boolean = false,
    val checkFailed: Boolean = false,
    val appListPermissionRequired: Boolean = false,
    val showSystemUpdates: Boolean = true,
    val removeSearchAds: Boolean = false,
    val filterQuickGames: Boolean = false,
    val filterReservationApps: Boolean = false,
    val updates: List<MarketAppInfo> = emptyList(),
    /** 上次检查完成的时间；0 表示还没检查过。 */
    val lastCheckedAt: Long = 0,
    /** 检查失败时的原始原因，界面可展开看。 */
    val errorMessage: String? = null,
)

/** Raw (unfiltered) update-check result. The visible [UpdatesUiState] is derived from this + prefs. */
private data class RawUpdates(
    val loading: Boolean = false,
    val checkFailed: Boolean = false,
    val appListPermissionRequired: Boolean = false,
    val all: List<MarketAppInfo> = emptyList(),
    val lastCheckedAt: Long = 0,
    val errorMessage: String? = null,
)

@OptIn(ExperimentalTime::class)
class UpdatesViewModel(
    private val sources: MarketSourceRepository,
    private val prefs: UpdatePreferencesRepository,
    private val downloads: DownloadRepository,
    private val packages: PackageRepository,
    private val uiPlatform: UiPlatform,
) : ViewModel() {

    // Seeded loading=true so Compose can request notification permission before the first live check
    // without flashing "no updates".
    private val _raw = MutableStateFlow(RawUpdates(loading = true))

    val downloadStates: StateFlow<Map<String, DownloadState>> = downloads.states

    // Separate flow (not in [uiState]) so the pager can read the seeded value synchronously.
    /** 检测进度通知 / 结果通知开关。 */
    val notifyCheckProgress: StateFlow<Boolean> = prefs.notifyCheckProgress
    val notifyCheckResult: StateFlow<Boolean> = prefs.notifyCheckResult

    /** 界面语言：zh / en，空串跟随系统。 */
    val appLanguage: StateFlow<String> = prefs.appLanguage
    val homePage: StateFlow<HomePage> = prefs.homePage
    val searchSource: StateFlow<AppSource> = prefs.searchSource
    val searchSourceOrder: StateFlow<List<AppSource>> = prefs.searchSourceOrder
    val todaySource: StateFlow<AppSource> = prefs.todaySource
    val updateSource: StateFlow<AppSource> = prefs.updateSource

    // App-detail display toggles; consumed by the detail screen, surfaced here for the settings UI.
    val showAppComments: StateFlow<Boolean> = prefs.showAppComments
    val showSameDeveloper: StateFlow<Boolean> = prefs.showSameDeveloper
    val showPromotions: StateFlow<Boolean> = prefs.showPromotions

    // 全局应用名精简开关；App 根部经 CompositionLocal 下发，这里仅供设置页读写。
    val stripAppNameSubtitle: StateFlow<Boolean> = prefs.stripAppNameSubtitle

    // Visible list = pure function of the raw result + preference flows; filtered off-main via flowOn.
    val uiState: StateFlow<UpdatesUiState> =
        combine(
            _raw,
            prefs.showSystemUpdates,
            prefs.removeSearchAds,
            combine(prefs.filterQuickGames, prefs.filterReservationApps) { games, reservations -> games to reservations },
            combine(prefs.permanentIgnores, prefs.onceIgnores) { permanent, once -> permanent to once },
        ) { raw, showSystem, removeAds, filters, ignores ->
            derive(raw, showSystem, removeAds, filters.first, filters.second, ignores.first, ignores.second)
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.Eagerly, UpdatesUiState(loading = true))

    /** 更新页的筛选档位与搜索词，放 ViewModel 里，切到别的 tab 再回来还保留。 */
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

    /** 更新页排序：0 默认（检查顺序）、1 名称、2 体积。 */
    private val _sort = MutableStateFlow(0)
    val sort: StateFlow<Int> = _sort.asStateFlow()

    fun setSort(index: Int) {
        _sort.value = index
    }

    private val pendingDownloads = mutableSetOf<String>()

    /** 同时在跑的元数据请求上限，避免「全部更新」时十几条请求挤在一起超时。 */
    private val metaSemaphore = Semaphore(META_CONCURRENCY)
    private var initialCheckStarted = false
    private var checkJob: kotlinx.coroutines.Job? = null

    init {
        // 首次启动按系统厂商写搜索来源默认顺序（品牌源置顶）；已有用户排序时不动。
        viewModelScope.launch { prefs.seedSearchSourceOrder(uiPlatform.vendorMarketSource) }
        // Seed the last result for an instant warm launch — reconciled against the installed set so
        // out-of-band updates don't flash a stale row. Only while the live check hasn't returned yet.
        viewModelScope.launch {
            val selectedSource = prefs.updateSource.value
            // The legacy cache is Xiaomi-owned. Never show it while a non-Xiaomi update source is selected.
            val cached = if (selectedSource == AppSource.XIAOMI) {
                sources.loadReconciledCachedUpdates()
            } else {
                emptyList()
            }
            if (cached.isNotEmpty()) {
                _raw.update { if (it.all.isEmpty()) it.copy(all = cached) else it }
            }
        }
        viewModelScope.launch {
            packages.changes.collect { change ->
                val installedVersion = change.installedVersionCode
                _raw.update {
                    it.copy(
                        all = it.all.filterNot { app ->
                            app.packageName == change.packageName &&
                                // 卸载（本机版本码为空）：该包已不在本机，更新条目一并移除；
                                // 升级到位：本机版本码不低于远程版本码时移除。
                                (installedVersion == null || installedVersion >= app.versionCode)
                        }
                    )
                }
            }
        }
        viewModelScope.launch {
            var activeSource = prefs.updateSource.value
            prefs.updateSource.collect { nextSource ->
                if (nextSource == activeSource) return@collect
                activeSource = nextSource
                // Source-owned IDs, refs and delta metadata cannot survive a source switch.
                _raw.value = RawUpdates(loading = initialCheckStarted)
                if (initialCheckStarted) runCheck()
            }
        }
    }

    fun setShowSystemUpdates(value: Boolean) = persist { prefs.setShowSystemUpdates(value) }
    fun setRemoveSearchAds(value: Boolean) = persist { prefs.setRemoveSearchAds(value) }
    fun setFilterQuickGames(value: Boolean) = persist { prefs.setFilterQuickGames(value) }
    fun setFilterReservationApps(value: Boolean) = persist { prefs.setFilterReservationApps(value) }
    fun setShowAppComments(value: Boolean) = persist { prefs.setShowAppComments(value) }
    fun setShowSameDeveloper(value: Boolean) = persist { prefs.setShowSameDeveloper(value) }
    fun setShowPromotions(value: Boolean) = persist { prefs.setShowPromotions(value) }
    fun setStripAppNameSubtitle(value: Boolean) = persist { prefs.setStripAppNameSubtitle(value) }
    fun setHomePage(value: HomePage) = persist { prefs.setHomePage(value) }

    fun setAppLanguage(tag: String) = persist { prefs.setAppLanguage(tag) }

    fun setNotifyCheckProgress(value: Boolean) = persist { prefs.setNotifyCheckProgress(value) }

    fun setNotifyCheckResult(value: Boolean) = persist { prefs.setNotifyCheckResult(value) }
    fun setSearchSource(value: AppSource) = persist { prefs.setSearchSource(value) }

    /** 拖动排序：把 [from] 项挪到 [to] 位置，顺序同时是搜索框右侧来源选择器的顺序。 */
    fun moveSearchSource(from: Int, to: Int) = persist {
        val current = prefs.searchSourceOrder.value
        if (from !in current.indices) return@persist
        val target = to.coerceIn(0, current.lastIndex)
        if (from == target) return@persist
        prefs.setSearchSourceOrder(current.toMutableList().apply { add(target, removeAt(from)) })
    }
    fun setTodaySource(value: AppSource) = persist { prefs.setTodaySource(value) }
    fun setUpdateSource(value: AppSource) = persist { prefs.setUpdateSource(value) }

    fun startInitialCheck() {
        if (initialCheckStarted) return
        initialCheckStarted = true
        runCheck()
    }

    fun runCheck() {
        checkJob?.cancel()
        _raw.update {
            it.copy(loading = true, checkFailed = false, appListPermissionRequired = false)
        }
        checkJob = viewModelScope.launch {
            try {
                val selectedSource = prefs.updateSource.value
                var latestLiveUpdates: List<MarketAppInfo>? = null
                sources.checkUpdatesFlow(selectedSource).collect { updates ->
                    latestLiveUpdates = updates
                    _raw.update { current ->
                        current.copy(
                            all = preserveKnownDeltaSizes(current.all, updates),
                            appListPermissionRequired = false,
                        )
                    }
                }
                val finalUpdates = latestLiveUpdates ?: _raw.value.all
                _raw.update {
                    it.copy(
                        loading = false,
                        checkFailed = false,
                        appListPermissionRequired = false,
                        all = finalUpdates,
                        lastCheckedAt = Clock.System.now().toEpochMilliseconds(),
                        errorMessage = null,
                    )
                }
                // The persisted cache predates source-aware rows and is Xiaomi-only.
                if (selectedSource == AppSource.XIAOMI) prefs.saveCachedUpdates(finalUpdates)
            } catch (_: InstalledPackagesUnavailableException) {
                _raw.update { it.copy(loading = false, checkFailed = false, appListPermissionRequired = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _raw.update {
                    it.copy(
                        loading = false,
                        checkFailed = true,
                        appListPermissionRequired = false,
                        errorMessage = e.friendlyErrorMessage(getString(Res.string.check_updates_failed)),
                    )
                }
            }
        }
    }

    /** 中途取消检测：停下当前这一轮并把 loading 收回去，已拿到的结果保留。 */
    fun cancelCheck() {
        checkJob?.cancel()
        checkJob = null
        _raw.update {
            it.copy(
                loading = false,
                checkFailed = false,
                errorMessage = null,
                lastCheckedAt = Clock.System.now().toEpochMilliseconds(),
            )
        }
    }

    /** 把当前所有下载失败的应用重新排进队列。 */
    fun retryFailed(apps: List<MarketAppInfo>, states: Map<String, DownloadState>) {
        apps.filter { states[it.packageName]?.phase == DownloadPhase.FAILED }.forEach(::download)
    }

    fun download(app: MarketAppInfo) {
        if (!pendingDownloads.add(app.packageName)) return
        viewModelScope.launch {
            try {
                val failure = fetchAndStart(app)
                if (failure != null) {
                    uiPlatform.showToast(
                        failure.friendlyErrorMessage(getString(Res.string.download_failed)),
                    )
                }
            } finally {
                pendingDownloads.remove(app.packageName)
            }
        }
    }

    /** 拉元数据并开始下载；失败原因返回给调用方，由它决定是弹单条还是汇总。 */
    private suspend fun fetchAndStart(app: MarketAppInfo): Throwable? =
        // 「全部更新」会一次排十几条，元数据请求全放出去会互相抢带宽、更容易超时
        metaSemaphore.withPermit {
            runCatchingCancellable {
                downloads.start(sources.downloadUpdateMeta(app.source, app))
            }.exceptionOrNull()
        }

    /**
     * 全部更新。一次排十几条时，原来每条失败都弹一条 toast，网络一抖就是十几条刷屏，
     * 现在改成全部排完只汇总一条「N 个更新启动失败」。
     */
    fun downloadAll(apps: List<MarketAppInfo>) {
        val targets = apps.filter { pendingDownloads.add(it.packageName) }
        if (targets.isEmpty()) return
        viewModelScope.launch {
            val failures = coroutineScope {
                targets.map { app ->
                    async {
                        try {
                            fetchAndStart(app)
                        } finally {
                            pendingDownloads.remove(app.packageName)
                        }
                    }
                }.awaitAll()
            }.count { it != null }
            if (failures > 0) {
                uiPlatform.showToast(getString(Res.string.update_failed_count, failures))
            }
        }
    }

    fun installDownloaded(packageName: String) = downloads.install(packageName)
    fun cancelDownload(packageName: String) = downloads.cancel(packageName)

    fun ignoreOnce(app: MarketAppInfo) = persist { prefs.ignoreOnce(app) }
    fun ignorePermanently(app: MarketAppInfo) = persist { prefs.ignorePermanently(app) }

    private fun persist(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }

    private fun derive(
        raw: RawUpdates,
        showSystem: Boolean,
        removeAds: Boolean,
        filterGames: Boolean,
        filterReservations: Boolean,
        permanent: List<IgnoredUpdate>,
        once: List<IgnoredUpdate>,
    ): UpdatesUiState {
        val visible = raw.all
            .filter { showSystem || !it.isSystemApp }
            .filterNot { app ->
                permanent.any { it.packageName == app.packageName } ||
                        once.any { it.packageName == app.packageName && it.versionCode == app.versionCode }
            }
        return UpdatesUiState(
            loading = raw.loading,
            checkFailed = raw.checkFailed,
            appListPermissionRequired = raw.appListPermissionRequired,
            showSystemUpdates = showSystem,
            removeSearchAds = removeAds,
            filterQuickGames = filterGames,
            filterReservationApps = filterReservations,
            updates = visible,
            lastCheckedAt = raw.lastCheckedAt,
            errorMessage = raw.errorMessage,
        )
    }

    private companion object {
        const val META_CONCURRENCY = 3
    }
}

internal fun preserveKnownDeltaSizes(
    previous: List<MarketAppInfo>,
    incoming: List<MarketAppInfo>,
): List<MarketAppInfo> {
    if (incoming.isEmpty()) return incoming
    val sourceSafeIncoming = incoming.map { app ->
        // 三星商店的 deltaSize 语义不可信，展示阶段强制清零
        if (!app.source.capabilities.reportsDeltaSize && app.deltaSize != 0L) {
            app.copy(deltaSize = 0L)
        } else {
            app
        }
    }
    if (previous.isEmpty()) return sourceSafeIncoming
    val previousByPackage = previous.associateBy(MarketAppInfo::packageName)
    return sourceSafeIncoming.map { current ->
        val cached = previousByPackage[current.packageName] ?: return@map current
        val cachedDeltaSize = cached.deltaSize.takeIf { deltaSize ->
            current.deltaSize <= 0L &&
                    deltaSize > 0L &&
                    deltaSize < current.apkSize &&
                    cached.source == current.source &&
                    cached.versionCode == current.versionCode &&
                    cached.installedVersionCode == current.installedVersionCode &&
                    cached.apkSize == current.apkSize &&
                    cached.installedBaseApkPath == current.installedBaseApkPath &&
                    cached.installedSplits == current.installedSplits
        }
        if (cachedDeltaSize == null) current else current.copy(deltaSize = cachedDeltaSize)
    }
}
