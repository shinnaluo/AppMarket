package com.app.market.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.market.domain.model.download.DownloadMeta
import com.app.market.domain.model.download.DownloadState
import com.app.market.domain.model.github.GithubTrackedApp
import com.app.market.domain.model.github.GithubUpdate
import com.app.market.domain.repository.DownloadRepository
import com.app.market.domain.repository.GithubUpdateRepository
import com.app.market.domain.repository.InstalledPackagesRepository
import com.app.market.platform.UiPlatform
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class GithubUiState(
    val loading: Boolean = false,
    val items: List<GithubUpdate> = emptyList(),
    val checked: Boolean = false,
    val message: String? = null,
)

/** GitHub 页的「软件更新」子页：跟踪仓库的 Releases，和本机已装包对比给出可更新项。 */
class GithubUpdatesViewModel(
    private val repo: GithubUpdateRepository,
    private val downloads: DownloadRepository,
    private val uiPlatform: UiPlatform,
    private val installed: InstalledPackagesRepository,
) : ViewModel() {

    val tracked: StateFlow<List<GithubTrackedApp>> = repo.tracked

    val lastCheckedAt: StateFlow<Long> = repo.lastCheckedAt

    val downloadStates: StateFlow<Map<String, DownloadState>> = downloads.states

    private val _uiState = MutableStateFlow(GithubUiState())
    val uiState: StateFlow<GithubUiState> = _uiState.asStateFlow()

    private var checkJob: kotlinx.coroutines.Job? = null

    /** 应用自更新：查本仓库（fork）的 Release，和自己已装版本比。 */
    val appVersionName: String = uiPlatform.appVersionName.ifBlank { "未知" }

    private val _selfUpdate = MutableStateFlow<GithubUpdate?>(null)
    val githubSearchEnabled: StateFlow<Boolean> = repo.githubSearchEnabled

    fun setGithubSearchEnabled(value: Boolean) {
        viewModelScope.launch { repo.setGithubSearchEnabled(value) }
    }

    val selfUpdate: StateFlow<GithubUpdate?> = _selfUpdate.asStateFlow()

    private val _selfChecking = MutableStateFlow(false)
    val selfChecking: StateFlow<Boolean> = _selfChecking.asStateFlow()

    fun checkSelf() {
        if (_selfChecking.value) return
        val packageName = uiPlatform.appPackageName
        if (packageName.isBlank()) return
        viewModelScope.launch {
            _selfChecking.value = true
            val app = GithubTrackedApp(
                owner = SELF_OWNER,
                repo = SELF_REPO,
                packageName = packageName,
                label = "AppMarket",
            )
            val installedVersion = runCatching {
                installed.installed().firstOrNull { it.packageName == packageName }?.versionName
            }.getOrNull().orEmpty()
            val item = runCatching { repo.checkOne(app) }.getOrNull()
            _selfUpdate.value = item?.copy(installedVersion = installedVersion)
            _selfChecking.value = false
        }
    }

    fun downloadSelf() {
        _selfUpdate.value?.let { downloadAsset(it, it.assets.firstOrNull { a -> a.name.endsWith(".apk", true) }) }
    }

    private companion object {
        const val SELF_OWNER = "shinnaluo"
        const val SELF_REPO = "AppMarket"
    }

    /** 后台定时检查间隔（小时），0 = 关闭；只有 Android 生效。 */
    val checkIntervalHours: StateFlow<Int> = repo.checkIntervalHours

    fun setCheckInterval(hours: Int) {
        viewModelScope.launch {
            repo.setCheckInterval(hours)
            uiPlatform.scheduleBackgroundCheck(hours)
        }
    }

    /** 桌面端没有后台任务，设置里就不显示这一项 */
    val backgroundCheckSupported: Boolean = uiPlatform.backgroundCheckSupported

    init {
        check()
    }

    fun check() {
        if (_uiState.value.loading) return
        checkJob?.cancel()
        checkJob = viewModelScope.launch {
            _uiState.update { it.copy(loading = true, message = null) }
            val versions = runCatching {
                installed.installed().associate { it.packageName to it.versionName }
            }.getOrDefault(emptyMap())
            val items = runCatching { repo.checkAll() }.getOrElse { emptyList() }
                .map { item -> item.copy(installedVersion = versions[item.app.packageName].orEmpty()) }
            _uiState.value = GithubUiState(loading = false, items = items, checked = true)
            repo.markChecked()
        }
    }

    /** [raw] 支持 "owner/repo" 或整条仓库链接。 */
    fun add(raw: String, packageName: String, label: String) {
        val (owner, name) = repo.parseRepoUrl(raw) ?: run {
            _uiState.update { it.copy(message = "仓库格式应为 owner/repo 或 GitHub 链接") }
            return
        }
        if (packageName.isBlank()) {
            _uiState.update { it.copy(message = "需要填写已安装应用的包名") }
            return
        }
        viewModelScope.launch {
            val ok = repo.add(owner, name, packageName.trim(), label.trim())
            _uiState.update { it.copy(message = if (ok) null else "该仓库已在跟踪列表里") }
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

    /** 指定资产下载；[asset] 为空时取第一个 apk。 */
    fun downloadAsset(item: GithubUpdate, asset: com.app.market.domain.model.github.GithubAsset?) {
        val picked = asset ?: item.assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }
        if (picked == null) {
            _uiState.update { it.copy(message = "这条 Release 没有 APK 资源") }
            return
        }
        if (repo.wifiOnly.value && uiPlatform.isMeteredNetwork) {
            _uiState.update { it.copy(message = "当前是移动网络，按设置不自动下载；连上 Wi-Fi 再点，或到 GitHub 页关掉「仅 Wi-Fi」") }
            return
        }
        val token = repo.token.value
        // 有令牌且拿得到资产 id 时走 API 直连，私有仓库也能下；否则用浏览器地址。
        val useApi = token.isNotBlank() && picked.id > 0
        val rawUrl = if (useApi) {
            "https://api.github.com/repos/${item.app.owner}/${item.app.repo}/releases/assets/${picked.id}"
        } else {
            picked.url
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
        // 优先交给系统下载管理器：退出应用/被冻结也不会中断，完成通知点一下即安装。
        val finalUrl = com.app.market.domain.model.github.GithubMirror.route(rawUrl, if (useApi) "" else repo.mirrorPrefix.value)
        val fileName = picked.name.ifBlank { "${item.app.repo}-${item.tag}.apk" }
        if (uiPlatform.systemDownload(finalUrl, fileName, headers)) {
            uiPlatform.showToast("已交给系统下载，通知栏可看进度")
            return
        }
        downloads.start(
            DownloadMeta(
                appId = 0L,
                packageName = item.app.packageName,
                displayName = item.app.label,
                versionName = item.tag,
                versionCode = 0L,
                url = com.app.market.domain.model.github.GithubMirror.route(rawUrl, if (useApi) "" else repo.mirrorPrefix.value),
                size = picked.size,
                changeLog = item.notes,
                requestHeaders = headers,
            ),
        )
    }

    val mirrorPrefix: StateFlow<String> = repo.mirrorPrefix

    val wifiOnly: StateFlow<Boolean> = repo.wifiOnly

    fun setWifiOnly(value: Boolean) {
        viewModelScope.launch { repo.setWifiOnly(value) }
    }

    private val _rate = MutableStateFlow<com.app.market.domain.model.github.GithubRateLimit?>(null)
    val rate: StateFlow<com.app.market.domain.model.github.GithubRateLimit?> = _rate.asStateFlow()

    fun refreshRate() {
        viewModelScope.launch { _rate.value = repo.rateLimit().getOrNull() }
    }

    fun setMirror(prefix: String) {
        viewModelScope.launch { repo.setMirrorPrefix(prefix) }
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
        uiPlatform.showToast("已复制链接")
    }

    fun openUrl(url: String) {
        uiPlatform.openUrl(url)
    }

    fun clearMessage() = _uiState.update { it.copy(message = null) }
}
