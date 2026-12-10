package com.app.market.viewmodel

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
            val text = runCatching { repo.export(includeToken) }.getOrElse {
                _uiState.value = ConfigBackupUiState(message = "导出失败：${it.message}")
                return@launch
            }
            val fileName = "appmarket-backup-${stamp()}.json"
            val location = platform.exportBackupFile(fileName, text)
            _uiState.value = if (location == null) {
                ConfigBackupUiState(message = "导出失败：无法写入文件")
            } else {
                ConfigBackupUiState(message = "已导出到 $location")
            }
        }
    }

    fun importLatest() {
        if (_uiState.value.busy) return
        viewModelScope.launch {
            _uiState.value = ConfigBackupUiState(busy = true, supported = platform.backupFileSupported)
            val file = platform.readLatestBackupFile()
            if (file == null) {
                _uiState.value = ConfigBackupUiState(message = "没找到备份文件（下载/AppMarket 下应有一个 appmarket-backup-*.json）")
                return@launch
            }
            val (name, text) = file
            val result = runCatching { repo.import(text) }.getOrElse {
                _uiState.value = ConfigBackupUiState(message = "导入失败：${it.message}")
                return@launch
            }
            val parts = buildList {
                add("导入 $name")
                add("跟踪 ${result.tracked} 条")
                if (result.skipped > 0) add("跳过 ${result.skipped} 条")
                if (result.settings > 0) add("设置 ${result.settings} 项")
                if (result.token) add("含令牌")
            }
            _uiState.value = ConfigBackupUiState(message = parts.joinToString(" · "))
        }
    }

    /** 用户在系统文件选择器里挑了一份文件。 */
    fun importText(name: String, text: String?) {
        if (text == null) {
            _uiState.value = ConfigBackupUiState(message = "读取文件失败或已取消")
            return
        }
        viewModelScope.launch {
            _uiState.value = ConfigBackupUiState(busy = true, supported = platform.backupFileSupported)
            val result = runCatching { repo.import(text) }.getOrElse {
                _uiState.value = ConfigBackupUiState(message = "导入失败：${it.message}")
                return@launch
            }
            val parts = buildList {
                add("导入 $name")
                add("跟踪 ${result.tracked} 条")
                if (result.skipped > 0) add("跳过 ${result.skipped} 条")
                if (result.settings > 0) add("设置 ${result.settings} 项")
                if (result.token) add("含令牌")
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
