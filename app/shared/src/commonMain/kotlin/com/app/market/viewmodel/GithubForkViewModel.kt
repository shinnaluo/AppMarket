package com.app.market.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.market.domain.model.github.GithubFork
import com.app.market.domain.repository.GithubForkRepository
import com.app.market.platform.UiPlatform
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class GithubForkUiState(
    val loading: Boolean = false,
    val forks: List<GithubFork> = emptyList(),
    val checked: Boolean = false,
    val error: String? = null,
)

/** GitHub 页的「Fork 项目跟进」子页：列自家 fork 与上游的提交差。 */
class GithubForkViewModel(
    private val repo: GithubForkRepository,
    private val uiPlatform: UiPlatform,
) : ViewModel() {

    val token: StateFlow<String> = repo.token

    private val _uiState = MutableStateFlow(GithubForkUiState())
    val uiState: StateFlow<GithubForkUiState> = _uiState.asStateFlow()

    private var job: kotlinx.coroutines.Job? = null

    fun saveToken(value: String) {
        viewModelScope.launch {
            repo.setToken(value)
            refresh()
        }
    }

    fun refresh() {
        if (_uiState.value.loading) return
        job?.cancel()
        job = viewModelScope.launch {
            _uiState.update { it.copy(loading = true, error = null) }
            repo.forks()
                .onSuccess { forks ->
                    _uiState.value = GithubForkUiState(loading = false, forks = forks, checked = true)
                }
                .onFailure { error ->
                    _uiState.value = GithubForkUiState(
                        loading = false,
                        forks = _uiState.value.forks,
                        checked = true,
                        error = error.message ?: "检查失败",
                    )
                }
        }
    }

    fun openUrl(url: String) {
        uiPlatform.openUrl(url)
    }
}
