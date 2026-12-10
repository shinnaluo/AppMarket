package com.app.market.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.market.domain.model.github.GithubTrackedApp
import com.app.market.domain.model.github.GithubUpdate
import com.app.market.domain.repository.GithubUpdateRepository
import com.app.market.platform.UiPlatform
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
    private val uiPlatform: UiPlatform,
) : ViewModel() {

    val tracked: StateFlow<List<GithubTrackedApp>> = repo.tracked

    private val _uiState = MutableStateFlow(GithubUiState())
    val uiState: StateFlow<GithubUiState> = _uiState.asStateFlow()

    private var checkJob: kotlinx.coroutines.Job? = null

    init {
        check()
    }

    fun check() {
        if (_uiState.value.loading) return
        checkJob?.cancel()
        checkJob = viewModelScope.launch {
            _uiState.update { it.copy(loading = true, message = null) }
            val items = runCatching { repo.checkAll() }.getOrElse { emptyList() }
            _uiState.value = GithubUiState(loading = false, items = items, checked = true)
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

    fun openUrl(url: String) {
        uiPlatform.openUrl(url)
    }

    fun clearMessage() = _uiState.update { it.copy(message = null) }
}
