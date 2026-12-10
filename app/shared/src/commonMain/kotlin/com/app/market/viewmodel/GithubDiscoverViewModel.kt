package com.app.market.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.market.domain.model.github.GithubRepoSummary
import com.app.market.domain.repository.GithubUpdateRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class GithubDiscoverUiState(
    val loading: Boolean = false,
    val mode: Int = 0, // 0 = 我的星标，1 = 搜索
    val query: String = "",
    val items: List<GithubRepoSummary> = emptyList(),
    val message: String? = null,
    val tracked: Set<String> = emptySet(),
)

/** 搜索页的「GitHub」子页：星标仓库 + 仓库搜索，可直接加入更新跟踪。 */
class GithubDiscoverViewModel(
    private val repo: GithubUpdateRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(GithubDiscoverUiState())
    val uiState: StateFlow<GithubDiscoverUiState> = _uiState.asStateFlow()

    init {
        loadStarred()
    }

    fun setMode(mode: Int) {
        _uiState.update { it.copy(mode = mode) }
        if (mode == 0 && _uiState.value.items.isEmpty()) loadStarred()
    }

    fun setQuery(value: String) {
        _uiState.update { it.copy(query = value) }
    }

    fun loadStarred() {
        if (_uiState.value.loading) return
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, message = null, mode = 0) }
            val result = repo.starredRepos()
            _uiState.update {
                it.copy(
                    loading = false,
                    items = result.getOrDefault(emptyList()),
                    message = result.exceptionOrNull()?.message,
                )
            }
        }
    }

    fun search() {
        val q = _uiState.value.query.trim()
        if (q.isBlank()) {
            _uiState.update { it.copy(mode = 1, message = "先输入仓库名或关键词") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, message = null, mode = 1) }
            val result = repo.searchRepos(q)
            _uiState.update {
                it.copy(
                    loading = false,
                    items = result.getOrDefault(emptyList()),
                    message = result.exceptionOrNull()?.message
                        ?: if (result.getOrDefault(emptyList()).isEmpty()) "没有搜到仓库" else null,
                )
            }
        }
    }

    /** 加入 GitHub 软件更新跟踪；包名留空，之后在软件页补。 */
    fun track(item: GithubRepoSummary) {
        viewModelScope.launch {
            val ok = repo.add(item.owner, item.name, "", item.name)
            _uiState.update {
                it.copy(
                    tracked = if (ok) it.tracked + item.fullName else it.tracked,
                    message = if (ok) "已加入更新跟踪：${item.fullName}" else "加入跟踪失败",
                )
            }
        }
    }
}
