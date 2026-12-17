package com.app.market.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.market.domain.model.github.GithubRepoSummary
import com.app.market.domain.model.github.RepoLink
import com.app.market.domain.model.github.RepoLinkKind
import com.app.market.domain.model.github.StarClassifier
import com.app.market.domain.repository.GithubUpdateRepository
import com.app.market.platform.GithubPackageProbe
import com.app.market.resources.Res
import com.app.market.resources.github_need_keyword
import com.app.market.resources.github_need_username
import com.app.market.resources.import_done
import com.app.market.resources.import_done_skipped
import com.app.market.resources.import_empty
import com.app.market.resources.import_probe_failed
import com.app.market.resources.load_failed
import com.app.market.resources.import_ignored_toast
import com.app.market.resources.import_is_repo
import com.app.market.resources.import_need_input
import com.app.market.resources.import_restored_toast
import com.app.market.resources.import_selected_none
import com.app.market.resources.import_switched_list
import com.app.market.resources.import_switched_user
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.getString
import com.app.market.resources.import_verify_none
import com.app.market.resources.import_done_add_failed
import com.app.market.resources.import_done_skipped_both

/** 导入页的四种来源，和 G-Update 的 StarListActivity 对齐。 */
enum class ImportSource { MINE, USER, LIST, SEARCH }

enum class ImportFilter { ALL, APP, SELECTED }

/** 一行候选仓库：分类结论 + 是否已跟踪 / 已忽略 + 选择与包名验证状态。 */
@Immutable
data class ImportCandidate(
    val owner: String,
    val name: String,
    val description: String = "",
    val stars: Int = 0,
    val quality: StarClassifier.StarQuality,
    val reasonCode: StarClassifier.StarReasonCode,
    val reasonArg: String = "",
    val tracked: Boolean = false,
    val ignored: Boolean = false,
    val selected: Boolean = false,
    val pkg: String = "",
    val verifying: Boolean = false,
    val error: String = "",
) {
    val fullName: String get() = "$owner/$name"
    val id: String get() = fullName.lowercase()
    val selectable: Boolean get() = !tracked && !ignored
}

@Immutable
data class GithubImportUiState(
    val source: ImportSource = ImportSource.MINE,
    val input: String = "",
    val loading: Boolean = false,
    val message: String? = null,
    val items: List<ImportCandidate> = emptyList(),
    val filter: ImportFilter = ImportFilter.ALL,
    val verifyDone: Int = 0,
    val verifyTotal: Int = 0,
) {
    val suggestedCount: Int
        get() = items.count { it.quality == StarClassifier.StarQuality.APP && it.selectable }

    val selectedCount: Int get() = items.count { it.selected }

    val visible: List<ImportCandidate>
        get() = when (filter) {
            ImportFilter.ALL -> items
            ImportFilter.APP -> items.filter {
                it.quality == StarClassifier.StarQuality.APP ||
                    it.quality == StarClassifier.StarQuality.MAYBE
            }
            ImportFilter.SELECTED -> items.filter { it.selected }
        }
}

/**
 * 从星标 / 他人星标 / 星标列表 / 搜索里挑仓库加入更新跟踪。
 *
 * 判断逻辑照 G-Update：先证明「这是个能装的 App」，Home Assistant 集成、面具模块、内核、
 * 文档站一律归到「非 App」；拿不准的进「待确认」，可以点「验证 APK」读真实包名再决定。
 * 已跟踪、已忽略的条目直接不出现（忽略的可用「恢复忽略」找回）。
 */
class GithubImportViewModel(
    private val repo: GithubUpdateRepository,
    private val probe: GithubPackageProbe,
) : ViewModel() {

    private val _uiState = MutableStateFlow(GithubImportUiState())
    val uiState: StateFlow<GithubImportUiState> = _uiState.asStateFlow()

    private val probeSemaphore = Semaphore(3)

    /** 单个仓库的包名探测上限：一次要拉 Release 里的 APK（Range 优先，失败整包），
     *  国内网络下偶尔会挂死；没有上限时导入会永远停在「验证」那一步。 */
    private val probeTimeoutMs = 90_000L

    private data class ImportOutcome(val ok: Boolean, val hasPkg: Boolean)

    init {
        viewModelScope.launch {
            repo.tracked.collect { list ->
                val keys = list.map { "${it.owner}/${it.repo}".lowercase() }.toSet()
                _uiState.update { state ->
                    state.copy(
                        items = state.items.map { item ->
                            item.copy(tracked = item.id in keys, selected = item.selected && item.id !in keys)
                        },
                    )
                }
            }
        }
        viewModelScope.launch {
            repo.starIgnored.collect { ignored ->
                val keys = ignored.map { it.lowercase() }.toSet()
                _uiState.update { state ->
                    state.copy(
                        items = state.items.map { item ->
                            item.copy(ignored = item.id in keys, selected = item.selected && item.id !in keys)
                        },
                    )
                }
            }
        }
        load()
    }

    fun setSource(source: ImportSource) {
        val current = _uiState.value.source
        if (current == source) return
        val leavingMine = current == ImportSource.MINE
        _uiState.update {
            it.copy(
                source = source,
                message = null,
                filter = ImportFilter.ALL,
                // 换来源就清空上一批结果，避免把两种来源混在一张表里
                items = emptyList(),
                input = if (source == ImportSource.MINE) "" else it.input,
            )
        }
        if (source == ImportSource.MINE || leavingMine) load()
    }

    fun setInput(value: String) {
        _uiState.update { it.copy(input = value) }
    }

    fun setFilter(filter: ImportFilter) {
        _uiState.update { it.copy(filter = filter) }
    }

    /** 载入当前来源；粘贴的链接和所选来源不符时自动修正来源。 */
    fun load(notice: org.jetbrains.compose.resources.StringResource? = null) {
        val state = _uiState.value
        if (state.loading) return
        when (state.source) {
            ImportSource.MINE -> fetch(notice = notice) { repo.starredRepos() }
            ImportSource.SEARCH -> loadByText(state.input, allowSearch = true, notice = notice)
            else -> loadByText(state.input, allowSearch = false, notice = notice)
        }
    }

    private fun loadByText(
        rawInput: String,
        allowSearch: Boolean,
        notice: org.jetbrains.compose.resources.StringResource? = null,
    ) {
        val raw = rawInput.trim()
        if (raw.isBlank()) {
            viewModelScope.launch {
                val msg = getString(
                    if (allowSearch) Res.string.github_need_keyword else Res.string.import_need_input,
                )
                _uiState.update { it.copy(message = msg) }
            }
            return
        }
        val link = RepoLink.parse(raw)
        val current = _uiState.value.source
        when (link.kind) {
            RepoLinkKind.USER -> fetch(
                switchTo = ImportSource.USER.takeIf { current != ImportSource.USER },
                notice = notice ?: ImportSource.USER.takeIf { current != ImportSource.USER }
                    ?.let { Res.string.import_switched_user },
            ) { repo.userStars(link.owner) }
            RepoLinkKind.LIST -> fetch(
                switchTo = ImportSource.LIST.takeIf { current != ImportSource.LIST },
                notice = notice ?: ImportSource.LIST.takeIf { current != ImportSource.LIST }
                    ?.let { Res.string.import_switched_list },
            ) { repo.starListRepos(link.owner, link.listId) }
            RepoLinkKind.REPO -> {
                viewModelScope.launch {
                    _uiState.update { it.copy(items = emptyList(), message = getString(Res.string.import_is_repo)) }
                }
            }
            RepoLinkKind.NONE -> {
                if (allowSearch) {
                    fetch(notice = notice) { repo.searchRepos(raw) }
                } else {
                    viewModelScope.launch {
                        val msg = getString(
                            if (_uiState.value.source == ImportSource.USER) {
                                Res.string.github_need_username
                            } else {
                                Res.string.import_need_input
                            },
                        )
                        _uiState.update { it.copy(message = msg) }
                    }
                }
            }
        }
    }

    /**
     * [switchTo] 非空表示「粘贴的内容和所选来源不符」，顺手把页面切过去；
     * [notice] 是一句解释，会跟在结果里一起显示，不会被随后的 message 清空。
     */
    private fun fetch(
        switchTo: ImportSource? = null,
        notice: org.jetbrains.compose.resources.StringResource? = null,
        block: suspend () -> Result<List<GithubRepoSummary>>,
    ) {
        viewModelScope.launch {
            val noticeText = notice?.let { getString(it) }
            _uiState.update {
                it.copy(
                    loading = true,
                    message = null,
                    source = switchTo ?: it.source,
                    filter = if (switchTo != null) ImportFilter.ALL else it.filter,
                    items = if (switchTo != null) emptyList() else it.items,
                )
            }
            val result = block()
            val summaries = result.getOrNull()
            if (summaries == null) {
                _uiState.update {
                    it.copy(
                        loading = false,
                        items = emptyList(),
                        message = result.exceptionOrNull()
                            ?.friendlyErrorMessage(getString(Res.string.load_failed)),
                    )
                }
                return@launch
            }
            val items = buildItems(summaries)
            val emptyHint = if (summaries.isEmpty()) getString(Res.string.import_empty) else null
            _uiState.update {
                it.copy(
                    loading = false,
                    items = items,
                    message = noticeText ?: emptyHint,
                )
            }
        }
    }

    private suspend fun buildItems(summaries: List<GithubRepoSummary>): List<ImportCandidate> {
        val tracked = repo.tracked.value.map { "${it.owner}/${it.repo}".lowercase() }.toSet()
        val ignored = repo.starIgnored.value.map { it.lowercase() }.toSet()
        val seen = HashSet<String>()
        val built = summaries.mapIndexedNotNull { index, summary ->
            val id = summary.fullName.lowercase()
            if (!seen.add(id)) return@mapIndexedNotNull null
            // 已经跟过的不再列出来，省得用户在几百行里挑
            if (id in tracked || id in ignored) return@mapIndexedNotNull null
            val fromList = summary.description.isBlank() && summary.topics.isEmpty()
            val verdict = StarClassifier.classify(
                name = summary.name,
                description = summary.description,
                language = summary.language,
                topics = summary.topics,
                archived = summary.archived,
                fork = summary.fork,
                fromList = fromList,
            )
            index to ImportCandidate(
                owner = summary.owner,
                name = summary.name,
                description = summary.description,
                stars = summary.stars,
                quality = verdict.quality,
                reasonCode = verdict.reasonCode,
                reasonArg = verdict.reasonArg,
            )
        }
        // 底层排序：apk > 待确认 > 归档/fork > 非 app；同档内保持接口返回的原顺序（星标时间倒序）
        return built
            .sortedBy { (_, item) -> tierOf(item.quality) }
            .map { (_, item) -> item }
    }

    private fun tierOf(quality: StarClassifier.StarQuality): Int = when (quality) {
        StarClassifier.StarQuality.APP -> 0
        StarClassifier.StarQuality.MAYBE -> 1
        StarClassifier.StarQuality.ARCHIVED -> 2
        StarClassifier.StarQuality.OTHER -> 3
    }

    fun toggle(id: String) {
        _uiState.update { state ->
            state.copy(
                items = state.items.map { item ->
                    if (item.id == id && item.selectable) item.copy(selected = !item.selected) else item
                },
            )
        }
    }

    /** 选推荐：只挑判定为 App 且没跟踪过的。 */
    fun selectRecommended() {
        _uiState.update { state ->
            state.copy(
                items = state.items.map { item ->
                    if (item.selectable && item.quality == StarClassifier.StarQuality.APP) {
                        item.copy(selected = true)
                    } else {
                        item
                    }
                },
            )
        }
    }

    fun clearSelection() {
        _uiState.update { state ->
            state.copy(items = state.items.map { item -> item.copy(selected = false) })
        }
    }

    /**
     * 验证 APK：把选中项的包名读出来，读不出的留在原地下次再试。
     *
     * [GithubImportUiState.verifyTotal] 大于 0 表示正有一批在跑（验证或导入时共用这组计数），
     * 这时再点一次会另起一批并重置计数，进度条直接乱跳，所以直接挡掉。
     */
    fun verifySelected() {
        val current = _uiState.value
        if (current.verifyTotal > 0) return
        val targets = current.items.filter { it.selected && it.pkg.isBlank() }
        if (targets.isEmpty()) {
            // 选中的都验证过了：以前这里直接 return，按钮一点反应都没有
            viewModelScope.launch {
                _uiState.update { it.copy(message = getString(Res.string.import_verify_none)) }
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(verifyDone = 0, verifyTotal = targets.size) }
            // 几个协程并行写同一个计数会丢数（进度条卡住不动），用锁护住
            val counter = Mutex()
            var done = 0
            coroutineScope {
                targets.map { target ->
                    async(Dispatchers.Default) {
                        _uiState.update { state ->
                            state.copy(items = state.items.map { if (it.id == target.id) it.copy(verifying = true) else it })
                        }
                        val result = withTimeoutOrNull(probeTimeoutMs) {
                            probeSemaphore.withPermit { probe.probe(target.owner, target.name) }
                        } ?: Result.failure(IllegalStateException("probe timeout"))
                        val progress = counter.withLock { ++done }
                        _uiState.update { state ->
                            state.copy(
                                verifyDone = progress,
                                items = state.items.map { item ->
                                    if (item.id != target.id) {
                                        item
                                    } else {
                                        item.copy(
                                            verifying = false,
                                            pkg = result.getOrDefault(item.pkg),
                                            error = result.exceptionOrNull()
                                                ?.friendlyErrorMessage(getString(Res.string.import_probe_failed))
                                                .orEmpty(),
                                        )
                                    }
                                },
                            )
                        }
                    }
                }.awaitAll()
            }
            _uiState.update { it.copy(verifyTotal = 0, verifyDone = 0) }
        }
    }

    fun ignore(id: String) {
        val target = _uiState.value.items.firstOrNull { it.id == id } ?: return
        viewModelScope.launch {
            repo.ignoreStar(target.fullName)
            val msg = getString(Res.string.import_ignored_toast, target.fullName)
            _uiState.update { state ->
                state.copy(
                    items = state.items.filterNot { it.id == id },
                    message = msg,
                )
            }
        }
    }

    fun restoreIgnored() {
        viewModelScope.launch {
            repo.restoreStarIgnores()
            _uiState.update { it.copy(message = getString(Res.string.import_restored_toast)) }
            // 忽略清单清空后重新载入一次，被找回的仓库才会回到候选里；
            // notice 会替代「没有可导入的仓库」这类结果提示，不会被清掉
            load(notice = Res.string.import_restored_toast)
        }
    }

    /**
     * 导入选中项。包名为空先就地验证一次；验证也失败就跳过，并把这批的数量报给用户，
     * 免得加入一条永远判不出更新的死条目。
     */
    fun importSelected() {
        // 已经有一批在跑就别再起一批（按钮也会灰掉，这里兜底）
        if (_uiState.value.verifyTotal > 0) return
        val selected = _uiState.value.items.filter { it.selected }
        if (selected.isEmpty()) {
            viewModelScope.launch {
                _uiState.update { it.copy(message = getString(Res.string.import_selected_none)) }
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, verifyDone = 0, verifyTotal = selected.size) }
            // 以前是一项一项串行探测：每个仓库都要拉一遍 Release 里的 APK 才能读包名，
            // 选 10 个就是 10 次下载排队，页面看起来像卡死在「验证」上。
            // 现在 3 路并发（probeSemaphore 兜住），本地写入用锁串起来。
            val counter = Mutex()
            val writeLock = Mutex()
            var done = 0
            val outcomes = coroutineScope {
                selected.map { item ->
                    async(Dispatchers.Default) {
                        val pkg = item.pkg.ifBlank {
                            withTimeoutOrNull(probeTimeoutMs) {
                                probeSemaphore.withPermit { probe.probe(item.owner, item.name) }
                            }?.getOrDefault("").orEmpty()
                        }
                        val ok = pkg.isNotBlank() && writeLock.withLock {
                            repo.add(item.owner, item.name, pkg, item.name)
                        }
                        val progress = counter.withLock { ++done }
                        _uiState.update { state ->
                            state.copy(
                                verifyDone = progress,
                                items = state.items.map { candidate ->
                                    if (candidate.id == item.id) {
                                        candidate.copy(
                                            selected = !ok,
                                            tracked = ok,
                                            pkg = pkg.ifBlank { candidate.pkg },
                                        )
                                    } else {
                                        candidate
                                    }
                                },
                            )
                        }
                        ImportOutcome(ok = ok, hasPkg = pkg.isNotBlank())
                    }
                }.awaitAll()
            }
            val imported = outcomes.count { it.ok }
            // 跳过要分两种原因：读不出包名（网络/仓库里没 APK）和写入失败。
            // 以前两种都算「读不出包名」，明明是本地写入失败也会被这么告知。
            val noPkg = outcomes.count { !it.ok && !it.hasPkg }
            val addFailed = outcomes.count { !it.ok && it.hasPkg }
            val msg = when {
                noPkg == 0 && addFailed == 0 -> getString(Res.string.import_done, imported.toString())
                addFailed == 0 ->
                    getString(Res.string.import_done_skipped, imported.toString(), noPkg.toString())
                noPkg == 0 ->
                    getString(Res.string.import_done_add_failed, imported.toString(), addFailed.toString())
                else -> getString(
                    Res.string.import_done_skipped_both,
                    imported.toString(),
                    (noPkg + addFailed).toString(),
                    noPkg.toString(),
                    addFailed.toString(),
                )
            }
            _uiState.update { it.copy(loading = false, verifyTotal = 0, verifyDone = 0, message = msg) }
        }
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null) }
    }
}