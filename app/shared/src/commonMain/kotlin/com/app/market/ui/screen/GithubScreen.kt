package com.app.market.ui.screen

import com.app.market.resources.actions_off
import com.app.market.resources.actions_on
import com.app.market.resources.add_repo
import com.app.market.resources.changelog
import com.app.market.resources.check_cancel
import com.app.market.resources.check_updates
import com.app.market.resources.clear
import com.app.market.resources.collapse_add
import com.app.market.resources.empty_filtered
import com.app.market.resources.filter_all
import com.app.market.resources.github_group_empty
import com.app.market.resources.filter_failed
import com.app.market.resources.filter_latest
import com.app.market.resources.filter_updating
import com.app.market.resources.github_assets_count
import com.app.market.resources.github_import_entry
import com.app.market.resources.github_empty_no_repos
import com.app.market.resources.github_empty_not_checked
import com.app.market.resources.github_latest_version
import com.app.market.resources.github_local_version
import com.app.market.resources.github_check_now
import com.app.market.resources.github_pending_check
import com.app.market.resources.github_not_installed
import com.app.market.resources.github_search_hint
import com.app.market.resources.github_token
import com.app.market.resources.github_token_hint
import com.app.market.resources.github_token_saved
import com.app.market.resources.github_token_unset
import com.app.market.resources.ignore_version
import com.app.market.resources.label_field_hint
import com.app.market.resources.more_options
import com.app.market.resources.nav_software
import com.app.market.resources.no_assets
import com.app.market.resources.no_release_yet
import com.app.market.resources.open_release
import com.app.market.resources.package_field_hint
import com.app.market.resources.pick_apk
import com.app.market.resources.prerelease_off
import com.app.market.resources.prerelease_on
import com.app.market.resources.refresh
import com.app.market.resources.remove_tracking
import com.app.market.resources.repo_field_hint
import com.app.market.resources.save
import com.app.market.resources.save_and_check
import com.app.market.resources.state_up_to_date
import com.app.market.resources.state_update_available
import com.app.market.resources.state_version_unknown
import com.app.market.resources.status_checking
import com.app.market.resources.status_idle
import com.app.market.resources.suffix_ignored
import com.app.market.resources.suffix_prerelease
import com.app.market.resources.tab_app_updates
import com.app.market.resources.tab_fork_follow
import com.app.market.resources.tab_github_updates
import com.app.market.resources.token_verified
import com.app.market.resources.token_verifying
import com.app.market.resources.unignore
import com.app.market.resources.updates_available_count
import com.app.market.resources.version_tracking
import com.app.market.resources.view_build

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlin.time.ExperimentalTime
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.market.domain.model.download.DownloadState
import com.app.market.ui.component.AppSpacing
import com.app.market.ui.component.MarkdownText
import com.app.market.ui.component.ChipStrip
import com.app.market.ui.component.SelectChip
import com.app.market.domain.model.github.GithubRowTier
import com.app.market.domain.model.github.GithubUpdate
import com.app.market.domain.model.market.MarketAppInfo
import com.app.market.ui.component.MainTabScaffold
import com.app.market.ui.component.MessageAutoDismiss
import com.app.market.ui.component.PageVerticalPadding
import com.app.market.viewmodel.GithubForkViewModel
import com.app.market.viewmodel.GithubUpdatesViewModel
import com.app.market.viewmodel.UpdatesViewModel
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.More
import top.yukonga.miuix.kmp.icon.extended.Ok
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import com.app.market.ui.util.relativeCheckedAt
import com.app.market.ui.component.PrimaryPillButton
import com.app.market.ui.component.EmptyHint
import com.app.market.ui.navigation.LocalNavigator
import com.app.market.ui.component.ErrorLine
import com.app.market.ui.component.AppCompactButton
import com.app.market.ui.component.AppQuietButton
import com.app.market.ui.component.AppShapes
import com.app.market.resources.Res
import com.app.market.resources.update_all
import org.jetbrains.compose.resources.stringResource
import com.app.market.ui.navigation.SoftwareTabRequest
import androidx.compose.runtime.saveable.rememberSaveable
import com.app.market.resources.github_token_clear_confirm
import com.app.market.ui.component.AppTextButton
import top.yukonga.miuix.kmp.window.WindowDialog
import com.app.market.resources.cancel
import com.app.market.resources.confirm
import top.yukonga.miuix.kmp.basic.ButtonDefaults

/**
 * 「软件」页，页内三级切换：应用更新（本地已装应用）/ GitHub 软件更新 / Fork 跟进。
 */
@OptIn(ExperimentalTime::class)
@Composable
fun SoftwareTab(
    updatesViewModel: UpdatesViewModel,
    githubViewModel: GithubUpdatesViewModel,
    forkViewModel: GithubForkViewModel,
    bottomPadding: Dp,
    onOpenDetail: (MarketAppInfo) -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    // 从「检测完成」通知点进来时直接落到对应子页，不再让人自己切一次
    val requestedTab by SoftwareTabRequest.requested.collectAsStateWithLifecycle()
    LaunchedEffect(requestedTab) {
        requestedTab?.let {
            tab = it
            SoftwareTabRequest.consume()
        }
    }
    val updatesState by updatesViewModel.uiState.collectAsStateWithLifecycle()
    val githubState by githubViewModel.uiState.collectAsStateWithLifecycle()
    val forkState by forkViewModel.uiState.collectAsStateWithLifecycle()
    val autoRefresh by githubViewModel.autoRefreshOnOpen.collectAsStateWithLifecycle()

    // 设置里开了「进入页面自动刷新」才会联网检查；默认只显示上次缓存的结果。
    LaunchedEffect(tab, autoRefresh) {
        if (!autoRefresh) return@LaunchedEffect
        when (tab) {
            1 -> githubViewModel.check()
            2 -> forkViewModel.refresh()
        }
    }

    MainTabScaffold(
        title = stringResource(Res.string.nav_software),
        actions = {
            // 三个子页共用一个文字动作，样式和位置完全一致，不再文字/文字/图标三种写法
            val busy = when (tab) {
                0 -> updatesState.loading
                1 -> githubState.loading
                else -> forkState.loading
            }
            // 三个子页都能中途取消：以前只有「应用更新」能停，GitHub / Fork 跑起来只能干等
            val label = when {
                busy -> stringResource(Res.string.check_cancel)
                tab == 2 -> stringResource(Res.string.refresh)
                else -> stringResource(Res.string.check_updates)
            }
            Text(
                text = label,
                fontWeight = FontWeight.Bold,
                color = MiuixTheme.colorScheme.primary,
                modifier = Modifier
                    .clickable(interactionSource = null, indication = null) {
                        when {
                            busy -> when (tab) {
                                0 -> updatesViewModel.cancelCheck()
                                1 -> githubViewModel.cancelCheck()
                                else -> forkViewModel.cancelCheck()
                            }
                            // 一次操作只触发一路检测：以前点「检查更新」会同时打 GitHub 更新 + Fork 两批请求，
                            // 既是功能重复，也是两个前台服务会话互相踩的源头
                            tab == 0 -> updatesViewModel.runCheck()
                            tab == 1 -> githubViewModel.check()
                            else -> forkViewModel.refresh()
                        }
                    }
                    .padding(horizontal = 12.dp),
            )
        },
    ) { topPadding, backdropModifier, scrollBehavior ->
        Column(Modifier.fillMaxSize().then(backdropModifier)) {
            SubTabRow(
                labels = listOf(
                    stringResource(Res.string.tab_app_updates),
                    stringResource(Res.string.tab_github_updates),
                    stringResource(Res.string.tab_fork_follow),
                ),
                selected = tab,
                onSelect = { tab = it },
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = topPadding + 8.dp, bottom = 4.dp),
            )
            Box(Modifier.weight(1f)) {
                when (tab) {
                    0 -> PullToRefresh(
                        isRefreshing = updatesState.loading,
                        onRefresh = { updatesViewModel.runCheck() },
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        UpdatesTab(
                            viewModel = updatesViewModel,
                            bottomPadding = bottomPadding,
                            onOpenDetail = onOpenDetail,
                            embedded = true,
                            scrollBehavior = scrollBehavior,
                        )
                    }
                    1 -> PullToRefresh(
                        isRefreshing = githubState.loading,
                        onRefresh = { githubViewModel.check() },
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        GithubUpdatesPane(githubViewModel, forkViewModel, bottomPadding, scrollBehavior)
                    }
                    else -> PullToRefresh(
                        isRefreshing = forkState.loading,
                        onRefresh = { forkViewModel.refresh() },
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        GithubForkPane(forkViewModel, bottomPadding, scrollBehavior)
                    }
                }
            }
        }
    }
}

@Composable
private fun SubTabRow(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 三个中文标签在窄屏上会顶出右边界（「软件更新 / GitHub 更新 / Fork 跟进」），
    // 和筛选行一样交给 FlowRow 换行，别用固定 Row 硬挤。
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        labels.forEachIndexed { index, label ->
            val active = selected == index
            Box(
                modifier = Modifier
                    .background(
                        color = if (active) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.surfaceContainer,
                        shape = AppShapes.Pill,
                    )
                    .clickable { onSelect(index) }
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            ) {
                Text(
                    text = label,
                    style = MiuixTheme.textStyles.footnote1,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                    color = if (active) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun GithubUpdatesPane(
    viewModel: GithubUpdatesViewModel,
    tokenViewModel: GithubForkViewModel,
    bottomPadding: Dp,
    scrollBehavior: ScrollBehavior,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val downloadStates by viewModel.downloadStates.collectAsStateWithLifecycle()
    val lastCheckedAt by viewModel.lastCheckedAt.collectAsStateWithLifecycle()
    // 令牌没填就地显示输入框：不用跳设置页，也不至于被匿名配额卡成「检查失败」
    val savedToken by tokenViewModel.token.collectAsStateWithLifecycle()
    // 表单内容跟「是否展开」都要跨配置变更（旋转/分屏/字号）保留：之前用 remember，
    // 输入到一半转一下屏就白打了
    var showAdd by rememberSaveable { mutableStateOf(false) }
    var repoInput by rememberSaveable { mutableStateOf("") }
    var packageInput by rememberSaveable { mutableStateOf("") }
    var labelInput by rememberSaveable { mutableStateOf("") }
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val keyword by viewModel.keyword.collectAsStateWithLifecycle()
    val groups by viewModel.groups.collectAsStateWithLifecycle()
    val groupFilter by viewModel.groupFilter.collectAsStateWithLifecycle()
    var expanded by remember { mutableStateOf<Set<String>>(emptySet()) }
    var menuFor by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf<String?>(null) }
    /** 打开的是哪个仓库的详情页（存 key，数据变化后仍能取到最新一条） */
    var detailKey by remember { mutableStateOf<String?>(null) }

    // 选了自定义分组时，统计和列表都只算组内：否则顶上写「共 30 个」，
    // 列表里却只有 5 个，看着像丢数据
    val activeGroupKeys = remember(groups, groupFilter) {
        groups.firstOrNull { it.id == groupFilter }?.keys?.toSet()
    }
    val scoped = remember(state.items, activeGroupKeys) {
        if (activeGroupKeys == null) {
            state.items
        } else {
            state.items.filter { "${it.app.owner}/${it.app.repo}".lowercase() in activeGroupKeys }
        }
    }
    // 分组芯片上的数字：按全量跟踪列表算，与 Fork 页的芯片口径一致（不受当前分组筛选影响）
    val groupCounts = remember(groups, state.items) {
        val ownerKeys = state.items.map { "${it.app.owner}/${it.app.repo}".lowercase() }
        groups.associate { group ->
            val keys = group.keys
            group.id to ownerKeys.count { it in keys }
        }
    }
    // 四个统计一次遍历算完并 remember：原来每次重组都要跑 4 遍 count，
    // 列表滚动 + 整轮检查边跑边刷新时这是纯浪费
    val (total, updating, latest, failed) = remember(scoped) {
        var up = 0
        var same = 0
        var bad = 0
        scoped.forEach { item ->
            // 分段口径只在 `GithubUpdate.tier` 里定义一次，这里只做计数：
            // 以前这里和筛选、排序各写一串条件，同一类空档补了三轮才补齐。
            when (item.tier) {
                GithubRowTier.UPDATABLE -> up++
                GithubRowTier.UP_TO_DATE -> same++
                GithubRowTier.FAILED -> bad++
                GithubRowTier.NO_RELEASE -> Unit
            }
        }
        listOf(scoped.size, up, same, bad)
    }
    // 每次重组都重跑一遍过滤，滚动时（30+ 仓库、整轮检查中每秒都在刷新）会被重复触发
    val visible = remember(scoped, filter, keyword) {
        val key = keyword.trim()
        scoped.filter { item ->
            val byFilter = when (filter) {
                1 -> item.tier == GithubRowTier.UPDATABLE
                2 -> item.tier == GithubRowTier.UP_TO_DATE
                3 -> item.tier == GithubRowTier.FAILED
                else -> true
            }
            byFilter && (key.isEmpty() || item.app.label.contains(key, true) ||
                item.app.packageName.contains(key, true) ||
                "${item.app.owner}/${item.app.repo}".contains(key, true))
        }
    }

    // 「已排队 3 个」「仓库格式不对」都是一次性反馈，看完自动收掉，别跟「上次检查时间」混在一起
    MessageAutoDismiss(state.message, viewModel::clearMessage)

    Box(Modifier.fillMaxSize()) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().scrollEndHaptic().overScrollVertical()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        contentPadding = PaddingValues(top = 8.dp, bottom = bottomPadding + PageVerticalPadding),
    ) {
        // 版本追踪总览：标题 + 状态、四项统计、分段筛选，不再铺一排按钮
        item(key = "summary") {
            GithubSummaryCard(
                loading = state.loading,
                lastCheckedAt = lastCheckedAt,
                progressDone = state.progressDone,
                progressTotal = state.progressTotal,
                total = total,
                updating = updating,
                latest = latest,
                failed = failed,
                filter = filter,
                message = state.message,
                onFilter = viewModel::setFilter,
                onDownloadAll = viewModel::downloadAll,
            )
        }

        if (savedToken.isBlank()) {
            item(key = "token") {
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                    GithubTokenPreference(tokenViewModel)
                }
            }
        }

        // 搜索：一行输入 + 清空
        item(key = "search") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextField(
                    value = keyword,
                    onValueChange = viewModel::setKeyword,
                    label = stringResource(Res.string.github_search_hint),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                if (keyword.isNotEmpty()) {
                    Text(
                        text = stringResource(Res.string.clear),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 12.dp).clickable { viewModel.setKeyword("") },
                    )
                }
            }
        }

        if (groups.isNotEmpty()) {
            // 自定义分组：导入页建的组在这里也能用来筛，省得靠搜索一个个找
            item(key = "groups") {
                ChipStrip(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                    SelectChip(
                        text = stringResource(Res.string.filter_all),
                        active = groupFilter == null,
                        onClick = { viewModel.setGroupFilter(null) },
                    )
                    groups.forEach { group ->
                        val count = groupCounts[group.id] ?: 0
                        SelectChip(
                            text = if (count > 0) "${group.name} $count" else group.name,
                            active = groupFilter == group.id,
                            onClick = { viewModel.setGroupFilter(group.id) },
                            modifier = Modifier.widthIn(max = 160.dp),
                        )
                    }
                }
            }
        }

        // 低频操作收进两个文字入口，默认不占版面
        item(key = "manage") {
            val navigator = LocalNavigator.current
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Text(
                    text = if (showAdd) {
                        stringResource(Res.string.collapse_add)
                    } else {
                        stringResource(Res.string.add_repo)
                    },
                    style = MiuixTheme.textStyles.footnote1,
                    fontWeight = FontWeight.Bold,
                    color = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.clickable { showAdd = !showAdd },
                )
                // 从星标 / 他人星标 / 星标列表 / 搜索批量导入，不用先手抄 owner/repo
                Text(
                    text = stringResource(Res.string.github_import_entry),
                    style = MiuixTheme.textStyles.footnote1,
                    fontWeight = FontWeight.Bold,
                    color = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.clickable {
                        navigator.push(com.app.market.ui.navigation.Route.GithubImport)
                    },
                )
            }
        }

        if (showAdd) {
            item(key = "add-form") {
                GithubAddForm(
                    repo = repoInput,
                    packageName = packageInput,
                    label = labelInput,
                    onRepoChange = { repoInput = it },
                    onPackageChange = { packageInput = it },
                    onLabelChange = { labelInput = it },
                    // 只有真的加进去了才收起并清空；格式不对/重复/包名读不到时留在原地，
                    // 用户改一个字就能重试，不用整段重打
                    onSave = {
                        viewModel.add(repoInput, packageInput, labelInput) { ok ->
                            if (ok) {
                                repoInput = ""
                                packageInput = ""
                                labelInput = ""
                                showAdd = false
                            }
                        }
                    },
                )
            }
        }

        // 分组筛着的时候 total 只算组内，没成员不能误报「还没添加仓库」
        if (total == 0 && state.checked && activeGroupKeys == null) {
            item {
                EmptyHint(
                    text = stringResource(Res.string.github_empty_no_repos),
                    verticalPadding = 24,
                )
            }
        } else if (total == 0 && !state.checked && !state.loading && activeGroupKeys == null) {
            item {
                EmptyHint(
                    text = stringResource(Res.string.github_empty_not_checked),
                    verticalPadding = 24,
                )
            }
        } else {
            if (visible.isEmpty()) {
                item {
                    Text(
                        text = stringResource(
                            if (scoped.isEmpty()) Res.string.github_group_empty else Res.string.empty_filtered,
                        ),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                    )
                }
            }
            items(visible, key = { it.app.key }) { item ->
                GithubUpdateCard(
                    item = item,
                    downloadState = downloadStates[item.app.packageName],
                    expanded = item.app.key in expanded,
                    menuOpen = menuFor == item.app.key,
                    picking = picking == item.app.key,
                    onToggleExpand = {
                        expanded = if (item.app.key in expanded) expanded - item.app.key else expanded + item.app.key
                    },
                    onToggleMenu = {
                        menuFor = if (menuFor == item.app.key) null else item.app.key
                    },
                    onOpenDetail = { detailKey = item.app.key },
                    onOpen = viewModel::openUrl,
                    onRemove = viewModel::remove,
                    onDownload = {
                        val apks = item.assets.filter { it.name.endsWith(".apk", true) }
                        if (apks.size > 1) {
                            // 多个 APK 让用户自己挑：直接进详情页看安装包列表
                            detailKey = item.app.key
                        } else {
                            viewModel.download(item)
                        }
                    },
                    onPick = { asset ->
                        picking = null
                        viewModel.downloadAsset(item, asset)
                    },
                    onDownloadAsset = { asset -> viewModel.downloadAsset(item, asset) },
                    onCopyAsset = viewModel::copyText,
                    onCheck = viewModel::check,
                    onIgnore = { if (item.ignored) viewModel.cancelIgnoreTag(item) else viewModel.ignoreTag(item) },
                    onTogglePrerelease = { viewModel.setPreferPrerelease(item, !item.app.preferPrerelease) },
                    onToggleActions = { viewModel.setCheckActions(item, !item.app.checkActions) },
                )
            }
        }
    }

    // 详情页：点列表任意位置进来，盖住列表；数据仍取当前 state，检测刷新后自动跟着变
    val detailItem = detailKey?.let { key -> state.items.firstOrNull { it.app.key == key } }
    if (detailItem != null) {
        GithubUpdateDetail(
            item = detailItem,
            downloadState = downloadStates[detailItem.app.packageName],
            onBack = { detailKey = null },
            onDownload = { viewModel.download(detailItem) },
            onDownloadAsset = { asset -> viewModel.downloadAsset(detailItem, asset) },
            onOpen = viewModel::openUrl,
            onRemove = {
                viewModel.remove(detailItem.app.key)
                detailKey = null
            },
            onIgnore = { if (detailItem.ignored) viewModel.cancelIgnoreTag(detailItem) else viewModel.ignoreTag(detailItem) },
            onTogglePrerelease = { viewModel.setPreferPrerelease(detailItem, !detailItem.app.preferPrerelease) },
            onToggleActions = { viewModel.setCheckActions(detailItem, !detailItem.app.checkActions) },
        )
    }
    }
}

/** 统计格：数字在上、说明在下，等宽铺满一行；同时也是筛选按钮。 */
@Composable
private fun SegmentedStatRow(
    counts: List<Pair<String, Int>>,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MiuixTheme.colorScheme.surfaceContainer, AppShapes.Card)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        counts.forEachIndexed { index, (label, value) ->
            val active = selected == index
            Column(
                modifier = Modifier
                    .weight(1f)
                    .background(
                        color = if (active) MiuixTheme.colorScheme.surface else androidx.compose.ui.graphics.Color.Transparent,
                        shape = AppShapes.Small,
                    )
                    .clickable { onSelect(index) }
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = value.toString(),
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.Bold,
                    color = when {
                        active -> MiuixTheme.colorScheme.primary
                        index == 3 && value > 0 -> MiuixTheme.colorScheme.error
                        index == 1 && value > 0 -> MiuixTheme.colorScheme.primary
                        else -> MiuixTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                )
                Text(
                    text = label,
                    style = MiuixTheme.textStyles.footnote1,
                    color = if (active) {
                        MiuixTheme.colorScheme.primary
                    } else {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    },
                    maxLines = 1,
                )
            }
        }
    }
}



@Composable
private fun GithubUpdateCard(
    item: GithubUpdate,
    downloadState: DownloadState?,
    expanded: Boolean,
    menuOpen: Boolean,
    picking: Boolean,
    onToggleExpand: () -> Unit,
    onToggleMenu: () -> Unit,
    onOpenDetail: () -> Unit,
    onPick: (com.app.market.domain.model.github.GithubAsset) -> Unit,
    onOpen: (String) -> Unit,
    onRemove: (String) -> Unit,
    onDownload: () -> Unit,
    onDownloadAsset: (com.app.market.domain.model.github.GithubAsset) -> Unit,
    onCopyAsset: (String) -> Unit,
    onCheck: () -> Unit,
    onIgnore: () -> Unit,
    onTogglePrerelease: () -> Unit,
    onToggleActions: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clickable { onOpenDetail() },
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.Card, vertical = 12.dp)) {
            // 第一行：头像 + 名称/包名 + 下载按钮 + 更多 + 展开
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .background(MiuixTheme.colorScheme.surfaceContainer, AppShapes.Small),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = item.app.label.trim().take(1).ifBlank { "?" },
                        style = MiuixTheme.textStyles.body1,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.primary,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = item.app.label.ifBlank { item.app.repo },
                        style = MiuixTheme.textStyles.body1,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                    Text(
                        text = item.app.packageName.ifBlank { "${item.app.owner}/${item.app.repo}" },
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                    )
                }
                // 有更新时直接给一个「更新」按钮（原来那个圆形上箭头像上传，还点了没反应）
                when {
                    item.hasUpdate -> PrimaryPillButton(
                        text = downloadLabel(downloadState, compact = true),
                        onClick = onDownload,
                    )
                    item.upToDate -> Icon(
                        imageVector = MiuixIcons.Ok,
                        contentDescription = stringResource(Res.string.state_up_to_date),
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.size(20.dp),
                    )
                    // 刚导入的仓库只有一行占位：这里直接给检测入口，
                    // 原来只写「尚未检测，点右上角刷新」，用户停在高亮行上找不到按钮
                    item.pending -> Text(
                        text = stringResource(Res.string.github_check_now),
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(start = 8.dp)
                            .clickable { onCheck() },
                    )
                }
                // 点击区放大到 36dp：原来就是 20dp 的图标本体，手指很难点中
                Box(
                    modifier = Modifier
                        .padding(start = 2.dp)
                        .size(36.dp)
                        .clickable(interactionSource = null, indication = null) { onToggleMenu() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = MiuixIcons.More,
                        contentDescription = stringResource(Res.string.more_options),
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            // 第二行：版本对比 + 结论，只有一句，不再堆五行说明
            Spacer(Modifier.height(6.dp))
            when {
                item.pending -> Text(
                    text = stringResource(Res.string.github_pending_check),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                item.error != null -> Text(
                    text = checkFailureText(item.error.orEmpty()),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.error,
                )
                item.tag.isEmpty() -> Text(
                    text = stringResource(Res.string.no_release_yet),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                else -> {
                    Text(
                        text = buildString {
                            append(
                                if (item.installedVersion.isBlank()) {
                                    stringResource(Res.string.github_not_installed)
                                } else {
                                    stringResource(Res.string.github_local_version, item.installedVersion)
                                },
                            )
                            append(stringResource(Res.string.github_latest_version, item.tag))
                        },
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = when {
                            item.hasUpdate -> stringResource(Res.string.state_update_available)
                            item.upToDate -> stringResource(Res.string.state_up_to_date)
                            else -> stringResource(Res.string.state_version_unknown)
                        } + buildString {
                            if (item.publishedAt.isNotEmpty()) append(" · ${item.publishedAt}")
                            if (item.prerelease) append(stringResource(Res.string.suffix_prerelease))
                            if (item.ignored) append(stringResource(Res.string.suffix_ignored))
                        },
                        style = MiuixTheme.textStyles.footnote1,
                        color = if (item.hasUpdate) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }

            // 更多：高频动作只放三个，其余收进展开区
            if (menuOpen) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    if (item.hasRelease) {
                        Text(
                            text = if (item.ignored) {
                                stringResource(Res.string.unignore)
                            } else {
                                stringResource(Res.string.ignore_version)
                            },
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.clickable { onIgnore() },
                        )
                    }
                    if (item.releaseUrl.isNotEmpty()) {
                        Text(
                            text = stringResource(Res.string.open_release),
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.primary,
                            modifier = Modifier.clickable { onOpen(item.releaseUrl) },
                        )
                    }
                    Text(
                        text = stringResource(Res.string.remove_tracking),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.error,
                        modifier = Modifier.clickable { onRemove(item.app.key) },
                    )
                }
            }

            if (expanded) {
                if (item.hasRelease) {
                    Text(
                        text = stringResource(Res.string.github_assets_count, item.assets.size),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
                    )
                    if (item.assets.isEmpty()) {
                        Text(
                            text = stringResource(Res.string.no_assets),
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    if (picking) {
                        Text(
                            text = stringResource(Res.string.pick_apk),
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        item.assets.filter { it.name.endsWith(".apk", true) }.forEach { asset ->
                            AssetRow(asset = asset, onDownload = { onPick(asset) }, onOpen = onOpen)
                        }
                    } else {
                        item.assets.forEach { asset ->
                            AssetRow(
                                asset = asset,
                                onDownload = { onDownloadAsset(asset) },
                                onOpen = onOpen,
                                onCopy = onCopyAsset,
                            )
                        }
                    }
                    Text(
                        text = downloadLabel(downloadState),
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 8.dp).clickable { onDownload() },
                    )
                }
                if (item.notes.isNotEmpty()) {
                    Text(
                        text = stringResource(Res.string.changelog),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                    )
                    MarkdownText(
                        text = item.notes,
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    Text(
                        text = if (item.app.preferPrerelease) {
                            stringResource(Res.string.prerelease_on)
                        } else {
                            stringResource(Res.string.prerelease_off)
                        },
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.clickable { onTogglePrerelease() },
                    )
                    Text(
                        text = if (item.app.checkActions) {
                            stringResource(Res.string.actions_on)
                        } else {
                            stringResource(Res.string.actions_off)
                        },
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.clickable { onToggleActions() },
                    )
                    if (item.app.checkActions && item.runId > 0L) {
                        Text(
                            text = stringResource(Res.string.view_build, item.runId.toString()),
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.primary,
                            modifier = Modifier.clickable { if (item.runUrl.isNotEmpty()) onOpen(item.runUrl) },
                        )
                    }
                }
            }
        }
    }
}

/** 设置 · Fork 段：GitHub 令牌（Fork 跟进与后续 GitHub 搜索共用）。 */
@Composable
fun GithubTokenPreference(viewModel: GithubForkViewModel) {
    val saved by viewModel.token.collectAsStateWithLifecycle()
    val draft by viewModel.tokenDraft.collectAsStateWithLifecycle()
    val message by viewModel.tokenMessage.collectAsStateWithLifecycle()
    val forkState by viewModel.uiState.collectAsStateWithLifecycle()
    // 清掉就要回 GitHub 重新生成/再粘一遍，属于不可撤销动作，先问一句
    var confirmingClearToken by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text = stringResource(Res.string.github_token), style = MiuixTheme.textStyles.body1)
        Text(
            text = if (saved.isBlank()) {
                stringResource(Res.string.github_token_unset)
            } else {
                stringResource(
                    Res.string.github_token_saved,
                    saved.take(4),
                    saved.takeLast(4),
                )
            },
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        TextField(
            value = draft,
            onValueChange = viewModel::editTokenDraft,
            label = stringResource(Res.string.github_token_hint),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            AppCompactButton(text = stringResource(Res.string.save), onClick = { viewModel.saveToken(draft) })
            AppQuietButton(text = stringResource(Res.string.clear), onClick = { confirmingClearToken = true })
        }
        // 这里只反映「令牌本身」的状态。以前把 Fork 列表刷新的 error 也贴过来，
        // 一次网络超时就会在这张卡上显示成「令牌有问题」，让人以为要重新填 token。
        // Fork 检测失败在 Fork 页自己有错误行，不必在这重复。
        val hint = when {
            message != null -> message!!
            forkState.loading -> stringResource(Res.string.token_verifying)
            saved.isNotBlank() && forkState.forks.isNotEmpty() ->
                stringResource(Res.string.token_verified, forkState.forks.size)
            else -> null
        }
        if (hint != null) {
            Text(
                text = hint,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.primary,
            )
        }
    }
    WindowDialog(
        show = confirmingClearToken,
        title = stringResource(Res.string.github_token_clear_confirm),
        onDismissRequest = { confirmingClearToken = false },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(modifier = Modifier.fillMaxWidth()) {
                AppTextButton(
                    modifier = Modifier.weight(1f),
                    text = stringResource(Res.string.cancel),
                    onClick = { confirmingClearToken = false },
                )
                Spacer(Modifier.width(16.dp))
                AppTextButton(
                    modifier = Modifier.weight(1f),
                    text = stringResource(Res.string.confirm),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = {
                        confirmingClearToken = false
                        viewModel.clearToken()
                    },
                )
            }
        }
    }
}

/**
 * 版本追踪总览卡：标题 + 状态、四段统计（同时是筛选）、可更新时的「全部更新」、错误行。
 *
 * 从 [GithubUpdatesPane] 里摘出来：那段 80 行把统计口径、筛选回调和下载全部塞在 LazyColumn 的
 * item 里，改一行都要滚动半个屏幕。
 */
@Composable
private fun GithubSummaryCard(
    loading: Boolean,
    lastCheckedAt: Long,
    progressDone: Int,
    progressTotal: Int,
    total: Int,
    updating: Int,
    latest: Int,
    failed: Int,
    filter: Int,
    message: String?,
    onFilter: (Int) -> Unit,
    onDownloadAll: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.Card, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(Res.string.version_tracking),
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = relativeCheckedAt(lastCheckedAt),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = when {
                        !loading -> stringResource(Res.string.status_idle)
                        progressTotal > 0 -> "$progressDone/$progressTotal"
                        else -> stringResource(Res.string.status_checking)
                    },
                    style = MiuixTheme.textStyles.footnote1,
                    color = if (loading) {
                        MiuixTheme.colorScheme.primary
                    } else {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    },
                )
            }
            // 数量与筛选合并成同一组：点哪一段就按哪一段筛，不再上下各铺一遍
            SegmentedStatRow(
                counts = listOf(
                    stringResource(Res.string.filter_all) to total,
                    stringResource(Res.string.filter_updating) to updating,
                    stringResource(Res.string.filter_latest) to latest,
                    stringResource(Res.string.filter_failed) to failed,
                ),
                selected = filter,
                onSelect = onFilter,
            )
            if (updating > 0 && !loading) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(Res.string.updates_available_count, updating),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = stringResource(Res.string.update_all),
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier
                            .clickable { onDownloadAll() }
                            .padding(vertical = 2.dp, horizontal = 4.dp),
                    )
                }
            }
            message?.let { message ->
                ErrorLine(text = message)
            }
        }
    }
}

/**
 * 「添加仓库」表单：owner/repo、包名、显示名三个输入 + 保存并检查。
 */
@Composable
private fun GithubAddForm(
    repo: String,
    packageName: String,
    label: String,
    onRepoChange: (String) -> Unit,
    onPackageChange: (String) -> Unit,
    onLabelChange: (String) -> Unit,
    onSave: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextField(
                value = repo,
                onValueChange = onRepoChange,
                label = stringResource(Res.string.repo_field_hint),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            TextField(
                value = packageName,
                onValueChange = onPackageChange,
                label = stringResource(Res.string.package_field_hint),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            TextField(
                value = label,
                onValueChange = onLabelChange,
                label = stringResource(Res.string.label_field_hint),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = stringResource(Res.string.save_and_check),
                fontWeight = FontWeight.Bold,
                color = MiuixTheme.colorScheme.primary,
                modifier = Modifier
                    .clickable(onClick = onSave)
                    .padding(vertical = 6.dp),
            )
        }
    }
}
