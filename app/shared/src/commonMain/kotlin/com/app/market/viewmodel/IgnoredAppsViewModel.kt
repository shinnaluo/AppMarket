package com.app.market.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.market.domain.model.update.IgnoredUpdate
import com.app.market.domain.repository.UpdatePreferencesRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class IgnoredAppsUiState(
    val permanent: List<IgnoredUpdate> = emptyList(),
    val once: List<IgnoredUpdate> = emptyList(),
)

class IgnoredAppsViewModel(
    private val prefs: UpdatePreferencesRepository,
) : ViewModel() {

    val uiState: StateFlow<IgnoredAppsUiState> =
        combine(prefs.permanentIgnores, prefs.onceIgnores) { permanent, once ->
            IgnoredAppsUiState(permanent = permanent, once = once)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), IgnoredAppsUiState())

    /** 忽略清单的搜索词；清单长了以后按名称/包名过滤。 */
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    fun setQuery(value: String) {
        _query.value = value
    }

    /** 一次性忽略都是一次性的，允许一键清空；永久忽略保留逐条恢复。 */
    fun clearOnce() {
        viewModelScope.launch {
            uiState.value.once.forEach { prefs.removeOnce(it.packageName) }
        }
    }

    fun removePermanent(packageName: String) {
        viewModelScope.launch { prefs.removePermanent(packageName) }
    }

    fun removeOnce(packageName: String) {
        viewModelScope.launch { prefs.removeOnce(packageName) }
    }
}
