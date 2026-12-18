package com.app.market.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.market.domain.model.github.GithubGroup
import com.app.market.domain.model.github.GithubRepoSummary
import com.app.market.domain.model.github.GithubTrackedApp
import com.app.market.domain.model.github.RepoLink
import com.app.market.domain.model.github.RepoLinkKind
import com.app.market.domain.model.github.RepoKind
import com.app.market.domain.model.github.StarClassifier
import com.app.market.domain.repository.GithubUpdateRepository
import com.app.market.platform.GithubPackageProbe
import com.app.market.resources.Res
import com.app.market.resources.github_need_keyword
import com.app.market.resources.github_need_username
import com.app.market.resources.import_done
import com.app.market.resources.import_done_skipped
import com.app.market.resources.import_empty
import com.app.market.resources.import_group_duplicate
import com.app.market.resources.import_group_prune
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
enum class ImportSource { MINE, FORK, USER, LIST, SEARCH }

/** 列表筛选。类型不再靠「推荐」这一档表达，改由分组标题 + 行标签展示。 */
enum class ImportFilter { ALL, SELECTED, IGNORED }

/** 一行候选仓库：分类结论 + 是否已跟踪 / 已忽略 + 选择与包名验证状态。 */
@Immutable
data class ImportCandidate(
    val owner: String,
    val name: String,
    val description: String = "",
    val stars: Int = 0,
    val quality: StarClassifier.StarQuality,
    /** 项目类型：安卓应用 / 面具模块 / HA 集成 / 其他，列表右侧标签与排序都用它。 */
    val kind: String = RepoKind.OTHER,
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
    /** 被忽略的仓库：候选里不出现，但「已忽略」页要能看见、能单条恢复。 */
    val ignoredItems: List<ImportCandidate> = emptyList(),
    val filter: ImportFilter = ImportFilter.ALL,
    val verifyDone: Int = 0,
    val verifyTotal: Int = 0,
    /** 用户自建分组（跨来源，手工维护）。 */
    val groups: List<GithubGroup> = emptyList(),
    /** 正在看的分组；null 表示按类型自动分组。 */
    val activeGroupId: String? = null,
    /** 已跟踪的仓库：分组「添加项目」时也要能选它们，不能只限当前来源的候选。 */
    val trackedRepos: List<GithubTrackedApp> = emptyList(),
) {
    /** 当前查看的自定义分组；没选中就是 null。 */
    val activeGroup: GithubGroup? get() = groups.firstOrNull { it.id == activeGroupId }

    /** 组内成员（`owner/repo` 小写全名）。 */
    val groupKeys: List<String> get() = activeGroup?.keys.orEmpty()

    val selectedCount: Int get() = items.count { it.selected }

    val visible: List<ImportCandidate>
        get() = when (filter) {
            ImportFilter.ALL -> items
            ImportFilter.SELECTED -> items.filter { it.selected }
            ImportFilter.IGNORED -> ignoredItems
        }

    /** 按项目形态分组的候选：安卓应用 → 面具模块 → HA 集成 → 其他。 */
    val grouped: List<Pair<String, List<ImportCandidate>>>
        get() {
            val order = listOf(RepoKind.APP, RepoKind.LSP, RepoKind.MODULE, RepoKind.HOME, RepoKind.OTHER)
            return order.mapNotNull { kind ->
                val rows = visible.filter { it.kind == kind }
                if (rows.isEmpty()) null else kind to rows
            }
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
                    // 已经导入跟踪的直接从候选里拿掉：原来是打上「已跟踪」灰着留在原地，
                    // 导入完回到列表还能看见自己刚导过的项目，等于没过滤
                    state.copy(
                        trackedRepos = list,
                        items = state.items
                            .filterNot { it.id in keys }
                            .map { item ->
                                item.copy(
                                    tracked = false,
                                    selected = item.selected && item.id !in keys,
                                )
                            },
                        ignoredItems = state.ignoredItems.filterNot { it.id in keys },
                    )
                }
            }
        }
        viewModelScope.launch {
            repo.groups.collect { list ->
                _uiState.update { state ->
                    // 分组被删掉时要把选中态一起清掉，否则停在「不存在的分组」上是一片空白
                    val active = state.activeGroupId?.takeIf { id -> list.any { it.id == id } }
                    state.copy(groups = list, activeGroupId = active)
                }
            }
        }
        viewModelScope.launch {
            repo.starIgnored.collect { ignored ->
                val keys = ignored.map { it.lowercase() }.toSet()
                _uiState.update { state ->
                    val moved = state.items.filter { it.id in keys }
                        .map { it.copy(ignored = true, selected = false) }
                    state.copy(
                        items = state.items
                            .filterNot { it.id in keys }
                            .map { it.copy(ignored = false) },
                        // 恢复的那条从「已忽略」搬回候选（位置在末尾，不打断当前浏览）
                        ignoredItems = state.ignoredItems.filterNot { it.id !in keys } + moved,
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
        if (source == ImportSource.FORK) load()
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
            ImportSource.FORK -> fetch(notice = notice) { repo.forkedRepos() }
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
            val ignoredRows = mutableListOf<ImportCandidate>()
            val items = buildItems(
                summaries = summaries,
                ignoredOut = ignoredRows,
                forkOnly = _uiState.value.source == ImportSource.FORK,
            )
            val emptyHint = if (summaries.isEmpty()) getString(Res.string.import_empty) else null
            _uiState.update {
                it.copy(
                    loading = false,
                    items = items,
                    ignoredItems = ignoredRows,
                    message = noticeText ?: emptyHint,
                )
            }
        }
    }

    private suspend fun buildItems(
        summaries: List<GithubRepoSummary>,
        ignoredOut: MutableList<ImportCandidate>? = null,
        forkOnly: Boolean = false,
    ): List<ImportCandidate> {
        val tracked = repo.tracked.value.map { "${it.owner}/${it.repo}".lowercase() }.toSet()
        val ignored = repo.starIgnored.value.map { it.lowercase() }.toSet()
        val seen = HashSet<String>()
        val built = summaries.mapIndexedNotNull { index, summary ->
            val id = summary.fullName.lowercase()
            if (!seen.add(id)) return@mapIndexedNotNull null
            // 已经跟过的不再列出来，省得用户在几百行里挑
            if (id in tracked) return@mapIndexedNotNull null
            // fork 有自己的来源：「我的 Fork」只留 fork，其余来源一律剔除，
            // 否则同一个应用会以「上游 + 自己的 fork」两条并排出现，分不清该点哪个
            if (summary.fork != forkOnly) return@mapIndexedNotNull null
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
            // 类型判定和「像不像 App」是两件事：前者看 topics/描述定项目形态，
            // 后者只管能不能直接装。列表要按形态分组，所以两边都得算
            val kind = StarClassifier.repoKind(
                name = summary.name,
                description = summary.description,
                language = summary.language,
                topics = summary.topics,
            )
            index to ImportCandidate(
                owner = summary.owner,
                name = summary.name,
                description = summary.description,
                stars = summary.stars,
                quality = verdict.quality,
                kind = kind,
                reasonCode = verdict.reasonCode,
                reasonArg = verdict.reasonArg,
                ignored = id in ignored,
            )
        }
        // 已忽略的单独收着，供「已忽略」页查看和单条恢复；候选列表里不出现
        val (ignoredRows, activeRows) = built.partition { (_, item) -> item.ignored }
        ignoredOut?.apply {
            clear()
            addAll(
                ignoredRows
                    .sortedBy { (_, item) -> kindTier(item.kind) }
                    .map { (_, item) -> item },
            )
        }
        // 排序：安卓应用 > 面具模块 > HA 集成 > 其他；同类型内保持接口原顺序（星标时间倒序）
        return activeRows
            .sortedBy { (_, item) -> kindTier(item.kind) }
            .map { (_, item) -> item }
    }

    /** 类型排序权重，和用户要的「APP、LSP 模块、面具模块、HA、其他」顺序一致。 */
    private fun kindTier(kind: String): Int = when (kind) {
        RepoKind.APP -> 0
        RepoKind.LSP -> 1
        RepoKind.MODULE -> 2
        RepoKind.HOME -> 3
        else -> 4
    }

    private fun tierOf(quality: StarClassifier.StarQuality): Int = when (quality) {
        StarClassifier.StarQuality.APP -> 0
        StarClassifier.StarQuality.MAYBE -> 1
        StarClassifier.StarQuality.ARCHIVED -> 2
        StarClassifier.StarQuality.OTHER -> 3
    }

    /** 切到某个自定义分组；传 null 回到按类型自动分组。 */
    fun setActiveGroup(id: String?) {
        _uiState.update { it.copy(activeGroupId = id, filter = ImportFilter.ALL) }
    }

    fun createGroup(name: String) {
        val clean = name.trim()
        if (clean.isBlank()) return
        // 重名分组在芯片行上是完全分不清的两块，直接挡住
        if (_uiState.value.groups.any { it.name.equals(clean, true) }) {
            viewModelScope.launch {
                _uiState.update { it.copy(message = getString(Res.string.import_group_duplicate, clean)) }
            }
            return
        }
        viewModelScope.launch {
            val id = repo.createGroup(clean)
            _uiState.update { it.copy(activeGroupId = id) }
        }
    }

    fun renameGroup(id: String, name: String) {
        val clean = name.trim()
        if (clean.isBlank()) return
        if (_uiState.value.groups.any { it.id != id && it.name.equals(clean, true) }) {
            viewModelScope.launch {
                _uiState.update { it.copy(message = getString(Res.string.import_group_duplicate, clean)) }
            }
            return
        }
        viewModelScope.launch { repo.renameGroup(id, clean) }
    }

    /**
     * 一次性清掉组里已经不在跟踪列表的仓库。
     *
     * 备份还原或手动取消跟踪以后，组里会留下「有名字但没数据」的悬挂成员；逐条点移出太慢，
     * 这里整组覆盖写一次。跟踪列表还没读到时（`trackedRepos` 为空）直接不动，避免把整组清空。
     */
    fun pruneUntrackedMembers(groupId: String) {
        val state = _uiState.value
        if (state.trackedRepos.isEmpty()) return
        val group = state.groups.firstOrNull { it.id == groupId } ?: return
        val tracked = state.trackedRepos.map { "${it.owner}/${it.repo}".lowercase() }.toSet()
        val kept = group.keys.filter { it in tracked }
        val removed = group.keys.size - kept.size
        if (removed <= 0) return
        viewModelScope.launch {
            repo.replaceGroups(state.groups.map { if (it.id == groupId) it.copy(keys = kept) else it })
            _uiState.update { it.copy(message = getString(Res.string.import_group_prune, removed)) }
        }
    }

    fun deleteGroup(id: String) {
        viewModelScope.launch {
            repo.deleteGroup(id)
            _uiState.update { it.copy(activeGroupId = null) }
        }
    }

    /** 加入 / 移出一个仓库；[fullName] 传候选的全名即可。 */
    fun toggleGroupMember(groupId: String, fullName: String) {
        val group = _uiState.value.groups.firstOrNull { it.id == groupId } ?: return
        viewModelScope.launch {
            if (fullName.lowercase() in group.keys) {
                repo.removeFromGroup(groupId, fullName)
            } else {
                repo.addToGroup(groupId, fullName)
            }
        }
    }

    /** 组内上移 / 下移：到边界就不动，交给列表自己顶住。 */
    fun moveGroupMember(groupId: String, fullName: String, delta: Int) {
        val group = _uiState.value.groups.firstOrNull { it.id == groupId } ?: return
        val keys = group.keys
        val index = keys.indexOf(fullName)
        if (index < 0) return
        val target = index + delta
        if (target !in keys.indices) return
        val next = keys.toMutableList().also {
            it.removeAt(index)
            it.add(target, fullName)
        }
        viewModelScope.launch { repo.reorderGroup(groupId, next) }
    }

    /** 把成员挪到另一个分组。 */
    fun moveGroupMemberTo(fromGroupId: String, toGroupId: String, fullName: String) {
        if (fromGroupId == toGroupId) return
        viewModelScope.launch { repo.moveGroupMember(fromGroupId, toGroupId, fullName) }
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
            try {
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
            } finally {
                // 以前这里只有成功路径才归零：一旦某次探测抛异常（取消、超时包装失效），
                // verifyTotal 卡在 >0，导入按钮永久灰着、点了也直接 return——表现就是
                // 「验证完了但项目一直没导进去」。
                _uiState.update {
                    it.copy(
                        verifyTotal = 0,
                        verifyDone = 0,
                        items = it.items.map { item -> item.copy(verifying = false) },
                    )
                }
            }
        }
    }

    fun ignore(id: String) {
        val target = _uiState.value.items.firstOrNull { it.id == id } ?: return
        viewModelScope.launch {
            repo.ignoreStar(target.fullName)
            val msg = getString(Res.string.import_ignored_toast, target.fullName)
            _uiState.update { state ->
                val target2 = state.items.firstOrNull { it.id == id }
                state.copy(
                    items = state.items.filterNot { it.id == id },
                    ignoredItems = if (target2 == null) state.ignoredItems else
                        (state.ignoredItems + target2.copy(ignored = true, selected = false)),
                    message = msg,
                )
            }
        }
    }

    /** 从「已忽略」里恢复单条：把它搬回候选列表，并从忽略清单里删掉。 */
    fun unignore(id: String) {
        val target = _uiState.value.ignoredItems.firstOrNull { it.id == id } ?: return
        viewModelScope.launch {
            repo.unignoreStar(target.fullName)
            val restored = target.copy(ignored = false, selected = false)
            _uiState.update { state ->
                state.copy(
                    items = if (state.items.any { it.id == id }) state.items else state.items + restored,
                    ignoredItems = state.ignoredItems.filterNot { it.id == id },
                    message = getString(Res.string.import_restored_toast),
                )
            }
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
            try {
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
                        // add 返回 false 有两种情况：真的没写进去，以及「这个仓库已经在跟踪里」。
                        // 后者是幂等的成功，以前会显示成「写入失败 N 个」，用户以为导入没成功。
                        val added = pkg.isNotBlank() && writeLock.withLock {
                            repo.add(item.owner, item.name, pkg, item.name)
                        }
                        val alreadyTracked = !added && repo.tracked.value.any {
                            it.owner.equals(item.owner, true) && it.repo.equals(item.name, true)
                        }
                        val ok = added || alreadyTracked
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
            } finally {
                // 中途抛异常也不能让页面停在「导入中」，否则下一次点导入毫无反应
                _uiState.update { it.copy(loading = false, verifyTotal = 0, verifyDone = 0) }
            }
        }
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null) }
    }
}