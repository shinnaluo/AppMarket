package com.app.market.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.market.domain.model.installer.DownloadMirror
import com.app.market.domain.model.installer.DownloadTarget
import com.app.market.domain.model.installer.MirrorProbe
import com.app.market.domain.model.installer.MirrorProbeState
import com.app.market.domain.model.installer.InstallerCandidate
import com.app.market.domain.model.installer.InstallerMode
import com.app.market.domain.repository.DownloadMirrorRepository
import com.app.market.domain.repository.InstallerDiscoveryRepository
import com.app.market.domain.repository.InstallerPreferencesRepository
import com.app.market.platform.UiPlatform
import com.app.market.resources.Res
import com.app.market.resources.installer_candidates_failed
import com.app.market.resources.mirror_add_empty
import com.app.market.resources.mirror_add_result
import com.app.market.resources.mirror_probe_done
import org.jetbrains.compose.resources.getString
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class InstallerSettingsUiState(
    val mode: InstallerMode = InstallerMode.STANDARD,
    val saveToDownloads: Boolean = false,
    val downloadTarget: DownloadTarget = DownloadTarget.BUILT_IN,
    val userActionNotRequiredConfigurable: Boolean = false,
    val userActionNotRequiredEnabled: Boolean = false,
    val deltaUpdateSupported: Boolean = false,
    val deltaUpdateEnabled: Boolean = false,
    val deltaFallbackNoticeEnabled: Boolean = true,
    val focusNotificationSupported: Boolean = false,
    val xiaomiIslandSupported: Boolean = false,
    val xiaomiIslandOptimizationEnabled: Boolean = false,
    val installationSupported: Boolean = false,
    val backgroundProtectionSupported: Boolean = false,
    val backgroundProtected: Boolean = true,
    val fullScreenIntentConfigurable: Boolean = false,
    val fullScreenIntentAllowed: Boolean = true,
    val installerCandidates: List<InstallerCandidate> = emptyList(),
    val thirdPartyInstallerPackage: String = "",
    val showInstallerPicker: Boolean = false,
    val mirrorAutoSelect: Boolean = true,
    val mirrors: List<MirrorRow> = emptyList(),
    val mirrorBusy: Boolean = false,
    val mirrorMessage: String? = null,
    /** 自建线路粘贴框的原文，每行一条。 */
    val mirrorDraft: String = "",
)

/** 设置页一行线路：配置 + 上一次体检结论。 */
@Immutable
data class MirrorRow(
    val mirror: DownloadMirror,
    val enabled: Boolean,
    val probe: MirrorProbe = MirrorProbe(),
)

class InstallerSettingsViewModel(
    private val controller: InstallerPreferencesRepository,
    private val discovery: InstallerDiscoveryRepository,
    private val platform: UiPlatform,
    private val mirrors: DownloadMirrorRepository,
) : ViewModel() {

    private val installationSupported = platform.packageInstallationSupported

    private val _uiState = MutableStateFlow(
        InstallerSettingsUiState(installationSupported = installationSupported)
    )
    val uiState: StateFlow<InstallerSettingsUiState> = _uiState.asStateFlow()

    /**
     * 进页面后要直接滚到的区块。
     *
     * 设置页里「下载线路」这一行是给旧下载加速做迁移提示用的，点进去本来只落在页面顶部，
     * 还得自己在安装设置里往下翻。带上区块标记，进页面滚过去一次就清掉。
     */
    private val _pendingSection = MutableStateFlow<String?>(null)
    val pendingSection: StateFlow<String?> = _pendingSection.asStateFlow()

    fun requestSection(key: String) {
        _pendingSection.value = key
    }

    fun consumeSection() {
        _pendingSection.value = null
    }

    init {
        viewModelScope.launch {
            // 偏好读取链路上任何一环抛错都不应让设置页崩溃：失败即保留默认值
            runCatchingCancellable { loadInitialState() }
        }
        viewModelScope.launch { runCatchingCancellable { reloadMirrors() } }
    }

    /** 线路列表跟着开关状态走；探测结果只保存在本次页面生命周期里。 */
    private suspend fun reloadMirrors(probes: Map<String, MirrorProbe> = emptyMap()) {
        val enabled = mirrors.enabledIds()
        val rows = mirrors.mirrors().map { mirror ->
            MirrorRow(
                mirror = mirror,
                enabled = mirror.id in enabled,
                probe = probes[mirror.id] ?: MirrorProbe(),
            )
        }
        val auto = mirrors.autoSelectEnabled()
        _uiState.update { it.copy(mirrors = rows, mirrorAutoSelect = auto) }
    }

    fun setMirrorAutoSelect(enabled: Boolean) {
        _uiState.update { it.copy(mirrorAutoSelect = enabled) }
        viewModelScope.launch { runCatchingCancellable { mirrors.setAutoSelectEnabled(enabled) } }
    }

    fun setMirrorEnabled(id: String, enabled: Boolean) {
        _uiState.update { state ->
            state.copy(mirrors = state.mirrors.map { if (it.mirror.id == id) it.copy(enabled = enabled) else it })
        }
        viewModelScope.launch { runCatchingCancellable { mirrors.setEnabled(id, enabled) } }
    }

    /** 体检全部线路。没有真实文件可测时只验连通性，结论会标成「仅连通」。 */
    fun probeMirrors() {
        if (_uiState.value.mirrorBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(mirrorBusy = true, mirrorMessage = null) }
            val ids = _uiState.value.mirrors.map { it.mirror.id }
            val probes = runCatchingCancellable { mirrors.probe(ids, null) }.getOrDefault(emptyMap())
            reloadMirrors(probes)
            // 只有真拿到首包字节（FAST / SLOW）才算可用。以前写成「state != DEAD」，
            // 而 UNKNOWN 也是非 DEAD：一次请求都没发出去（或整体探测失败、map 为空）时会
            // 报「N 条中 N 条可用」，把「没测」说成「可用」。
            val ok = probes.values.count {
                it.state == MirrorProbeState.FAST || it.state == MirrorProbeState.SLOW
            }
            val message = getString(Res.string.mirror_probe_done, ok.toString(), ids.size.toString())
            _uiState.update { it.copy(mirrorBusy = false, mirrorMessage = message) }
        }
    }

    fun clearMirrorMessage() {
        _uiState.update { it.copy(mirrorMessage = null) }
    }

    fun setMirrorDraft(text: String) {
        _uiState.update { it.copy(mirrorDraft = text) }
    }

    /**
     * 批量导入自建线路。
     *
     * 仓储层一直有 addCustom(prefix)，但设置页既没有输入框也没有删除入口：内置那几条
     * 一旦全被墙，用户没有任何补线路的手段，只能等发版。这里把「每行一条地址」的纯文本
     * 清单一次贴进来，逐条交给 addCustom（去重、协议校验仍归它管），只负责切分与汇总。
     *
     * 切分同时认换行、逗号、分号、制表符与空格，并去掉行首的项目符号与 `#` 之后的行内注释，
     * 这样别处抄来的清单（带 `- ` 前缀或尾注）也能直接用。
     */
    fun addMirrorDraft() {
        val raw = _uiState.value.mirrorDraft
        if (raw.isBlank()) {
            viewModelScope.launch {
                _uiState.update { it.copy(mirrorMessage = getString(Res.string.mirror_add_empty)) }
            }
            return
        }
        viewModelScope.launch {
            // 先按行剥掉整行注释，再在行内按逗号/分号/制表符/空白切开：
            // 反过来先切再剥，`# 说明文字` 会被切成 `#` 与 `说明文字` 两个 token，
            // 说明文字就会当成一条线路地址送去 addCustom。
            val tokens = mutableListOf<String>()
            raw.split('\n', '\r').forEach { line ->
                line.substringBefore('#').split(',', '，', ';', '；', '\t', ' ').forEach { piece ->
                    val candidate = piece.trim().trimStart('-', '*', '·').trim()
                    if (candidate.isNotEmpty() && candidate !in tokens) tokens += candidate
                }
            }
            if (tokens.isEmpty()) {
                _uiState.update { it.copy(mirrorMessage = getString(Res.string.mirror_add_empty)) }
                return@launch
            }
            var added = 0
            for (token in tokens) {
                if (mirrors.addCustom(token) != null) added++
            }
            if (added == 0) {
                _uiState.update {
                    it.copy(
                        mirrorMessage = getString(
                            Res.string.mirror_add_result,
                            "0",
                            tokens.size.toString(),
                        )
                    )
                }
                return@launch
            }
            reloadMirrors()
            val message = getString(
                Res.string.mirror_add_result,
                added.toString(),
                (tokens.size - added).toString(),
            )
            _uiState.update { current -> current.copy(mirrorMessage = message, mirrorDraft = "") }
        }
    }

    /** 删除一条自建线路；内置线路不在 UI 上给删除入口。 */
    fun removeMirror(id: String) {
        viewModelScope.launch {
            mirrors.removeCustom(id)
            reloadMirrors()
        }
    }

    private suspend fun loadInitialState() {
        // 枚举候选失败（系统偶发报错）与「确实没有第三方安装器」不是一回事：
        // 前者不能当成空列表，否则下面会把用户选好的安装器和模式一起重置掉。
        val discoveryResult = if (installationSupported) {
            runCatchingCancellable { discovery.listCandidates() }
        } else {
            null
        }
        val candidates = discoveryResult?.getOrNull().orEmpty()
        val discoveryFailed = discoveryResult?.isFailure == true
        val persistedPackage = controller.thirdPartyInstallerPackage()
        val selectedPackage = if (discoveryFailed) {
            persistedPackage
        } else {
            persistedPackage.takeIf { packageName ->
                candidates.any { it.packageName == packageName }
            }.orEmpty()
        }
        val persistedMode = controller.mode()
        val mode = if (persistedMode == InstallerMode.THIRD_PARTY && selectedPackage.isBlank()) {
            controller.setMode(InstallerMode.STANDARD)
            InstallerMode.STANDARD
        } else {
            persistedMode
        }
        if (persistedPackage.isNotBlank() && selectedPackage.isBlank()) {
            controller.setThirdPartyInstallerPackage("")
        }
        // 读取链路上的值先提局部变量；末尾用 update copy 合并，
        // 不能整体重建 _uiState：另一路 reloadMirrors() 可能已写入线路列表与自动选择，
        // 整体赋值会把它们重置成缺省。
        val saveToDownloads = controller.saveToDownloads()
        val downloadTarget = controller.downloadTarget()
        val uanrConfigurable = controller.userActionNotRequiredConfigurable()
        val uanrEnabled = controller.userActionNotRequiredEnabled()
        val deltaSupported = controller.deltaUpdateSupported()
        val deltaEnabled = controller.deltaUpdateEnabled()
        val deltaFallback = controller.deltaFallbackNoticeEnabled()
        val focusSupported = controller.focusNotificationSupported()
        val islandSupported = controller.xiaomiIslandSupported()
        val islandEnabled = controller.xiaomiIslandOptimizationEnabled()
        val backgroundProtected = platform.isBackgroundDownloadProtected()
        val fullScreenIntentAllowed = platform.isFullScreenIntentAllowed()
        _uiState.update { current ->
            current.copy(
                mode = mode,
                saveToDownloads = saveToDownloads,
                downloadTarget = downloadTarget,
                userActionNotRequiredConfigurable = uanrConfigurable,
                userActionNotRequiredEnabled = uanrEnabled,
                deltaUpdateSupported = deltaSupported,
                deltaUpdateEnabled = deltaEnabled,
                deltaFallbackNoticeEnabled = deltaFallback,
                focusNotificationSupported = focusSupported,
                xiaomiIslandSupported = islandSupported,
                xiaomiIslandOptimizationEnabled = islandEnabled,
                installationSupported = installationSupported,
                backgroundProtectionSupported = platform.backgroundDownloadProtectionSupported,
                backgroundProtected = backgroundProtected,
                fullScreenIntentConfigurable = platform.fullScreenIntentConfigurable,
                fullScreenIntentAllowed = fullScreenIntentAllowed,
                installerCandidates = candidates,
                thirdPartyInstallerPackage = selectedPackage,
            )
        }
    }

    // 从系统设置返回后状态会变，页面回到前台时重新读一次
    fun refreshBackgroundProtection() {
        if (!platform.backgroundDownloadProtectionSupported) return
        val protected = platform.isBackgroundDownloadProtected()
        _uiState.update { if (it.backgroundProtected == protected) it else it.copy(backgroundProtected = protected) }
    }

    /** 从系统设置回来重读全屏通知授权状态。 */
    fun refreshFullScreenIntent() {
        val configurable = platform.fullScreenIntentConfigurable
        val allowed = platform.isFullScreenIntentAllowed()
        _uiState.update {
            if (it.fullScreenIntentConfigurable == configurable && it.fullScreenIntentAllowed == allowed) {
                it
            } else {
                it.copy(fullScreenIntentConfigurable = configurable, fullScreenIntentAllowed = allowed)
            }
        }
    }

    /** 打开系统的「全屏通知」授权页；已授权或系统不支持时不做任何跳转。 */
    fun requestFullScreenIntent() {
        if (!platform.fullScreenIntentConfigurable) return
        if (platform.isFullScreenIntentAllowed()) {
            refreshFullScreenIntent()
            return
        }
        platform.openFullScreenIntentSettings()
    }

    /** 拉起白名单/省电策略页面；已授权时不做任何跳转。 */
    fun requestBackgroundProtection() {
        if (!platform.backgroundDownloadProtectionSupported) return
        if (platform.isBackgroundDownloadProtected()) {
            refreshBackgroundProtection()
            return
        }
        platform.requestBackgroundDownloadProtection()
    }

    fun setMode(mode: InstallerMode) {
        if (mode == InstallerMode.THIRD_PARTY) {
            showThirdPartyInstallerPicker()
            return
        }
        _uiState.update { it.copy(mode = mode) }
        viewModelScope.launch { controller.setMode(mode) }
    }

    fun showThirdPartyInstallerPicker() {
        if (!installationSupported) return
        _uiState.update { it.copy(showInstallerPicker = true) }
        viewModelScope.launch {
            val result = runCatchingCancellable { discovery.listCandidates() }
            val candidates = result.getOrNull()
            if (candidates == null) {
                // 读取失败时保留原来的选择，别因为一次枚举失败把配置清了
                platform.showToast(getString(Res.string.installer_candidates_failed))
                _uiState.update { it.copy(showInstallerPicker = false) }
                return@launch
            }
            val selectedPackage = _uiState.value.thirdPartyInstallerPackage.takeIf { packageName ->
                candidates.any { it.packageName == packageName }
            }.orEmpty()
            if (_uiState.value.mode == InstallerMode.THIRD_PARTY && selectedPackage.isBlank()) {
                controller.setMode(InstallerMode.STANDARD)
            }
            if (_uiState.value.thirdPartyInstallerPackage.isNotBlank() && selectedPackage.isBlank()) {
                controller.setThirdPartyInstallerPackage("")
            }
            _uiState.update {
                it.copy(
                    mode = if (it.mode == InstallerMode.THIRD_PARTY && selectedPackage.isBlank()) {
                        InstallerMode.STANDARD
                    } else {
                        it.mode
                    },
                    installerCandidates = candidates,
                    thirdPartyInstallerPackage = selectedPackage,
                )
            }
        }
    }

    fun dismissThirdPartyInstallerPicker() {
        _uiState.update { it.copy(showInstallerPicker = false) }
    }

    fun selectThirdPartyInstaller(candidate: InstallerCandidate) {
        if (_uiState.value.installerCandidates.none { it.packageName == candidate.packageName }) return
        _uiState.update {
            it.copy(
                mode = InstallerMode.THIRD_PARTY,
                thirdPartyInstallerPackage = candidate.packageName,
                showInstallerPicker = false,
            )
        }
        viewModelScope.launch {
            controller.setThirdPartyInstallerPackage(candidate.packageName)
            controller.setMode(InstallerMode.THIRD_PARTY)
        }
    }

    fun setSaveToDownloads(enabled: Boolean) {
        _uiState.update { it.copy(saveToDownloads = enabled) }
        viewModelScope.launch { controller.setSaveToDownloads(enabled) }
    }

    fun setDownloadTarget(target: DownloadTarget) {
        _uiState.update { it.copy(downloadTarget = target) }
        viewModelScope.launch { controller.setDownloadTarget(target) }
    }

    fun setUserActionNotRequiredEnabled(enabled: Boolean) {
        val state = _uiState.value
        if (state.mode != InstallerMode.STANDARD || !state.userActionNotRequiredConfigurable) return
        _uiState.update { it.copy(userActionNotRequiredEnabled = enabled) }
        viewModelScope.launch { controller.setUserActionNotRequiredEnabled(enabled) }
    }

    fun setDeltaFallbackNoticeEnabled(enabled: Boolean) {
        _uiState.update { it.copy(deltaFallbackNoticeEnabled = enabled) }
        viewModelScope.launch { controller.setDeltaFallbackNoticeEnabled(enabled) }
    }

    fun setDeltaUpdateEnabled(enabled: Boolean) {
        if (!_uiState.value.deltaUpdateSupported) return
        _uiState.update { it.copy(deltaUpdateEnabled = enabled) }
        viewModelScope.launch { controller.setDeltaUpdateEnabled(enabled) }
    }

    fun setXiaomiIslandOptimizationEnabled(enabled: Boolean) {
        _uiState.update { it.copy(xiaomiIslandOptimizationEnabled = enabled) }
        viewModelScope.launch { controller.setXiaomiIslandOptimizationEnabled(enabled) }
    }

    companion object {
        /** 下载线路那一段的区块标记，见 [pendingSection]。 */
        const val SECTION_MIRRORS = "mirror"
    }
}
