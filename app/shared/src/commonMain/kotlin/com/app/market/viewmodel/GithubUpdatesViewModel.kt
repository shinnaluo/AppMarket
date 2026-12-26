package com.app.market.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.market.domain.model.download.DownloadMeta
import com.app.market.domain.model.download.DownloadState
import com.app.market.domain.model.github.GithubGroup
import com.app.market.domain.model.github.GithubTrackedApp
import com.app.market.domain.model.github.RepoLink
import com.app.market.domain.model.github.RepoLinkKind
import com.app.market.domain.model.github.GithubRowTier
import com.app.market.domain.model.github.GithubUpdate
import com.app.market.domain.model.github.bestInstallableApk
import com.app.market.domain.model.github.bestInstallableArtifact
import com.app.market.domain.model.github.compareVersion
import com.app.market.domain.model.installer.DownloadTarget
import com.app.market.domain.repository.DownloadRepository
import com.app.market.domain.repository.GithubUpdateRepository
import com.app.market.domain.repository.InstalledPackagesRepository
import com.app.market.domain.repository.InstallerPreferencesRepository
import com.app.market.platform.ApkManifestInfo
import com.app.market.platform.UiPlatform
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.jetbrains.compose.resources.getString
import com.app.market.resources.check_done_short
import com.app.market.resources.Res
import com.app.market.resources.check_failed
import com.app.market.resources.check_updates_failed
import com.app.market.resources.github_check_assets_line
import com.app.market.resources.github_check_done_none
import com.app.market.resources.github_check_done_some
import com.app.market.resources.github_check_done_title
import com.app.market.resources.github_check_failed
import com.app.market.resources.github_check_kept_previous
import com.app.market.resources.github_check_kept_previous_reason
import com.app.market.resources.github_check_repos_line
import com.app.market.resources.github_check_running_title
import com.app.market.resources.github_check_start_line
import com.app.market.resources.github_external_browser
import com.app.market.resources.github_external_system
import com.app.market.resources.github_link_is_list
import com.app.market.resources.github_link_is_user
import com.app.market.resources.github_pkg_unreadable
import com.app.market.resources.github_metered_download
import com.app.market.resources.github_metered_download_hint
import com.app.market.resources.github_package_mismatch
import com.app.market.resources.github_queued_count
import com.app.market.resources.github_release_no_apk
import com.app.market.resources.github_repo_already_tracked
import com.app.market.resources.github_repo_format_hint
import com.app.market.resources.link_copied
import com.app.market.resources.unknown_error

@Immutable
data class GithubUiState(
    val loading: Boolean = false,
    val items: List<GithubUpdate> = emptyList(),
    val checked: Boolean = false,
    val message: String? = null,
    /** 页面上的进度：已处理 / 总数，检测中才有意义。 */
    val progressDone: Int = 0,
    val progressTotal: Int = 0,
)

/** GitHub 页的「软件更新」子页：跟踪仓库的 Releases，和本机已装包对比给出可更新项。 */
class GithubUpdatesViewModel(
    private val repo: GithubUpdateRepository,
    private val downloads: DownloadRepository,
    private val uiPlatform: UiPlatform,
    private val installed: InstalledPackagesRepository,
    private val probe: com.app.market.platform.GithubPackageProbe,
    private val installerPrefs: InstallerPreferencesRepository,
) : ViewModel() {

    val tracked: StateFlow<List<GithubTrackedApp>> = repo.tracked

    val lastCheckedAt: StateFlow<Long> = repo.lastCheckedAt

    val downloadStates: StateFlow<Map<String, DownloadState>> = downloads.states

    private val _uiState = MutableStateFlow(GithubUiState())
    val uiState: StateFlow<GithubUiState> = _uiState.asStateFlow()

    /** 列表筛选档位与搜索词：放在 ViewModel 里，切到 Fork 子页再回来还保留。 */
    private val _filter = MutableStateFlow(0)
    val filter: StateFlow<Int> = _filter.asStateFlow()

    private val _keyword = MutableStateFlow("")
    val keyword: StateFlow<String> = _keyword.asStateFlow()

    /** 自定义分组：导入页里建的那些组，这里也能拿来筛列表。 */
    val groups: StateFlow<List<GithubGroup>> = repo.groups

    /** 当前按哪个分组建的组筛；null 表示不筛。 */
    private val _groupFilter = MutableStateFlow<String?>(null)
    val groupFilter: StateFlow<String?> = _groupFilter.asStateFlow()

    fun setGroupFilter(id: String?) {
        _groupFilter.value = id
    }

    fun setFilter(index: Int) {
        _filter.value = index
    }

    fun setKeyword(value: String) {
        _keyword.value = value
    }

    private var checkJob: kotlinx.coroutines.Job? = null

    /**
     * 检测轮次。取消是异步的：`cancel()` 立刻返回，旧协程要等下一个挂起点才真正退出，
     * 它的 `finally` 会去清 `loading` 和进度通知——取消后马上重开一轮时，这两件事会把
     * 新一轮的状态覆盖掉（按钮又变回可点、通知栏进度被清成空白）。
     * 每次开新一轮/取消都 +1，`finally` 里只有序数还是自己时才动状态。
     */
    private val checkGeneration = MutableStateFlow(0L)

    /** 应用自更新：查本仓库（fork）的 Release，和自己已装版本比。 */
    val appVersionName: String = uiPlatform.appVersionName

    init {
        viewModelScope.launch {
            // 分组被删掉后停在「不存在的组」上会是一片空白，跟着复位成不筛
            repo.groups.collect { list ->
                _groupFilter.value = _groupFilter.value?.takeIf { id -> list.any { it.id == id } }
            }
        }
    }

    private val _selfUpdate = MutableStateFlow<GithubUpdate?>(null)
    /** 自更新检查失败的原因。以前失败被 getOrNull 吞掉，界面只会「转一下就没反应」。 */
    private val _selfError = MutableStateFlow<String?>(null)
    val githubSearchEnabled: StateFlow<Boolean> = repo.githubSearchEnabled

    fun setGithubSearchEnabled(value: Boolean) {
        viewModelScope.launch { repo.setGithubSearchEnabled(value) }
    }

    val selfUpdate: StateFlow<GithubUpdate?> = _selfUpdate.asStateFlow()
    val selfError: StateFlow<String?> = _selfError.asStateFlow()

    private val _selfChecking = MutableStateFlow(false)
    val selfChecking: StateFlow<Boolean> = _selfChecking.asStateFlow()

    fun checkSelf() {
        if (_selfChecking.value) return
        val packageName = uiPlatform.appPackageName
        if (packageName.isBlank()) return
        // 占位必须在 launch 之前：协程真正开跑之前连点第二下会再发一次请求，
        // 两个请求前后脚写 _selfUpdate，后到的那个把结果覆盖掉
        _selfChecking.value = true
        viewModelScope.launch {
            try {
                val app = GithubTrackedApp(
                    owner = SELF_OWNER,
                    repo = SELF_REPO,
                    packageName = packageName,
                    label = "AppMarket",
                )
                val installedVersion = runCatching {
                    installed.installed().firstOrNull { it.packageName == packageName }?.versionName
                }.getOrNull().orEmpty()
                _selfError.value = null
                runCatchingCancellable { repo.checkOne(app) }
                    .onSuccess { item ->
                        _selfUpdate.value = item.copy(installedVersion = installedVersion)
                    }
                    .onFailure { error ->
                        // 失败就如实说，别把上一次的结果留在界面上当成本次结论
                        _selfUpdate.value = null
                        _selfError.value = getString(
                            Res.string.check_failed,
                            error.friendlyErrorMessage(getString(Res.string.check_updates_failed)),
                        )
                    }
            } finally {
                _selfChecking.value = false
            }
        }
    }

    fun downloadSelf() {
        val item = _selfUpdate.value ?: return
        // 设置页这张卡没有 message 区，downloadAsset 里的「没有 apk」「仅 Wi-Fi」只写 uiState.message，
        // 在设置页点了会毫无反应，所以这里先自检，把原因塞进 selfError 让卡片自己显示。
        val picked = item.assets.bestInstallableApk(uiPlatform.supportedAbis) ?: item.installableAsset()
        if (picked == null) {
            viewModelScope.launch { _selfError.value = getString(Res.string.github_release_no_apk) }
            return
        }
        if (repo.wifiOnly.value && uiPlatform.isMeteredNetwork) {
            viewModelScope.launch { _selfError.value = getString(Res.string.github_metered_download_hint) }
            return
        }
        _selfError.value = null
        downloadAsset(item, picked)
    }

    private val inspectSemaphore = Semaphore(4)

    /** 单个 APK 超过这个大小就不解析了，避免为了一次检查下几百兆。 */
    private val MAX_INSPECT_BYTES = 80L * 1024 * 1024

    /** 复用下载链路里的直连/镜像/令牌口径，把 APK 取下来交给平台读清单。 */
    private suspend fun inspectAsset(
        item: GithubUpdate,
        asset: com.app.market.domain.model.github.GithubAsset,
    ): ApkManifestInfo? {
        val token = repo.token.value
        // 和下载链路保持一致：公开资产优先走浏览器直链。api.github.com 的资源端点会 302 到
        // 带签名的对象存储地址，半路把 Authorization 带过去会被拒（这是「配了令牌反而查不出
        // 版本号」的原因）。只有直链缺失（老接口 / 私有资产）时才退回带令牌的资源端点。
        val useApi = asset.url.isBlank() && token.isNotBlank() && asset.id > 0
        val rawUrl = if (useApi) {
            "https://api.github.com/repos/${item.app.owner}/${item.app.repo}/releases/assets/${asset.id}"
        } else {
            asset.url
        }
        val headers = if (useApi) {
            mapOf(
                "Accept" to "application/octet-stream",
                "Authorization" to "Bearer $token",
                "X-GitHub-Api-Version" to "2022-11-28",
            )
        } else {
            emptyMap()
        }
        // 线路池统一在下载层处理，这里一律传原始地址，否则镜像前缀会把地址改成非 github.com，换线就失效
        return uiPlatform.inspectApk(rawUrl, headers)
    }

    private companion object {
        const val SELF_OWNER = "shinnaluo"
        const val SELF_REPO = "AppMarket"

        /** 检测会话名：前台服务按会话计数，另一个页面同时检测时不会互相停掉。 */
        const val SESSION = "github-updates"
    }

    /** 进入页面是否自动检查；默认关，设置页可开。 */
    val autoRefreshOnOpen: StateFlow<Boolean> = repo.autoRefreshOnOpen

    fun setAutoRefreshOnOpen(value: Boolean) {
        viewModelScope.launch { repo.setAutoRefreshOnOpen(value) }
    }

    /**
     * 省电白名单状态。
     *
     * 检测期间有 dataSync 前台服务兜底，但 HyperOS 等系统还要求应用被允许「后台运行」，
     * 否则进程照样会被强制冻结，表现就是进度停住、请求卡死。G-Update 也是这条前提。
     */
    val batteryGuardSupported: Boolean get() = uiPlatform.backgroundDownloadProtectionSupported

    private val _batteryProtected = MutableStateFlow(uiPlatform.isBackgroundDownloadProtected())
    val batteryProtected: StateFlow<Boolean> = _batteryProtected.asStateFlow()

    /** 从系统设置返回后重新读：用户可能刚把白名单打开。 */
    fun refreshBatteryGuard() {
        if (!batteryGuardSupported) return
        _batteryProtected.value = uiPlatform.isBackgroundDownloadProtected()
    }

    fun requestBatteryGuard() {
        if (!batteryGuardSupported) return
        if (uiPlatform.isBackgroundDownloadProtected()) {
            refreshBatteryGuard()
            return
        }
        uiPlatform.requestBackgroundDownloadProtection()
    }

    init {
        // 只把上一次的结果铺出来（缓存）：进页面不自动联网检查，
        // 要刷新由用户下拉或点右上角按钮；设置里开了「进入页面自动刷新」才自动跑。
        viewModelScope.launch {
            val cached = runCatching { repo.cachedUpdates() }.getOrDefault(emptyList())
            if (cached.isNotEmpty() && _uiState.value.items.isEmpty()) {
                _uiState.value = GithubUiState(items = cached.sortedForDisplay(), checked = true)
            }
        }
        // 刚导入的仓库还没检测过，缓存里当然没有它；以前页面就只显示缓存，
        // 用户导入完回到「软件更新」一片空白，只会认为导入失败。这里把跟踪列表里
        // 缺结果的补成一行「待检测」，点一次检测就会被真实结果替换。
        viewModelScope.launch {
            tracked.collect { apps ->
                _uiState.update { state ->
                    val have = state.items.map { it.app.key }.toSet()
                    val missing = apps.filter { it.key !in have }
                        .map { GithubUpdate(app = it, pending = true) }
                    if (missing.isEmpty()) {
                        state
                    } else {
                        state.copy(items = (state.items + missing).sortedForDisplay())
                    }
                }
            }
        }
    }

    fun check() {
        if (_uiState.value.loading) return
        checkJob?.cancel()
        val generation = checkGeneration.updateAndGet { it + 1 }
        checkJob = viewModelScope.launch {
            val previous = _uiState.value.items
            _uiState.update { it.copy(loading = true, message = null) }
            var reported = false
            val trackedTotal = tracked.value.size
            _uiState.update { it.copy(progressDone = 0, progressTotal = trackedTotal) }
            val checkingTitle = getString(Res.string.github_check_running_title)
            // 仓库进度回调不是 inline 的，只能在进入检测前先把文案模板取好
            val reposTemplate = getString(Res.string.github_check_repos_line)
            uiPlatform.showCheckProgress(
                checkingTitle,
                getString(Res.string.github_check_start_line, trackedTotal.toString()),
                0,
                trackedTotal,
                SESSION,
            )
            try {
                val locals = runCatching {
                    installed.installed().associateBy { it.packageName }
                }.getOrDefault(emptyMap())
                val attempt = runCatchingCancellable {
                    repo.checkAll { done, total ->
                        _uiState.update { it.copy(progressDone = done, progressTotal = total) }
                        uiPlatform.showCheckProgress(
                            checkingTitle,
                            reposTemplate
                                .replace("{done}", done.toString())
                                .replace("{total}", total.toString()),
                            done,
                            total,
                            SESSION,
                        )
                    }
                }
                val fresh = attempt.getOrNull()
                if (fresh == null) {
                    // 整轮检测失败（网络/限流）时不动列表：上一次的结果继续留在页面上，
                    // 只把失败原因挂出来，避免用户一刷新就白屏。
                    // 原因也要带上：只说「检测失败」时用户分不清是超时、限流还是没填令牌。
                    val reason = attempt.exceptionOrNull()
                        ?.friendlyErrorMessage(getString(Res.string.unknown_error))
                        ?.takeIf { it.isNotBlank() }
                    _uiState.update {
                        it.copy(
                            loading = false,
                            message = if (reason != null) {
                                getString(Res.string.github_check_kept_previous_reason, reason)
                            } else {
                                getString(Res.string.github_check_kept_previous)
                            },
                        )
                    }
                    reported = true
                    uiPlatform.clearCheckProgress(SESSION)
                    return@launch
                }
                val items = fresh.map { item ->
                    val local = locals[item.app.packageName]
                    val withVersion = item.copy(
                        installedVersion = local?.versionName.orEmpty(),
                        installedVersionCode = local?.versionCode ?: 0L,
                    )
                    val old = previous.firstOrNull { it.app.key == item.app.key }
                    // 单个仓库这次查不到（限流、404、超时）时沿用上次拿到的版本信息，
                    // 只标记这条检查失败，记录不丢。
                    if (withVersion.tag.isEmpty() && withVersion.error != null && old != null && old.hasRelease) {
                        old.copy(
                            installedVersion = withVersion.installedVersion,
                            installedVersionCode = withVersion.installedVersionCode,
                            error = withVersion.error,
                        )
                    } else {
                        withVersion
                    }
                }
                // 按包名 + versionCode 判断更新：把 Release 里的 APK 下到本地读一遍清单。
                // 为了不每次都重下：tag 和已装版本相同直接跳过；解析结果按
                // owner/repo@tag#assetId 记在本地，下次命中就直接用。
                // 先筛出真正要读包的条目，再拿它的数量当进度总数：以前总数取的是
                // 「有可安装 APK 的条目数」，而没装、已是同版本、包太大的条目在任务里会直接跳过，
                // 通知栏进度于是停在 3/12 这种地方，然后一下跳到结束。
                val candidates = items.mapNotNull { item ->
                    if (!item.hasRelease) return@mapNotNull null
                    val asset = item.assets.bestInstallableApk(uiPlatform.supportedAbis)
                        ?: return@mapNotNull null
                    if (asset.size > MAX_INSPECT_BYTES) return@mapNotNull null
                    // 本机没装这个包 → 本来就不会判「可更新」，不用为它下包
                    if (item.installedVersion.isBlank()) return@mapNotNull null
                    if (compareVersion(item.tag, item.installedVersion) == 0) return@mapNotNull null
                    item.app.key to (item to asset)
                }
                val inspectTotal = candidates.size
                val inspectDone = kotlinx.coroutines.flow.MutableStateFlow(0)
                val inspectedByKey = coroutineScope {
                    val results = candidates.map { (_, pair) ->
                        val (item, asset) = pair
                        async(Dispatchers.Default) {
                            val cacheKey = "${item.app.owner}/${item.app.repo}@${item.tag}#${asset.id}"
                            val cachedInfo = runCatching { repo.cachedManifest(cacheKey) }.getOrNull()
                            val info: ApkManifestInfo? = if (cachedInfo != null) {
                                ApkManifestInfo(cachedInfo.first, cachedInfo.second)
                            } else {
                                inspectSemaphore.withPermit {
                                    runCatching { inspectAsset(item, asset) }.getOrNull()
                                }?.also { parsed ->
                                    runCatching { repo.saveManifest(cacheKey, parsed.packageName, parsed.versionCode) }
                                }
                            }
                            val seen = inspectDone.updateAndGet { it + 1 }
                            _uiState.update { it.copy(progressDone = seen, progressTotal = inspectTotal) }
                            uiPlatform.showCheckProgress(
                                checkingTitle,
                                getString(
                                    Res.string.github_check_assets_line,
                                    seen.toString(),
                                    inspectTotal.toString(),
                                ),
                                seen,
                                inspectTotal,
                                SESSION,
                            )
                            if (info == null) return@async item
                            item.copy(
                                remotePackage = info.packageName,
                                remoteVersionCode = info.versionCode,
                                error = if (
                                    info.packageName.isNotEmpty() &&
                                    item.app.packageName.isNotEmpty() &&
                                    info.packageName != item.app.packageName
                                ) {
                                    getString(
                                        Res.string.github_package_mismatch,
                                        info.packageName,
                                        item.app.packageName,
                                    )
                                } else {
                                    item.error
                                },
                            )
                        }
                    }.awaitAll()
                    candidates.map { it.first }.zip(results).toMap()
                }
                val inspected = items.map { item -> inspectedByKey[item.app.key] ?: item }
                val sorted = inspected.sortedForDisplay()
                _uiState.value = GithubUiState(
                    loading = false,
                    items = sorted,
                    checked = true,
                )
                repo.markChecked()
                runCatching { repo.saveCachedUpdates(sorted) }
                reported = true
                val updates = sorted.count { it.hasUpdate }
                uiPlatform.showCheckResult(
                    getString(Res.string.github_check_done_title),
                    if (updates > 0) {
                        getString(Res.string.github_check_done_some, sorted.size.toString(), updates.toString())
                    } else {
                        getString(Res.string.github_check_done_none, sorted.size.toString())
                    },
                    6,
                    SESSION,
                    getString(Res.string.check_done_short),
                )
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Throwable) {
                val reason = error.friendlyErrorMessage(getString(Res.string.unknown_error))
                _uiState.update {
                    it.copy(loading = false, message = getString(Res.string.github_check_failed, reason))
                }
            } finally {
                // 已被新一轮接管时什么都别做：旧协程的 finally 会清掉新一轮的 loading 与进度通知
                if (checkGeneration.value == generation) {
                    _uiState.update { it.copy(loading = false) }
                    if (!reported) uiPlatform.clearCheckProgress(SESSION)
                }
            }
        }
    }

    /**
     * 列表顺序：可更新 → 已最新 → 无 Release → 检查失败；同类按 Release 发布时间倒序，
     * 再按名称兜底，保证每次刷新顺序稳定。
     */
    private fun List<GithubUpdate>.sortedForDisplay(): List<GithubUpdate> = sortedWith(
        compareBy<GithubUpdate> { update ->
            // 分段口径读 `tier`，和统计、筛选同源；这里只负责把四段排成 0..3
            when (update.tier) {
                GithubRowTier.UPDATABLE -> 0
                GithubRowTier.UP_TO_DATE -> 1
                GithubRowTier.NO_RELEASE -> 2
                GithubRowTier.FAILED -> 3
            }
        }
            .thenByDescending { it.publishedAt }
            .thenBy { it.app.label.ifBlank { it.app.repo }.lowercase() }
    )

    /** 取消这一轮检测：进度通知立刻收掉，列表保留上一次结果。 */
    fun cancelCheck() {
        // 先让旧协程的 finally 失效，再取消：否则它会在取消后把状态又改一遍
        checkGeneration.updateAndGet { it + 1 }
        checkJob?.cancel()
        checkJob = null
        _uiState.update { it.copy(loading = false) }
        uiPlatform.clearCheckProgress(SESSION)
    }

    /**
     * [raw] 支持 "owner/repo" 或整条仓库链接；包名留空时自动从最新 Release 里读。
     * 粘进来的如果是用户主页或星标列表，会指到「从星标导入」，而不是丢一句格式错误。
     */
    /**
     * 添加跟踪仓库。
     *
     * [onResult] 只在有明确结论时回调：成功 true，格式不支持/重复/包名读不到 false。
     * 界面据此决定要不要收起表单——原来不管成败都收，用户得把地址重新敲一遍。
     */
    fun add(raw: String, packageName: String, label: String, onResult: (Boolean) -> Unit = {}) {
        val link = RepoLink.parse(raw)
        viewModelScope.launch {
            when (link.kind) {
                RepoLinkKind.NONE -> {
                    _uiState.update { it.copy(message = getString(Res.string.github_repo_format_hint)) }
                    onResult(false)
                    return@launch
                }
                RepoLinkKind.USER -> {
                    _uiState.update { it.copy(message = getString(Res.string.github_link_is_user)) }
                    onResult(false)
                    return@launch
                }
                RepoLinkKind.LIST -> {
                    _uiState.update { it.copy(message = getString(Res.string.github_link_is_list)) }
                    onResult(false)
                    return@launch
                }
                RepoLinkKind.REPO -> Unit
            }
            val pkg = packageName.trim().ifBlank {
                _uiState.update { it.copy(message = null) }
                probe.probe(link.owner, link.repo).getOrDefault("")
            }
            if (pkg.isBlank()) {
                _uiState.update { it.copy(message = getString(Res.string.github_pkg_unreadable)) }
                onResult(false)
                return@launch
            }
            val ok = repo.add(link.owner, link.repo, pkg, label.trim())
            _uiState.update {
                it.copy(message = if (ok) null else getString(Res.string.github_repo_already_tracked))
            }
            onResult(ok)
            if (ok) check()
        }
    }

    fun remove(key: String) {
        viewModelScope.launch {
            repo.remove(key)
            _uiState.update { state -> state.copy(items = state.items.filterNot { it.app.key == key }) }
        }
    }

    /** 把该 Release 里第一个 APK 交给下载器，下完自动装。 */
    fun download(item: GithubUpdate) = downloadAsset(item, null)

    /**
     * 全部更新：把所有「可更新」的项一次排进下载队列。
     * 走应用自己的队列而不是系统下载管理器，避免一口气弹十几条系统通知。
     */
    fun downloadAll() {
        val targets = _uiState.value.items.filter {
            it.hasUpdate && it.installableAsset() != null
        }
        if (targets.isEmpty()) return
        if (repo.wifiOnly.value && uiPlatform.isMeteredNetwork) {
            viewModelScope.launch {
                _uiState.update { it.copy(message = getString(Res.string.github_metered_download)) }
            }
            return
        }
        var queued = 0
        targets.forEach { item ->
            val asset = item.installableAsset() ?: return@forEach
            enqueue(item, asset)
            queued++
        }
        viewModelScope.launch {
            _uiState.update { it.copy(message = getString(Res.string.github_queued_count, queued.toString())) }
        }
    }

    /**
     * 这个 Release 能拿去装的资产：优先 .apk；
     * 只有 zip 时退一步取 zip——安装链路会先解包再校验，解不出 apk 才报原来的失败。
     * 挑哪个包由 [bestInstallableArtifact] 决定：分 ABI、debug/release 同时挂时不会盲选。
     */
    private fun GithubUpdate.installableAsset(): com.app.market.domain.model.github.GithubAsset? =
        assets.bestInstallableArtifact(uiPlatform.supportedAbis)

    /** 指定资产下载；[asset] 为空时取第一个可安装资产。 */
    fun downloadAsset(item: GithubUpdate, asset: com.app.market.domain.model.github.GithubAsset?) {
        // 不少仓库只发 zip（里面才是 apk），这里把 zip 也当候选：
        // 安装链路会先解包再校验，解不出 apk 的话仍会走原来的失败提示。
        val picked = asset ?: item.installableAsset()
        if (picked == null) {
            viewModelScope.launch {
                _uiState.update { it.copy(message = getString(Res.string.github_release_no_apk)) }
            }
            return
        }
        if (repo.wifiOnly.value && uiPlatform.isMeteredNetwork) {
            viewModelScope.launch {
                _uiState.update { it.copy(message = getString(Res.string.github_metered_download_hint)) }
            }
            return
        }
        // 单条和批量统一走应用内队列：通知、进度、失败重试、安装弹窗只有一套规则。
        enqueue(item, picked)
    }

    /** 排进应用内下载队列：单条下载和批量更新都走这里。 */
    private fun enqueue(item: GithubUpdate, picked: com.app.market.domain.model.github.GithubAsset) {
        val token = repo.token.value
        // 公开仓库一律走浏览器直链：资源端点会 302 到带签名的对象存储地址，
        // 半路带着 Authorization 过去反而被拒，这是「GitHub 包下不动」的主因。
        // 只有直链缺失（老接口/私有资产）时才退回带令牌的资源端点。
        val directUrl = picked.url
        val useApi = directUrl.isBlank() && token.isNotBlank() && picked.id > 0
        val rawUrl = if (useApi) {
            "https://api.github.com/repos/${item.app.owner}/${item.app.repo}/releases/assets/${picked.id}"
        } else {
            directUrl
        }
        val headers = if (useApi) {
            mapOf(
                "Accept" to "application/octet-stream",
                "Authorization" to "Bearer $token",
                "X-GitHub-Api-Version" to "2022-11-28",
            )
        } else {
            emptyMap()
        }
        viewModelScope.launch {
            val target = runCatching { installerPrefs.downloadTarget() }.getOrDefault(DownloadTarget.BUILT_IN)
            if (target != DownloadTarget.BUILT_IN) {
                // 外置通道一律用浏览器直链：GitHub 的资源端点会 302 到签名地址，
                // 中间带 Authorization 反而会被拒（403），所以不带令牌的直链最稳。
                val direct = picked.url.ifBlank { rawUrl }
                val fileName = picked.name.ifBlank { "${item.app.repo}-${item.tag}.apk" }
                val handed = uiPlatform.downloadExternally(
                    url = direct,
                    fileName = fileName,
                    mimeType = "application/vnd.android.package-archive",
                    title = item.app.label.ifBlank { item.app.repo },
                    viaBrowser = target == DownloadTarget.BROWSER,
                )
                if (handed) {
                    val text = if (target == DownloadTarget.BROWSER) {
                        Res.string.github_external_browser
                    } else {
                        Res.string.github_external_system
                    }
                    _uiState.update { it.copy(message = getString(text)) }
                    return@launch
                }
            }
            downloads.start(
                DownloadMeta(
                    appId = 0L,
                    packageName = item.app.packageName,
                    displayName = item.app.label,
                    versionName = item.tag,
                    versionCode = 0L,
                    url = rawUrl,
                    size = picked.size,
                    changeLog = item.notes,
                    requestHeaders = headers,
                    checksum = picked.digest,
                ),
            )
        }
    }

    val wifiOnly: StateFlow<Boolean> = repo.wifiOnly

    fun setWifiOnly(value: Boolean) {
        viewModelScope.launch { repo.setWifiOnly(value) }
    }

    private val _rate = MutableStateFlow<com.app.market.domain.model.github.GithubRateLimit?>(null)
    val rate: StateFlow<com.app.market.domain.model.github.GithubRateLimit?> = _rate.asStateFlow()

    fun refreshRate() {
        viewModelScope.launch { _rate.value = repo.rateLimit().getOrNull() }
    }

    fun setPreferPrerelease(item: GithubUpdate, value: Boolean) {
        viewModelScope.launch {
            repo.setPreferPrerelease(item.app.key, value)
            check()
        }
    }

    fun setCheckActions(item: GithubUpdate, value: Boolean) {
        viewModelScope.launch {
            repo.setCheckActions(item.app.key, value)
            check()
        }
    }

    /** 撤销「忽略此版本」：仓库维度记空串即清除。 */
    fun cancelIgnoreTag(item: GithubUpdate) {
        viewModelScope.launch {
            repo.ignoreTag(item.app.key, "")
            _uiState.update { state ->
                state.copy(items = state.items.map { if (it.app.key == item.app.key) it.copy(app = it.app.copy(ignoredTag = "")) else it })
            }
        }
    }

    fun ignoreTag(item: GithubUpdate) {
        viewModelScope.launch {
            repo.ignoreTag(item.app.key, item.tag)
            _uiState.update { state ->
                state.copy(items = state.items.map { if (it.app.key == item.app.key) it.copy(app = it.app.copy(ignoredTag = item.tag)) else it })
            }
        }
    }

    /** 复制资产直链（可用于外部下载器）。 */
    fun copyText(text: String) {
        uiPlatform.copyToClipboard(text)
        viewModelScope.launch { uiPlatform.showToast(getString(Res.string.link_copied)) }
    }

    fun openUrl(url: String) {
        uiPlatform.openUrl(url)
    }

    fun clearMessage() = _uiState.update { it.copy(message = null) }
}
