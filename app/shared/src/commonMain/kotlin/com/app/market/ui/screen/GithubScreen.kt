package com.app.market.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.market.domain.model.download.DownloadPhase
import com.app.market.domain.model.download.DownloadState
import com.app.market.domain.model.github.GithubFork
import com.app.market.ui.component.MarkdownText
import com.app.market.viewmodel.GithubDiscoverViewModel
import org.koin.compose.viewmodel.koinViewModel
import com.app.market.domain.model.github.GithubUpdate
import com.app.market.domain.model.market.MarketAppInfo
import com.app.market.ui.component.MainTabScaffold
import com.app.market.ui.component.PageVerticalPadding
import com.app.market.ui.component.SectionTitle
import com.app.market.viewmodel.GithubForkViewModel
import com.app.market.viewmodel.GithubUpdatesViewModel
import com.app.market.viewmodel.UpdatesViewModel
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Clear
import top.yukonga.miuix.kmp.icon.extended.ExpandLess
import top.yukonga.miuix.kmp.icon.extended.ExpandMore
import top.yukonga.miuix.kmp.icon.extended.More
import top.yukonga.miuix.kmp.icon.extended.Ok
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.icon.extended.Update
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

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
    var tab by remember { mutableIntStateOf(0) }
    val updatesState by updatesViewModel.uiState.collectAsStateWithLifecycle()
    val githubState by githubViewModel.uiState.collectAsStateWithLifecycle()
    val forkState by forkViewModel.uiState.collectAsStateWithLifecycle()
    val autoRefresh by githubViewModel.autoRefreshOnOpen.collectAsStateWithLifecycle()

    // 设置里开了「进入页面自动刷新」才会联网检查；默认只显示上次缓存的结果。
    LaunchedEffect(tab, autoRefresh) {
        if (!autoRefresh) return@LaunchedEffect
        when (tab) {
            1 -> {
                githubViewModel.check()
                forkViewModel.refresh()
            }
            2 -> forkViewModel.refresh()
        }
    }

    MainTabScaffold(
        title = "软件",
        actions = {
            when (tab) {
                0 -> {
                    val busy = updatesState.loading
                    Text(
                        text = if (busy) "检查中…" else "检查更新",
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier
                            .clickable(interactionSource = null, indication = null) { updatesViewModel.runCheck() }
                            .padding(horizontal = 12.dp),
                    )
                }
                1 -> Text(
                    text = if (githubState.loading) "检查中…" else "刷新",
                    fontWeight = FontWeight.Bold,
                    color = MiuixTheme.colorScheme.primary,
                    modifier = Modifier
                        .clickable(interactionSource = null, indication = null) { githubViewModel.check() }
                        .padding(horizontal = 12.dp),
                )
                else -> {
                    // 一个图标同时刷新「GitHub 软件更新」和「Fork 跟进」，替代原来两个页签各自的文字按钮
                    val busy = githubState.loading || forkState.loading
                    IconButton(
                        onClick = {
                            if (!busy) {
                                githubViewModel.check()
                                forkViewModel.refresh()
                            }
                        },
                    ) {
                        Icon(
                            imageVector = MiuixIcons.Refresh,
                            contentDescription = "刷新 GitHub 软件更新与 Fork 跟进",
                            tint = if (busy) {
                                MiuixTheme.colorScheme.onSurfaceVariantSummary
                            } else {
                                MiuixTheme.colorScheme.primary
                            },
                        )
                    }
                }
            }
        },
    ) { topPadding, backdropModifier, scrollBehavior ->
        Column(Modifier.fillMaxSize().then(backdropModifier)) {
            SubTabRow(
                labels = listOf("应用更新", "GitHub 软件更新", "Fork 跟进"),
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
                        onRefresh = {
                            githubViewModel.check()
                            forkViewModel.refresh()
                        },
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        GithubUpdatesPane(githubViewModel, bottomPadding, scrollBehavior)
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
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { index, label ->
            val active = selected == index
            Box(
                modifier = Modifier
                    .background(
                        color = if (active) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(50),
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
    bottomPadding: Dp,
    scrollBehavior: ScrollBehavior,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val downloadStates by viewModel.downloadStates.collectAsStateWithLifecycle()
    val lastCheckedAt by viewModel.lastCheckedAt.collectAsStateWithLifecycle()
    var showAdd by remember { mutableStateOf(false) }
    var repoInput by remember { mutableStateOf("") }
    var packageInput by remember { mutableStateOf("") }
    var labelInput by remember { mutableStateOf("") }
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val keyword by viewModel.keyword.collectAsStateWithLifecycle()
    var expanded by remember { mutableStateOf<Set<String>>(emptySet()) }
    var menuFor by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf<String?>(null) }
    /** 打开的是哪个仓库的详情页（存 key，数据变化后仍能取到最新一条） */
    var detailKey by remember { mutableStateOf<String?>(null) }

    val total = state.items.size
    val updating = state.items.count { it.hasUpdate }
    val latest = state.items.count { it.upToDate }
    val failed = state.items.count { it.error != null }
    val visible = state.items.filter { item ->
        val byFilter = when (filter) {
            1 -> item.hasUpdate
            2 -> item.upToDate
            3 -> item.error != null
            else -> true
        }
        val key = keyword.trim()
        byFilter && (key.isEmpty() || item.app.label.contains(key, true) ||
            item.app.packageName.contains(key, true) ||
            "${item.app.owner}/${item.app.repo}".contains(key, true))
    }

    Box(Modifier.fillMaxSize()) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().scrollEndHaptic().overScrollVertical()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        contentPadding = PaddingValues(top = 8.dp, bottom = bottomPadding + PageVerticalPadding),
    ) {
        // 版本追踪总览：标题 + 状态、四项统计、分段筛选，不再铺一排按钮
        item(key = "summary") {
            Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "版本追踪",
                            style = MiuixTheme.textStyles.body1,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = relativeTime(lastCheckedAt),
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = when {
                                !state.loading -> "空闲"
                                state.progressTotal > 0 -> "${state.progressDone}/${state.progressTotal}"
                                else -> "检查中"
                            },
                            style = MiuixTheme.textStyles.footnote1,
                            color = if (state.loading) {
                                MiuixTheme.colorScheme.primary
                            } else {
                                MiuixTheme.colorScheme.onSurfaceVariantSummary
                            },
                        )
                    }
                    // 数量与筛选合并成同一组：点哪一段就按哪一段筛，不再上下各铺一遍
                    SegmentedStatRow(
                        counts = listOf(
                            "全部" to total,
                            "有更新" to updating,
                            "已最新" to latest,
                            "失败" to failed,
                        ),
                        selected = filter,
                        onSelect = { viewModel.setFilter(it) },
                    )
                    if (updating > 0 && !state.loading) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "$updating 个可更新",
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "全部更新",
                                style = MiuixTheme.textStyles.footnote1,
                                fontWeight = FontWeight.Bold,
                                color = MiuixTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clickable { viewModel.downloadAll() }
                                    .padding(vertical = 2.dp, horizontal = 4.dp),
                            )
                        }
                    }
                    state.message?.let { message ->
                        Text(
                            text = message,
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.error,
                        )
                    }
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
                    label = "搜索名称、包名或仓库",
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                if (keyword.isNotEmpty()) {
                    Text(
                        text = "清空",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 12.dp).clickable { viewModel.setKeyword("") },
                    )
                }
            }
        }

        // 低频操作收进两个文字入口，默认不占版面
        item(key = "manage") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Text(
                    text = if (showAdd) "收起添加" else "添加仓库",
                    style = MiuixTheme.textStyles.footnote1,
                    fontWeight = FontWeight.Bold,
                    color = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.clickable { showAdd = !showAdd },
                )
            }
        }

        if (showAdd) {
            item(key = "add-form") {
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TextField(
                            value = repoInput,
                            onValueChange = { repoInput = it },
                            label = "仓库（owner/repo 或链接）",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        TextField(
                            value = packageInput,
                            onValueChange = { packageInput = it },
                            label = "已安装包名",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        TextField(
                            value = labelInput,
                            onValueChange = { labelInput = it },
                            label = "显示名称（可空）",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            text = "保存并检查",
                            fontWeight = FontWeight.Bold,
                            color = MiuixTheme.colorScheme.primary,
                            modifier = Modifier
                                .clickable {
                                    viewModel.add(repoInput, packageInput, labelInput)
                                    repoInput = ""
                                    packageInput = ""
                                    labelInput = ""
                                    showAdd = false
                                }
                                .padding(vertical = 6.dp),
                        )
                    }
                }
            }
        }

        if (total == 0 && state.checked) {
            item {
                Text(
                    text = "还没有跟踪任何仓库。添加后这里会列出各仓库最新 Release。",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                )
            }
        } else if (total == 0 && !state.checked && !state.loading) {
            item {
                Text(
                    text = "下拉刷新或点右上角刷新，检查一次更新。",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                )
            }
        } else {
            if (visible.isEmpty()) {
                item {
                    Text(
                        text = "当前筛选下没有条目。",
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
                    onIgnore = { viewModel.ignoreTag(item) },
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
            onIgnore = { viewModel.ignoreTag(detailItem) },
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
            .background(MiuixTheme.colorScheme.surfaceContainer, RoundedCornerShape(14.dp))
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
                        shape = RoundedCornerShape(12.dp),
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

private fun updatePillLabel(state: DownloadState?): String = when {
    state == null -> "更新"
    state.phase == DownloadPhase.DOWNLOADING -> "${state.progress ?: 0}%"
    state.phase == DownloadPhase.PAUSED -> "已暂停"
    state.phase == DownloadPhase.QUEUED -> "排队中"
    state.phase == DownloadPhase.INSTALLING -> "安装中"
    state.phase == DownloadPhase.DOWNLOADED -> "安装"
    state.phase == DownloadPhase.FAILED -> "重试"
    else -> "更新"
}

/** 主色小胶囊按钮：列表里一眼能看出是「点我下载/更新」 */
@Composable
private fun PrimaryPill(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .background(MiuixTheme.colorScheme.primary, RoundedCornerShape(50))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 5.dp),
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = FontWeight.Bold,
            color = MiuixTheme.colorScheme.onPrimary,
            maxLines = 1,
        )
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
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
            // 第一行：头像 + 名称/包名 + 下载按钮 + 更多 + 展开
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .background(MiuixTheme.colorScheme.surfaceContainer, RoundedCornerShape(10.dp)),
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
                    item.hasUpdate -> PrimaryPill(
                        text = updatePillLabel(downloadState),
                        onClick = onDownload,
                    )
                    item.upToDate -> Icon(
                        imageVector = MiuixIcons.Ok,
                        contentDescription = "已是最新",
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Icon(
                    imageVector = MiuixIcons.More,
                    contentDescription = "更多操作",
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(start = 10.dp).size(20.dp).clickable { onToggleMenu() },
                )
            }

            // 第二行：版本对比 + 结论，只有一句，不再堆五行说明
            Spacer(Modifier.height(6.dp))
            when {
                item.error != null -> Text(
                    text = item.error.orEmpty(),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.error,
                )
                item.tag.isEmpty() -> Text(
                    text = "该仓库还没有发布 Release",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                else -> {
                    Text(
                        text = buildString {
                            append(if (item.installedVersion.isBlank()) "未安装" else "本地 ${item.installedVersion}")
                            append(" · 最新 ${item.tag}")
                        },
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = when {
                            item.hasUpdate -> "可更新"
                            item.upToDate -> "已是本地最新"
                            else -> "本机版本未知"
                        } + buildString {
                            if (item.publishedAt.isNotEmpty()) append(" · ${item.publishedAt}")
                            if (item.prerelease) append(" · 预发布")
                            if (item.ignored) append(" · 已忽略此版本")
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
                            text = "忽略此版本",
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.clickable { onIgnore() },
                        )
                    }
                    if (item.releaseUrl.isNotEmpty()) {
                        Text(
                            text = "打开 Release",
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.primary,
                            modifier = Modifier.clickable { onOpen(item.releaseUrl) },
                        )
                    }
                    Text(
                        text = "移除跟踪",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.error,
                        modifier = Modifier.clickable { onRemove(item.app.key) },
                    )
                }
            }

            if (expanded) {
                if (item.hasRelease) {
                    Text(
                        text = "安装包 · ${item.assets.size} 个文件",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
                    )
                    if (item.assets.isEmpty()) {
                        Text(
                            text = "这个 Release 没有上传文件",
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    if (picking) {
                        Text(
                            text = "选择要安装的 APK",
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
                        text = "更新内容",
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
                        text = if (item.app.preferPrerelease) "预发布：开" else "预发布：关",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.clickable { onTogglePrerelease() },
                    )
                    Text(
                        text = if (item.app.checkActions) "构建跟踪：开" else "构建跟踪：关",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.clickable { onToggleActions() },
                    )
                    if (item.app.checkActions && item.runId > 0L) {
                        Text(
                            text = "查看构建 #${item.runId}",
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
    Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text = "GitHub 令牌", style = MiuixTheme.textStyles.body1)
        Text(
            text = if (saved.isBlank()) {
                "未设置。Fork 跟进需要一个至少有 repo 权限的令牌，只存在本机。"
            } else {
                "已保存（${saved.take(4)}…${saved.takeLast(4)}）。要更换就直接粘贴新的再保存。"
            },
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        TextField(
            value = draft,
            onValueChange = viewModel::editTokenDraft,
            label = "粘贴令牌（ghp_ 或 github_pat_ 开头）",
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "保存",
                fontWeight = FontWeight.Bold,
                color = MiuixTheme.colorScheme.primary,
                modifier = Modifier.clickable { viewModel.saveToken(draft) }.padding(vertical = 6.dp),
            )
            Text(
                text = "清除",
                fontWeight = FontWeight.Bold,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.clickable { viewModel.clearToken() }.padding(vertical = 6.dp),
            )
        }
        val hint = when {
            message != null -> message!!
            forkState.error != null -> forkState.error!!
            forkState.loading -> "正在用令牌请求 GitHub…"
            saved.isNotBlank() && forkState.forks.isNotEmpty() -> "校验通过，已读到 ${forkState.forks.size} 个 fork"
            else -> null
        }
        if (hint != null) {
            Text(
                text = hint,
                style = MiuixTheme.textStyles.footnote1,
                color = if (forkState.error != null) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.primary,
            )
        }
    }
}

/** 「3 分钟前 / 7 小时前 / 2 天前」；从没检查过就说还没检查。 */
private fun relativeTime(atMillis: Long): String {
    if (atMillis <= 0L) return "还没检查过"
    val diff = (Clock.System.now().toEpochMilliseconds() - atMillis).coerceAtLeast(0L)
    val minutes = diff / 60_000
    return when {
        minutes < 1 -> "刚刚检查"
        minutes < 60 -> "${minutes} 分钟前检查"
        minutes < 60 * 24 -> "${minutes / 60} 小时前检查"
        else -> "${minutes / (60 * 24)} 天前检查"
    }
}


