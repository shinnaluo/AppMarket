package com.app.market.viewmodel

import com.app.market.resources.Res
import org.jetbrains.compose.resources.getString
import com.app.market.resources.backup_export_failed
import com.app.market.resources.backup_export_no_write
import com.app.market.resources.backup_exported_to
import com.app.market.resources.backup_import_failed
import com.app.market.resources.backup_not_found
import com.app.market.resources.backup_part_imported
import com.app.market.resources.backup_part_settings
import com.app.market.resources.backup_part_skipped
import com.app.market.resources.backup_part_token
import com.app.market.resources.backup_part_tracked
import com.app.market.resources.backup_read_failed

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.market.domain.repository.ConfigBackupRepository
import com.app.market.platform.UiPlatform
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

data class ConfigBackupUiState(
    val busy: Boolean = false,
    val message: String? = null,
    val supported: Boolean = true,
)

/** 配置导入导出：导出写到「下载/AppMarket」，导入读回最近一份。 */
@OptIn(ExperimentalTime::class)
class ConfigBackupViewModel(
    private val repo: ConfigBackupRepository,
    private val platform: UiPlatform,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ConfigBackupUiState(supported = platform.backupFileSupported))
    val uiState: StateFlow<ConfigBackupUiState> = _uiState.asStateFlow()

    fun export(includeToken: Boolean) {
        if (_uiState.value.busy) return
        viewModelScope.launch {
            _uiState.value = ConfigBackupUiState(busy = true, supported = platform.backupFileSupported)
            val text = runCatchingCancellable { repo.export(includeToken) }.getOrElse {
                _uiState.value = ConfigBackupUiState(message = getString(Res.string.backup_export_failed, it.message.orEmpty()))
                return@launch
            }
            val fileName = "appmarket-backup-${stamp()}.json"
            val location = platform.exportBackupFile(fileName, text)
            _uiState.value = if (location == null) {
                ConfigBackupUiState(message = getString(Res.string.backup_export_no_write))
            } else {
                ConfigBackupUiState(message = getString(Res.string.backup_exported_to, location.orEmpty()))
            }
        }
    }

    fun importLatest() {
        if (_uiState.value.busy) return
        viewModelScope.launch {
            _uiState.value = ConfigBackupUiState(busy = true, supported = platform.backupFileSupported)
            val file = platform.readLatestBackupFile()
            if (file == null) {
                _uiState.value = ConfigBackupUiState(message = getString(Res.string.backup_not_found))
                return@launch
            }
            val (name, text) = file
            val result = runCatchingCancellable { repo.import(text) }.getOrElse {
                _uiState.value = ConfigBackupUiState(message = getString(Res.string.backup_import_failed, it.message.orEmpty()))
                return@launch
            }
            val parts = buildList {
                add(getString(Res.string.backup_part_imported, name))
                add(getString(Res.string.backup_part_tracked, result.tracked))
                if (result.skipped > 0) add(getString(Res.string.backup_part_skipped, result.skipped))
                if (result.settings > 0) add(getString(Res.string.backup_part_settings, result.settings))
                if (result.token) add(getString(Res.string.backup_part_token))
            }
            _uiState.value = ConfigBackupUiState(message = parts.joinToString(" · "))
        }
    }

    /** 用户在系统文件选择器里挑了一份文件。 */
    fun importText(name: String, text: String?) {
        // 与 export / importLatest 同一把互斥闸：导入期间再选一份文件会和上一轮交错写偏好
        // （tracked 整批替换、settings 逐项写），仓库层导入没有锁，两轮并发结果会混合。
        if (_uiState.value.busy) return
        if (text == null) {
            viewModelScope.launch {
                _uiState.value = ConfigBackupUiState(message = getString(Res.string.backup_read_failed))
            }
            return
        }
        viewModelScope.launch {
            _uiState.value = ConfigBackupUiState(busy = true, supported = platform.backupFileSupported)
            val result = runCatchingCancellable { repo.import(text) }.getOrElse {
                _uiState.value = ConfigBackupUiState(message = getString(Res.string.backup_import_failed, it.message.orEmpty()))
                return@launch
            }
            val parts = buildList {
                add(getString(Res.string.backup_part_imported, name))
                add(getString(Res.string.backup_part_tracked, result.tracked))
                if (result.skipped > 0) add(getString(Res.string.backup_part_skipped, result.skipped))
                if (result.settings > 0) add(getString(Res.string.backup_part_settings, result.settings))
                if (result.token) add(getString(Res.string.backup_part_token))
            }
            _uiState.value = ConfigBackupUiState(message = parts.joinToString(" · "))
        }
    }

    fun clearMessage() {
        _uiState.value = _uiState.value.copy(message = null)
    }

    private fun stamp(): String = Clock.System.now().toString()
        .substringBefore('.').replace("-", "").replace(":", "").replace("T", "-")
}
