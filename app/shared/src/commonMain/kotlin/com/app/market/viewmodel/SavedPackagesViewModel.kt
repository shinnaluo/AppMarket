package com.app.market.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.market.domain.model.download.DownloadPhase
import com.app.market.domain.model.installer.SavedPackage
import com.app.market.domain.repository.DownloadRepository
import com.app.market.domain.repository.SavedPackageRepository
import com.app.market.platform.UiPlatform
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import com.app.market.resources.delete_failed
import com.app.market.resources.delete_failed_count
import com.app.market.resources.load_failed
import com.app.market.resources.Res

data class SavedPackagesUiState(
    val loading: Boolean = false,
    val packages: List<SavedPackage> = emptyList(),
    val installingPackage: SavedPackage? = null,
    val installedPackage: SavedPackage? = null,
)

class SavedPackagesViewModel(
    private val service: SavedPackageRepository,
    private val downloads: DownloadRepository,
    private val uiPlatform: UiPlatform,
) : ViewModel() {
    private val _uiState = MutableStateFlow(SavedPackagesUiState(loading = true))
    val uiState: StateFlow<SavedPackagesUiState> = _uiState.asStateFlow()
    private var installRequestJob: Job? = null

    init {
        refresh()
        observeInstallState()
    }

    /**
     * [showLoading] 只在「页面上还没有东西」的场合才置加载态。
     * 删除后的校准刷新如果也置一次，界面会整屏转圈、把仍在的列表顶到屏外。
     */
    fun refresh(showLoading: Boolean = true) {
        viewModelScope.launch {
            if (showLoading) _uiState.update { it.copy(loading = true) }
            val result = runCatchingCancellable { service.list() }
            // 读取失败时不要用空列表覆盖，否则界面会误显示「没有已保存的安装包」
            if (result.isFailure) {
                result.exceptionOrNull()?.let { cause ->
                    uiPlatform.showToast(
                        cause.friendlyErrorMessage(getString(Res.string.load_failed)),
                    )
                }
                _uiState.update { it.copy(loading = false) }
            } else {
                _uiState.update { it.copy(loading = false, packages = result.getOrThrow()) }
            }
        }
    }

    fun install(pkg: SavedPackage) {
        if (_uiState.value.installingPackage != null) return
        _uiState.update {
            it.copy(
                installingPackage = pkg,
                installedPackage = null,
            )
        }
        installRequestJob = viewModelScope.launch {
            runCatchingCancellable { service.install(pkg.id) }
                .onFailure { clearInstallingPackage(pkg.id) }
        }
    }

    fun dismissInstallSuccess() {
        _uiState.update { it.copy(installedPackage = null) }
    }

    fun delete(pkg: SavedPackage) {
        viewModelScope.launch {
            runCatchingCancellable { service.delete(pkg.id) }
                .onSuccess {
                    // 即时从列表摘掉，别等一次整页刷新：那一下会让列表整屏转圈再回来
                    _uiState.update { state ->
                        state.copy(packages = state.packages.filterNot { it.id == pkg.id })
                    }
                }
                .onFailure {
                    uiPlatform.showToast(it.friendlyErrorMessage(getString(Res.string.delete_failed)))
                    refresh(showLoading = false)
                }
        }
    }

    /**
     * 批量删除：安装包攒几十个以后逐条点太慢。
     * 单个失败不打断整批，最后统一刷新一次列表。
     */
    fun deleteMany(pkgs: List<SavedPackage>) {
        if (pkgs.isEmpty()) return
        viewModelScope.launch {
            // 几十个包逐个删要好几秒。以前这里整屏置加载态，列表被一个转圈顶出屏幕，
            // 用户既看不到进度也判断不了有没有删对；现在保留列表，删掉一条就摘一条。
            var failed = 0
            pkgs.forEach { pkg ->
                runCatchingCancellable { service.delete(pkg.id) }
                    .onSuccess {
                        _uiState.update { state ->
                            state.copy(packages = state.packages.filterNot { it.id == pkg.id })
                        }
                    }
                    .onFailure { failed++ }
            }
            if (failed > 0) {
                // 一批几十个里挂掉几个，只说「删除失败」等于没说，带上条数
                uiPlatform.showToast(
                    getString(Res.string.delete_failed_count, failed),
                )
                // 只有存在失败时才需要回读校验，成功路径的本地移除已经是准的
                refresh(showLoading = false)
            }
        }
    }

    private fun observeInstallState() {
        viewModelScope.launch {
            downloads.installedPackages.collect { packageName ->
                val target = _uiState.value.installingPackage
                    ?.takeIf { it.packageName == packageName }
                    ?: return@collect
                _uiState.update { state ->
                    if (state.installingPackage?.id == target.id) {
                        state.copy(
                            installingPackage = null,
                            installedPackage = target,
                        )
                    } else {
                        state
                    }
                }
                runCatchingCancellable { service.list() }
                    .onSuccess { packages ->
                        _uiState.update { it.copy(packages = packages) }
                    }
            }
        }
        viewModelScope.launch {
            downloads.states.collect { states ->
                val installing = _uiState.value.installingPackage ?: return@collect
                val installState = states[installing.packageName] ?: return@collect
                val stopped = installState.phase == DownloadPhase.FAILED ||
                        (installState.phase == DownloadPhase.DOWNLOADED && installState.errorMessage.isNotBlank())
                if (stopped) clearInstallingPackage(installing.id)
            }
        }
    }

    private fun clearInstallingPackage(id: String) {
        _uiState.update { state ->
            if (state.installingPackage?.id == id) {
                state.copy(installingPackage = null)
            } else {
                state
            }
        }
    }
}
