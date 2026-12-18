package com.app.market.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.market.domain.model.github.GithubGroup
import com.app.market.domain.model.github.StarClassifier
import com.app.market.domain.model.github.RepoKind
import com.app.market.resources.import_tab_fork
import com.app.market.resources.import_filter_ignored
import com.app.market.resources.import_restore
import com.app.market.resources.import_group_app
import com.app.market.resources.import_group_module
import com.app.market.resources.import_group_lsp
import com.app.market.resources.import_group_home
import com.app.market.resources.import_group_auto
import com.app.market.resources.import_group_new
import com.app.market.resources.import_group_name
import com.app.market.resources.import_group_members
import com.app.market.resources.import_group_add
import com.app.market.resources.import_group_add_hint
import com.app.market.resources.import_group_rename
import com.app.market.resources.import_group_delete
import com.app.market.resources.import_group_delete_body
import com.app.market.resources.import_group_delete_title
import com.app.market.resources.import_group_empty
import com.app.market.resources.import_group_move_down
import com.app.market.resources.import_group_move_to
import com.app.market.resources.import_group_position
import com.app.market.resources.import_group_prune
import com.app.market.resources.import_group_prune_body
import com.app.market.resources.import_group_prune_title
import com.app.market.resources.import_group_move_up
import com.app.market.resources.import_group_no_other
import com.app.market.resources.import_group_search
import com.app.market.resources.import_group_untracked
import com.app.market.resources.import_group_remove
import com.app.market.resources.import_group_put
import com.app.market.resources.import_group_no_match
import com.app.market.resources.import_group_pick_hint
import com.app.market.resources.cancel
import com.app.market.resources.confirm
import com.app.market.resources.import_group_other
import com.app.market.resources.Res
import com.app.market.resources.github_import
import com.app.market.resources.import_action
import com.app.market.resources.import_action_empty
import com.app.market.resources.import_already
import com.app.market.resources.import_clear_selection
import com.app.market.resources.import_count
import com.app.market.resources.import_empty
import com.app.market.resources.import_filter_all
import com.app.market.resources.import_filter_app
import com.app.market.resources.import_filter_selected
import com.app.market.resources.import_ignore
import com.app.market.resources.import_input_list
import com.app.market.resources.import_input_search
import com.app.market.resources.import_input_user
import com.app.market.resources.import_load
import com.app.market.resources.import_loading_hint
import com.app.market.resources.import_pkg
import com.app.market.resources.import_pkg_none
import com.app.market.resources.import_quality_app
import com.app.market.resources.import_quality_archived
import com.app.market.resources.import_quality_maybe
import com.app.market.resources.import_quality_other
import com.app.market.resources.import_reason_archived
import com.app.market.resources.import_reason_evidence
import com.app.market.resources.import_reason_fork
import com.app.market.resources.import_reason_home
import com.app.market.resources.import_reason_language
import com.app.market.resources.import_reason_list
import com.app.market.resources.import_reason_module
import com.app.market.resources.import_reason_no_clue
import com.app.market.resources.import_reason_verify
import com.app.market.resources.import_reason_word
import com.app.market.resources.import_tab_list
import com.app.market.resources.import_tab_mine
import com.app.market.resources.import_tab_search
import com.app.market.resources.import_tab_user
import com.app.market.resources.import_verify_apk
import com.app.market.resources.import_verify_progress
import com.app.market.resources.loading
import com.app.market.ui.component.AppCompactButton
import com.app.market.ui.component.AppQuietButton
import com.app.market.ui.component.AppShapes
import com.app.market.ui.component.EmptyHint
import com.app.market.ui.component.AppTextButton
import com.app.market.ui.component.ErrorLine
import com.app.market.ui.component.MarketScaffold
import com.app.market.ui.component.MessageAutoDismiss
import com.app.market.ui.component.ChipStrip
import com.app.market.ui.component.SelectChip
import com.app.market.viewmodel.GithubImportViewModel
import com.app.market.viewmodel.ImportCandidate
import com.app.market.viewmodel.ImportFilter
import com.app.market.viewmodel.ImportSource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.window.WindowDialog
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Ok
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 导入 GitHub 仓库：四个来源 + 分类候选 + 批量动作。
 *
 * 和 G-Update 的 StarListActivity 一个路子：默认不勾选任何项，主操作只留「导入 N 项」，
 * 其余（选推荐 / 验证 APK / 清空选择 / 恢复忽略）都是并排的次要按钮。
 */
@Composable
fun GithubImportScreen(
    viewModel: GithubImportViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val activeGroup = state.activeGroup
    // 组里可能留着已不在跟踪列表的仓库（备份还原、手动取消跟踪都会留下），给个一次性清理入口。
    // 跟踪列表还没读到时不能算成「全都没跟踪」，否则会把整组算成待清理
    val untrackedMembers = remember(activeGroup, state.trackedRepos) {
        if (state.trackedRepos.isEmpty()) {
            emptyList()
        } else {
            val tracked = state.trackedRepos.map { "${it.owner}/${it.repo}".lowercase() }.toSet()
            activeGroup?.keys?.filterNot { it in tracked }.orEmpty()
        }
    }
    var creatingGroup by remember { mutableStateOf(false) }
    var renamingGroup by remember { mutableStateOf<GithubGroup?>(null) }
    var groupNameInput by remember { mutableStateOf("") }
    var addingMember by remember { mutableStateOf(false) }
    var memberQuery by remember { mutableStateOf("") }
    var deletingGroup by remember { mutableStateOf<GithubGroup?>(null) }
    var pruningGroup by remember { mutableStateOf<GithubGroup?>(null) }
    // 组内搜索：一个组攒到二三十个仓库时，逐个翻太慢
    var memberFilter by remember { mutableStateOf("") }
    // 点组内某个仓库后弹出的操作面板（排序 / 换组 / 移出）
    var memberMenu by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(activeGroup?.id) { memberFilter = "" }

    // 提示条是「刚才这次操作的结果」，不是常驻状态：几秒后自动收掉，
    // 否则「已导入 12 条」会一直挂在列表顶上，被误读成当前状态。
    MessageAutoDismiss(state.message, viewModel::clearMessage)

    MarketScaffold(
        title = stringResource(Res.string.github_import),
        onBack = onBack,
        bottomContent = {
            // 底部这条是「验证 / 导入当前勾选的候选」，只在按来源浏览时有意义：
            // 分组视图里没有候选列表，留着会让人以为能直接往组里导
            if (activeGroup == null) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AppQuietButton(
                        text = stringResource(Res.string.import_verify_apk),
                        onClick = viewModel::verifySelected,
                        // 有一批在跑（验证或导入共用这组计数）时不能再点，否则计数会被重置
                        enabled = state.selectedCount > 0 && state.verifyTotal == 0,
                    )
                    AppQuietButton(
                        text = stringResource(Res.string.import_clear_selection),
                        onClick = viewModel::clearSelection,
                        enabled = state.selectedCount > 0,
                    )
                }
                AppCompactButton(
                    text = if (state.selectedCount > 0) {
                        stringResource(Res.string.import_action, state.selectedCount)
                    } else {
                        stringResource(Res.string.import_action_empty)
                    },
                    onClick = viewModel::importSelected,
                    enabled = state.selectedCount > 0 && !state.loading && state.verifyTotal == 0,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            }
        },
    ) { innerPadding, backdropModifier, _ ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().then(backdropModifier),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "sources") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ImportSource.entries.forEach { source ->
                        SelectChip(
                            text = stringResource(source.labelRes),
                            active = state.source == source,
                            onClick = { viewModel.setSource(source) },
                        )
                    }
                }
            }
            // 下面这几块都是「按来源拉一批候选」用的，进了自定义分组视图就没意义了，
            // 留着只会把成员列表顶到屏幕外
            if (state.loading && activeGroup == null) {
                item(key = "loading") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        // 「我的 Star」来源没有输入卡，原来加载时整页只有底部按钮变灰，
                        // 看不出到底在转还是死了；这里给一条不限量的扫动条兜住所有来源
                        LoadingSweepBar(modifier = Modifier.fillMaxWidth())
                        Text(
                            text = stringResource(Res.string.import_loading_hint),
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }
            }
            if (activeGroup == null && state.source != ImportSource.MINE && state.source != ImportSource.FORK) {
                item(key = "input") {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TextField(
                                value = state.input,
                                onValueChange = viewModel::setInput,
                                label = stringResource(state.source.inputHintRes),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                AppCompactButton(
                                    text = stringResource(Res.string.import_load),
                                    onClick = viewModel::load,
                                    enabled = !state.loading,
                                )
                                if (state.loading) {
                                    Text(
                                        text = stringResource(Res.string.loading),
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            state.message?.let { message ->
                item(key = "message") {
                    Text(
                        text = message,
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }
            }
            if (activeGroup == null && state.verifyTotal > 0) {
                item(key = "verify") {
                    Text(
                        text = stringResource(
                            Res.string.import_verify_progress,
                            state.verifyDone,
                            state.verifyTotal,
                        ),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
            item(key = "groups") {
                // 分组攒多了以前折成好几排把顶部撑高，改成单行横向滑
                ChipStrip {
                    SelectChip(
                        text = stringResource(Res.string.import_group_auto),
                        active = state.activeGroupId == null,
                        onClick = { viewModel.setActiveGroup(null) },
                    )
                    state.groups.forEach { group ->
                        // 芯片上带成员数：与 Fork 页、跟踪页三处口径统一，组多了也能一眼看出哪个是空的
                        SelectChip(
                            text = if (group.keys.isNotEmpty()) "${group.name} ${group.keys.size}" else group.name,
                            active = state.activeGroupId == group.id,
                            onClick = { viewModel.setActiveGroup(group.id) },
                            // 名字起长一点就只这一块把整行挤爆，限制一下宽度
                            modifier = Modifier.widthIn(max = 160.dp),
                        )
                    }
                    SelectChip(
                        text = stringResource(Res.string.import_group_new),
                        active = false,
                        onClick = {
                            groupNameInput = ""
                            creatingGroup = true
                        },
                    )
                }
            }
            if (activeGroup != null) {
                // 自定义分组：只列组内成员，操作都摆在这一行里（添加 / 重命名 / 删除）
                item(key = "group-actions") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(Res.string.import_group_members, activeGroup.keys.size),
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = stringResource(Res.string.import_group_add),
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.primary,
                            modifier = Modifier.clickable {
                                memberQuery = ""
                                addingMember = true
                            },
                        )
                        Text(
                            text = stringResource(Res.string.import_group_rename),
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.clickable {
                                groupNameInput = activeGroup.name
                                renamingGroup = activeGroup
                            },
                        )
                        Text(
                            text = stringResource(Res.string.import_group_delete),
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.error,
                            modifier = Modifier.clickable { deletingGroup = activeGroup },
                        )
                    }
                }
                if (untrackedMembers.isNotEmpty()) {
                    item(key = "group-prune") {
                        Text(
                            text = stringResource(Res.string.import_group_prune, untrackedMembers.size),
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.primary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp)
                                .clickable { pruningGroup = activeGroup },
                        )
                    }
                }
                if (activeGroup.keys.isEmpty()) {
                    item(key = "group-empty") {
                        EmptyHint(text = stringResource(Res.string.import_group_empty), verticalPadding = 32)
                    }
                }
                if (activeGroup.keys.size > 5) {
                    item(key = "group-search") {
                        TextField(
                            value = memberFilter,
                            onValueChange = { memberFilter = it },
                            label = stringResource(Res.string.import_group_search),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        )
                    }
                }
                val query = memberFilter.trim().lowercase()
                val members = if (query.isEmpty()) {
                    activeGroup.keys
                } else {
                    activeGroup.keys.filter { it.contains(query) }
                }
                if (members.isEmpty()) {
                    item(key = "group-no-match") {
                        EmptyHint(
                            text = stringResource(Res.string.import_group_no_match),
                            verticalPadding = 24,
                        )
                    }
                }
                items(members, key = { "member-$it" }) { key ->
                    val known = state.items.firstOrNull { it.id == key }
                        ?: state.ignoredItems.firstOrNull { it.id == key }
                    val tracked = state.trackedRepos.firstOrNull {
                        "${it.owner}/${it.repo}".lowercase() == key
                    }
                    GroupMemberRow(
                        fullName = key,
                        description = known?.description?.ifBlank { tracked?.label.orEmpty() }
                            ?: tracked?.label.orEmpty(),
                        // 组里留着一个已经不在跟踪列表的仓库时，得让人一眼看出来，
                        // 否则只会觉得「这行怎么没图标没版本」
                        untracked = tracked == null,
                        onRemove = { viewModel.toggleGroupMember(activeGroup.id, key) },
                        onOpenMenu = { memberMenu = key },
                    )
                }
            } else {
            item(key = "filters") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(
                            Res.string.import_count,
                            state.items.size,
                            state.selectedCount,
                        ),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ImportFilter.entries.forEach { filter ->
                            SelectChip(
                                text = stringResource(filter.labelRes),
                                active = state.filter == filter,
                                onClick = { viewModel.setFilter(filter) },
                            )
                        }
                    }
                }
            }
            val visible = state.visible
            if (visible.isEmpty() && !state.loading) {
                item(key = "empty") {
                    EmptyHint(text = stringResource(Res.string.import_empty), verticalPadding = 32)
                }
            }
            // 按项目形态分组：安卓应用 → 面具模块 → HA 集成 → 其他。
            // 以前整页只有「推荐/待确认」这类质量档，看不出这仓库到底是 App、模块还是集成
            state.grouped.forEach { (kind, rows) ->
                item(key = "group-$kind") {
                    Text(
                        text = stringResource(groupLabelRes(kind)),
                        style = MiuixTheme.textStyles.title4,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(start = 4.dp, top = 6.dp, bottom = 2.dp),
                    )
                }
                items(rows, key = { it.id }) { item ->
                    ImportCandidateCard(
                        item = item,
                        onToggle = { viewModel.toggle(item.id) },
                        onIgnore = { viewModel.ignore(item.id) },
                        onRestore = { viewModel.unignore(item.id) },
                    )
                }
            }
            }
        }

        // 清理未跟踪成员也走确认：虽然不影响跟踪状态，但会把成员从组里拿掉
        WindowDialog(
            show = pruningGroup != null,
            title = stringResource(Res.string.import_group_prune_title),
            onDismissRequest = { pruningGroup = null },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(
                        Res.string.import_group_prune_body,
                        pruningGroup?.name.orEmpty(),
                        untrackedMembers.size,
                    ),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Row(modifier = Modifier.fillMaxWidth()) {
                    AppTextButton(
                        modifier = Modifier.weight(1f),
                        text = stringResource(Res.string.cancel),
                        onClick = { pruningGroup = null },
                    )
                    AppTextButton(
                        modifier = Modifier.weight(1f),
                        text = stringResource(Res.string.import_group_prune, untrackedMembers.size),
                        onClick = {
                            pruningGroup?.let { viewModel.pruneUntrackedMembers(it.id) }
                            pruningGroup = null
                        },
                    )
                }
            }
        }

        // 删除分组要二次确认：误触一下就把整组拆掉，成员还得一个个捡回来
        WindowDialog(
            show = deletingGroup != null,
            title = stringResource(Res.string.import_group_delete_title),
            onDismissRequest = { deletingGroup = null },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(
                        Res.string.import_group_delete_body,
                        deletingGroup?.name.orEmpty(),
                        deletingGroup?.keys?.size ?: 0,
                    ),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Row(modifier = Modifier.fillMaxWidth()) {
                    AppTextButton(
                        modifier = Modifier.weight(1f),
                        text = stringResource(Res.string.cancel),
                        onClick = { deletingGroup = null },
                    )
                    AppTextButton(
                        modifier = Modifier.weight(1f),
                        text = stringResource(Res.string.import_group_delete),
                        onClick = {
                            deletingGroup?.let { viewModel.deleteGroup(it.id) }
                            deletingGroup = null
                        },
                    )
                }
            }
        }

        // 新建 / 重命名分组：名称在对话框里输，确认后才落盘
        WindowDialog(
            show = creatingGroup || renamingGroup != null,
            title = stringResource(
                if (renamingGroup != null) Res.string.import_group_rename else Res.string.import_group_new,
            ),
            onDismissRequest = {
                creatingGroup = false
                renamingGroup = null
            },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TextField(
                    value = groupNameInput,
                    onValueChange = { groupNameInput = it },
                    label = stringResource(Res.string.import_group_name),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(modifier = Modifier.fillMaxWidth()) {
                    AppTextButton(
                        modifier = Modifier.weight(1f),
                        text = stringResource(Res.string.cancel),
                        onClick = {
                            creatingGroup = false
                            renamingGroup = null
                        },
                    )
                    AppTextButton(
                        modifier = Modifier.weight(1f),
                        text = stringResource(Res.string.confirm),
                        enabled = groupNameInput.isNotBlank(),
                        onClick = {
                            val name = groupNameInput.trim()
                            val renaming = renamingGroup
                            if (renaming != null) viewModel.renameGroup(renaming.id, name) else viewModel.createGroup(name)
                            creatingGroup = false
                            renamingGroup = null
                        },
                    )
                }
            }
        }

        // 组内成员的位置与归属：靠上移 / 下移调顺序，或整条挪到别的分组
        WindowDialog(
            show = memberMenu != null,
            title = memberMenu.orEmpty(),
            onDismissRequest = { memberMenu = null },
        ) {
            val member = memberMenu
            val group = activeGroup
            if (member != null && group != null) {
                val index = group.keys.indexOf(member)
                val others = state.groups.filter { it.id != group.id }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    // 调顺序得看得见自己排第几，否则点了上移也说不清动没动
                    if (index >= 0) {
                        Text(
                            text = stringResource(
                                Res.string.import_group_position,
                                index + 1,
                                group.keys.size,
                            ),
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth()) {
                        AppTextButton(
                            modifier = Modifier.weight(1f),
                            text = stringResource(Res.string.import_group_move_up),
                            enabled = index > 0,
                            onClick = {
                                viewModel.moveGroupMember(group.id, member, -1)
                                memberMenu = null
                            },
                        )
                        AppTextButton(
                            modifier = Modifier.weight(1f),
                            text = stringResource(Res.string.import_group_move_down),
                            enabled = index >= 0 && index < group.keys.lastIndex,
                            onClick = {
                                viewModel.moveGroupMember(group.id, member, 1)
                                memberMenu = null
                            },
                        )
                    }
                    Text(
                        text = stringResource(Res.string.import_group_move_to),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    if (others.isEmpty()) {
                        Text(
                            text = stringResource(Res.string.import_group_no_other),
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    } else {
                        // 目标分组多了就是一长串，限制高度自己滚
                        LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp)) {
                            items(others, key = { "move-${it.id}" }) { other ->
                                Text(
                                    text = other.name,
                                    style = MiuixTheme.textStyles.body1,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            viewModel.moveGroupMemberTo(group.id, other.id, member)
                                            memberMenu = null
                                        }
                                        .padding(vertical = 8.dp),
                                )
                            }
                        }
                    }
                    AppTextButton(
                        modifier = Modifier.fillMaxWidth(),
                        text = stringResource(Res.string.import_group_remove),
                        onClick = {
                            viewModel.toggleGroupMember(group.id, member)
                            memberMenu = null
                        },
                    )
                    AppTextButton(
                        modifier = Modifier.fillMaxWidth(),
                        text = stringResource(Res.string.cancel),
                        onClick = { memberMenu = null },
                    )
                }
            }
        }

        // 往分组里加项目：当前来源的候选先列，再把已跟踪但不在候选里的仓库补在后面，
        // 这样「分组管理」不会被来源页的加载范围卡住；条目多了用上面的框搜
        WindowDialog(
            show = addingMember,
            title = stringResource(Res.string.import_group_add),
            onDismissRequest = { addingMember = false },
        ) {
            val picks = remember(state.items, state.trackedRepos) {
                val fromItems = state.items.map { it.id to it.description }
                val seen = fromItems.map { it.first }.toSet()
                fromItems + state.trackedRepos
                    .map { "${it.owner}/${it.repo}".lowercase() to it.label }
                    .filterNot { it.first in seen }
                    .distinctBy { it.first }
            }
            val keyword = memberQuery.trim().lowercase()
            val filtered = if (keyword.isBlank()) picks else picks.filter { it.first.contains(keyword) }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (picks.isEmpty()) {
                    Text(
                        text = stringResource(Res.string.import_group_add_hint),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                } else {
                    TextField(
                        value = memberQuery,
                        onValueChange = { memberQuery = it },
                        label = stringResource(Res.string.import_group_pick_hint),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (filtered.isEmpty()) {
                        EmptyHint(text = stringResource(Res.string.import_group_no_match), verticalPadding = 20)
                    } else {
                        LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                            items(filtered, key = { "pick-${it.first}" }) { pick ->
                                val inGroup = activeGroup?.keys?.contains(pick.first) == true
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            activeGroup?.let { viewModel.toggleGroupMember(it.id, pick.first) }
                                        }
                                        .padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = pick.first,
                                            style = MiuixTheme.textStyles.footnote1,
                                        )
                                        if (pick.second.isNotBlank()) {
                                            Text(
                                                text = pick.second,
                                                style = MiuixTheme.textStyles.footnote2,
                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                    Text(
                                        text = stringResource(
                                            if (inGroup) Res.string.import_group_remove else Res.string.import_group_put,
                                        ),
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = if (inGroup) MiuixTheme.colorScheme.onSurfaceVariantSummary else MiuixTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                }
                AppTextButton(
                    modifier = Modifier.fillMaxWidth(),
                    text = stringResource(Res.string.confirm),
                    onClick = { addingMember = false },
                )
            }
        }
    }
}

/** 分组里的一个仓库：名称 + 全名，右侧一个「移出」。 */
@Composable
private fun GroupMemberRow(
    fullName: String,
    description: String,
    untracked: Boolean,
    onRemove: () -> Unit,
    onOpenMenu: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenMenu)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = fullName,
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
                if (description.isNotBlank()) {
                    Text(
                        text = description,
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                    )
                }
                if (untracked) {
                    Text(
                        text = stringResource(Res.string.import_group_untracked),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                    )
                }
            }
            Text(
                text = stringResource(Res.string.import_group_remove),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.primary,
                modifier = Modifier.clickable(onClick = onRemove),
            )
        }
    }
}

@Composable
private fun ImportCandidateCard(
    item: ImportCandidate,
    onToggle: () -> Unit,
    onIgnore: () -> Unit,
    onRestore: () -> Unit,
) {
    // 整张卡片就是选择区：导入页里最常见的动作是「勾一下这个」，
    // 之前只有右上角那个显示质量档位的 chip 能点，看起来是标签、也没人知道它能选，
    // 于是整页「只能看不能选」。这里把点击范围放到整卡，质量档位退回纯标签。
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = item.selectable, onClick = onToggle),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SelectionMark(selected = item.selected, enabled = item.selectable)
                Text(
                    text = item.fullName,
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                QualityTag(text = stringResource(groupLabelRes(item.kind)))
            }
            Text(
                text = stringResource(item.reasonRes, item.reasonArg),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            if (item.description.isNotBlank()) {
                Text(
                    text = item.description,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 2,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (item.pkg.isBlank()) {
                        stringResource(Res.string.import_pkg_none)
                    } else {
                        stringResource(Res.string.import_pkg, item.pkg)
                    },
                    style = MiuixTheme.textStyles.footnote1,
                    color = if (item.pkg.isBlank()) {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    } else {
                        MiuixTheme.colorScheme.primary
                    },
                    modifier = Modifier.weight(1f),
                )
                if (item.verifying) {
                    Text(
                        text = stringResource(Res.string.loading),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.primary,
                    )
                }
                if (item.tracked) {
                    Text(
                        text = stringResource(Res.string.import_already),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                if (item.ignored) {
                    // 「已忽略」页里这一行不再是「忽略」而是「恢复」，只找回这一条
                    Text(
                        text = stringResource(Res.string.import_restore),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(horizontal = 2.dp)
                            .clickable(onClick = onRestore),
                    )
                } else {
                    Text(
                        text = stringResource(Res.string.import_ignore),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier
                            .padding(horizontal = 2.dp)
                            .then(
                                if (item.tracked) Modifier else Modifier.clickable(onClick = onIgnore),
                            ),
                    )
                }
            }
            if (item.error.isNotBlank()) {
                ErrorLine(text = item.error)
            }
        }
    }
}

@Composable
private fun LoadingSweepBar(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "import-loading")
    val shift by transition.animateFloat(
        initialValue = -0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 1100, easing = LinearEasing)),
        label = "import-loading-shift",
    )
    BoxWithConstraints(
        modifier = modifier
            .height(3.dp)
            .clip(AppShapes.Pill)
            .background(MiuixTheme.colorScheme.surfaceContainer),
    ) {
        Box(
            modifier = Modifier
                .offset(x = maxWidth * shift)
                .width(maxWidth * 0.35f)
                .fillMaxHeight()
                .clip(AppShapes.Pill)
                .background(MiuixTheme.colorScheme.primary),
        )
    }
}

@Composable
private fun SelectionMark(selected: Boolean, enabled: Boolean) {
    val accent = if (enabled) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(if (selected) accent else Color.Transparent)
            .border(width = 1.5.dp, color = accent, shape = CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(
                imageVector = MiuixIcons.Ok,
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onPrimary,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

/** 质量档位只是说明，不参与交互（选中态由左侧 SelectionMark 表达）。 */
@Composable
private fun QualityTag(text: String) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.footnote1,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        maxLines = 1,
        modifier = Modifier
            .background(MiuixTheme.colorScheme.surfaceContainer, AppShapes.Pill)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

private val ImportSource.labelRes: StringResource
    get() = when (this) {
        ImportSource.MINE -> Res.string.import_tab_mine
        ImportSource.FORK -> Res.string.import_tab_fork
        ImportSource.USER -> Res.string.import_tab_user
        ImportSource.LIST -> Res.string.import_tab_list
        ImportSource.SEARCH -> Res.string.import_tab_search
    }

private val ImportSource.inputHintRes: StringResource
    get() = when (this) {
        ImportSource.FORK -> Res.string.import_input_search
        ImportSource.USER -> Res.string.import_input_user
        ImportSource.LIST -> Res.string.import_input_list
        else -> Res.string.import_input_search
    }

private val ImportFilter.labelRes: StringResource
    get() = when (this) {
        ImportFilter.ALL -> Res.string.import_filter_all
        ImportFilter.SELECTED -> Res.string.import_filter_selected
        ImportFilter.IGNORED -> Res.string.import_filter_ignored
    }

/** 类型分组标题与行内标签共用一套文案，避免「标题写模块、标签写 APK」。 */
private fun groupLabelRes(kind: String): StringResource = when (kind) {
    RepoKind.APP -> Res.string.import_group_app
    RepoKind.MODULE -> Res.string.import_group_module
    RepoKind.LSP -> Res.string.import_group_lsp
    RepoKind.HOME -> Res.string.import_group_home
    else -> Res.string.import_group_other
}

private val StarClassifier.StarQuality.labelRes: StringResource
    get() = when (this) {
        StarClassifier.StarQuality.APP -> Res.string.import_quality_app
        StarClassifier.StarQuality.MAYBE -> Res.string.import_quality_maybe
        StarClassifier.StarQuality.OTHER -> Res.string.import_quality_other
        StarClassifier.StarQuality.ARCHIVED -> Res.string.import_quality_archived
    }

private val ImportCandidate.reasonRes: StringResource
    get() = when (reasonCode) {
        StarClassifier.StarReasonCode.ARCHIVED -> Res.string.import_reason_archived
        StarClassifier.StarReasonCode.FORK -> Res.string.import_reason_fork
        StarClassifier.StarReasonCode.HOME_TOPIC -> Res.string.import_reason_home
        StarClassifier.StarReasonCode.MODULE_TOPIC -> Res.string.import_reason_module
        StarClassifier.StarReasonCode.NON_APP_WORD -> Res.string.import_reason_word
        StarClassifier.StarReasonCode.NON_APP_LANGUAGE -> Res.string.import_reason_language
        StarClassifier.StarReasonCode.EVIDENCE -> Res.string.import_reason_evidence
        StarClassifier.StarReasonCode.NEED_VERIFY -> Res.string.import_reason_verify
        StarClassifier.StarReasonCode.LIST_NO_META -> Res.string.import_reason_list
        StarClassifier.StarReasonCode.NO_CLUE -> Res.string.import_reason_no_clue
    }