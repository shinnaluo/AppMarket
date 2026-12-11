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
    var showSettings by remember { mutableStateOf(false) }
    var repoInput by remember { mutableStateOf("") }
    var packageInput by remember { mutableStateOf("") }
    var labelInput by remember { mutableStateOf("") }
    var filter by remember { mutableIntStateOf(0) }
    var keyword by remember { mutableStateOf("") }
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
                            text = if (state.loading) "检查中" else "空闲",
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
                        onSelect = { filter = it },
                    )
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
                    onValueChange = { keyword = it },
                    label = "搜索名称、包名或仓库",
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                if (keyword.isNotEmpty()) {
                    Text(
                        text = "清空",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 12.dp).clickable { keyword = "" },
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
                Text(
                    text = if (showSettings) "收起设置" else "下载与检查设置",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.clickable { showSettings = !showSettings },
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

        if (showSettings) {
            item(key = "settings") {
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        val wifiOnly by viewModel.wifiOnly.collectAsStateWithLifecycle()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "仅 Wi-Fi 下载",
                                style = MiuixTheme.textStyles.footnote1,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = if (wifiOnly) "已开启" else "关闭",
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.primary,
                                modifier = Modifier.clickable { viewModel.setWifiOnly(!wifiOnly) },
                            )
                        }
                        val mirror by viewModel.mirrorPrefix.collectAsStateWithLifecycle()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "下载加速",
                                style = MiuixTheme.textStyles.footnote1,
                                modifier = Modifier.weight(1f),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                com.app.market.domain.model.github.GithubMirror.proxies.forEach { (prefix, label) ->
                                    FilterChip(
                                        text = label,
                                        active = mirror == prefix,
                                        onClick = { viewModel.setMirror(prefix) },
                                    )
                                }
                            }
                        }
                        if (viewModel.backgroundCheckSupported) {
                            val interval by viewModel.checkIntervalHours.collectAsStateWithLifecycle()
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "后台检查",
                                    style = MiuixTheme.textStyles.footnote1,
                                    modifier = Modifier.weight(1f),
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(0 to "关闭", 6 to "6 小时", 12 to "12 小时", 24 to "24 小时").forEach { (hours, label) ->
                                        FilterChip(
                                            text = label,
                                            active = interval == hours,
                                            onClick = { viewModel.setCheckInterval(hours) },
                                        )
                                    }
                                }
                            }
                        }
                        val rate by viewModel.rate.collectAsStateWithLifecycle()
                        Text(
                            text = rate?.let { "GitHub 额度 ${it.remaining}/${it.limit}" } ?: "GitHub 额度：点我查询",
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.clickable { viewModel.refreshRate() },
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

/** 单个跟踪项的详情页：版本对比、安装包、更新内容、开关与低频操作都放这里，列表只留结论。 */
@Composable
private fun GithubUpdateDetail(
    item: GithubUpdate,
    downloadState: DownloadState?,
    onBack: () -> Unit,
    onDownload: () -> Unit,
    onDownloadAsset: (com.app.market.domain.model.github.GithubAsset) -> Unit,
    onOpen: (String) -> Unit,
    onRemove: () -> Unit,
    onIgnore: () -> Unit,
    onTogglePrerelease: () -> Unit,
    onToggleActions: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MiuixTheme.colorScheme.surface),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "‹ 返回",
                style = MiuixTheme.textStyles.body1,
                color = MiuixTheme.colorScheme.primary,
                modifier = Modifier.clickable { onBack() },
            )
            Spacer(Modifier.width(14.dp))
            Text(
                text = "应用详情",
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
            item(key = "head") {
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .background(MiuixTheme.colorScheme.surfaceContainer, RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = item.app.label.trim().take(1).ifBlank { "?" },
                                    style = MiuixTheme.textStyles.title3,
                                    fontWeight = FontWeight.Bold,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = item.app.label.ifBlank { item.app.repo },
                                    style = MiuixTheme.textStyles.title4,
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
                        }
                        Text(
                            text = "仓库 ${item.app.owner}/${item.app.repo}",
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.clickable { onOpen(item.app.repoUrl) },
                        )
                        Text(
                            text = buildString {
                                append(if (item.installedVersion.isBlank()) "本机未安装" else "本地 ${item.installedVersion}")
                                if (item.tag.isNotEmpty()) append(" · 最新 ${item.tag}")
                            },
                            style = MiuixTheme.textStyles.body2,
                        )
                        Text(
                            text = when {
                                item.error != null -> item.error.orEmpty()
                                item.tag.isEmpty() -> "该仓库还没有发布 Release"
                                item.hasUpdate -> "可更新" + if (item.publishedAt.isNotEmpty()) " · ${item.publishedAt}" else ""
                                item.upToDate -> "已是本地最新" + if (item.publishedAt.isNotEmpty()) " · ${item.publishedAt}" else ""
                                else -> "本机版本未知"
                            },
                            style = MiuixTheme.textStyles.footnote1,
                            color = when {
                                item.error != null -> MiuixTheme.colorScheme.error
                                item.hasUpdate -> MiuixTheme.colorScheme.primary
                                else -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                            },
                        )
                        if (item.remotePackage.isNotEmpty()) {
                            Text(
                                text = "远端包名 ${item.remotePackage} · versionCode ${item.remoteVersionCode}",
                                style = MiuixTheme.textStyles.footnote1,
                                color = if (item.packageMismatch) {
                                    MiuixTheme.colorScheme.error
                                } else {
                                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                                },
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                                .background(
                                    if (item.hasRelease) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.surfaceContainer,
                                    RoundedCornerShape(14.dp),
                                )
                                .clickable(enabled = item.hasRelease) { onDownload() }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (item.hasRelease) downloadLabel(downloadState) else "暂无安装包",
                                fontWeight = FontWeight.Bold,
                                color = if (item.hasRelease) {
                                    MiuixTheme.colorScheme.onPrimary
                                } else {
                                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                                },
                            )
                        }
                    }
                }
            }

            if (item.assets.isNotEmpty()) {
                item(key = "assets-title") {
                    SectionTitle(text = "安装包 · ${item.assets.size} 个文件")
                }
                items(item.assets, key = { "asset-${it.name}-${it.url}" }) { asset ->
                    AssetRow(
                        asset = asset,
                        onDownload = { onDownloadAsset(asset) },
                        onOpen = onOpen,
                    )
                }
            }

            if (item.notes.isNotEmpty()) {
                item(key = "notes-title") { SectionTitle(text = "更新内容") }
                item(key = "notes") {
                    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp)) {
                            MarkdownText(
                                text = item.notes,
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            }

            item(key = "actions") {
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        DetailActionRow(
                            title = if (item.app.preferPrerelease) "预发布：开" else "预发布：关",
                            color = MiuixTheme.colorScheme.onSurface,
                            onClick = onTogglePrerelease,
                        )
                        DetailActionRow(
                            title = if (item.app.checkActions) "构建跟踪：开" else "构建跟踪：关",
                            color = MiuixTheme.colorScheme.onSurface,
                            onClick = onToggleActions,
                        )
                        if (item.hasRelease) {
                            DetailActionRow(
                                title = "忽略 ${item.tag}",
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                onClick = onIgnore,
                            )
                        }
                        if (item.releaseUrl.isNotEmpty()) {
                            DetailActionRow(
                                title = "打开 Release 页面",
                                color = MiuixTheme.colorScheme.primary,
                                onClick = { onOpen(item.releaseUrl) },
                            )
                        }
                        DetailActionRow(
                            title = "移除跟踪",
                            color = MiuixTheme.colorScheme.error,
                            onClick = onRemove,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailActionRow(
    title: String,
    color: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    Text(
        text = title,
        style = MiuixTheme.textStyles.body2,
        color = color,
        modifier = Modifier.fillMaxWidth().clickable { onClick() },
    )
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

/** 分段筛选：整条一个浅底，选中段落换白底加粗。 */
@Composable
private fun SegmentedRow(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MiuixTheme.colorScheme.surfaceContainer, RoundedCornerShape(50))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        labels.forEachIndexed { index, label ->
            val active = selected == index
            Box(
                modifier = Modifier
                    .weight(1f)
                    .background(
                        color = if (active) MiuixTheme.colorScheme.surface else androidx.compose.ui.graphics.Color.Transparent,
                        shape = RoundedCornerShape(50),
                    )
                    .clickable { onSelect(index) }
                    .padding(vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MiuixTheme.textStyles.footnote1,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                    color = if (active) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }
}

@Composable
private fun FilterChip(text: String, active: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .background(
                color = if (active) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(50),
            )
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 5.dp),
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
            color = if (active) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun GithubForkPane(
    viewModel: GithubForkViewModel,
    bottomPadding: Dp,
    scrollBehavior: ScrollBehavior,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val savedToken by viewModel.token.collectAsStateWithLifecycle()
    val actionMessage by viewModel.actionMessage.collectAsStateWithLifecycle()
    val forwarding by viewModel.forwarding.collectAsStateWithLifecycle()
    val packing by viewModel.packing.collectAsStateWithLifecycle()
    var filter by remember { mutableIntStateOf(0) }
    var keyword by remember { mutableStateOf("") }

    val fastForwardable = state.forks.count { it.canFastForward }
    val identical = state.forks.count { it.error == null && !it.canFastForward && it.behindBy == 0 && it.aheadBy == 0 }
    val failed = state.forks.count { it.error != null }
    val filters = listOf(
        "全部" to state.forks.size,
        "可快进" to fastForwardable,
        "已一致" to identical,
        "失败" to failed,
    )
    val visible = state.forks.filter { fork ->
        val byFilter = when (filter) {
            1 -> fork.canFastForward
            2 -> fork.error == null && !fork.canFastForward && fork.behindBy == 0 && fork.aheadBy == 0
            3 -> fork.error != null
            else -> true
        }
        val key = keyword.trim()
        byFilter && (key.isEmpty() ||
            "${fork.owner}/${fork.repo}".contains(key, true) ||
            "${fork.parentOwner}/${fork.parentRepo}".contains(key, true))
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().scrollEndHaptic().overScrollVertical()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        contentPadding = PaddingValues(top = 8.dp, bottom = bottomPadding + PageVerticalPadding),
    ) {
        if (savedToken.isBlank()) {
            item {
                Text(
                    text = "还没填 GitHub 令牌，去「设置 · Fork」里填一次即可。",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                )
            }
        }

        state.error?.let { message ->
            item {
                Text(
                    text = message,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                )
            }
        }

        if (state.forks.isNotEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Fork 跟进",
                            style = MiuixTheme.textStyles.body1,
                            fontWeight = FontWeight.Bold,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            filters.forEachIndexed { index, (label, count) ->
                                FilterChip(
                                    text = if (count > 0) "$label $count" else label,
                                    active = filter == index,
                                    onClick = { filter = index },
                                )
                            }
                        }
                        TextField(
                            value = keyword,
                            onValueChange = { keyword = it },
                            label = "搜索 fork 或上游仓库名",
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (fastForwardable > 0) {
                            Text(
                                text = "一键快进 $fastForwardable 个",
                                fontWeight = FontWeight.Bold,
                                color = MiuixTheme.colorScheme.primary,
                                modifier = Modifier.clickable { viewModel.fastForwardAll() }.padding(vertical = 4.dp),
                            )
                        }
                        actionMessage?.let {
                            Text(
                                text = it,
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
            item { SectionTitle(text = "Fork 的仓库") }
            items(visible, key = { "${it.owner}/${it.repo}" }) { fork ->
                val id = "${fork.owner}/${fork.repo}"
                GithubForkCard(
                    fork = fork,
                    busy = id in forwarding,
                    packing = id in packing,
                    onOpen = viewModel::openUrl,
                    onPackage = { viewModel.triggerPackage(fork) },
                    onFastForward = { viewModel.fastForward(fork) },
                )
            }
        } else if (!state.checked && state.error == null && savedToken.isNotBlank() && !state.loading) {
            item {
                Text(
                    text = "下拉刷新或点右上角刷新，对比一次 fork 与上游。",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                )
            }
        } else if (state.checked && state.error == null) {
            item {
                Text(
                    text = "没有找到 fork 仓库。",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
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

private fun downloadLabel(state: DownloadState?): String = when {
    state == null -> "下载并安装"
    state.phase == DownloadPhase.DOWNLOADING -> "下载中 ${state.progress ?: 0}%"
    state.phase == DownloadPhase.PAUSED -> "已暂停 · 点我继续"
    state.phase == DownloadPhase.QUEUED -> "等待下载"
    state.phase == DownloadPhase.INSTALLING -> "安装中…"
    state.phase == DownloadPhase.DOWNLOADED -> "已下载 · 点我安装"
    state.phase == DownloadPhase.FAILED -> "下载失败 · 重试"
    else -> "下载并安装"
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

@Composable
private fun AssetRow(
    asset: com.app.market.domain.model.github.GithubAsset,
    onDownload: () -> Unit,
    onOpen: (String) -> Unit,
    onCopy: ((String) -> Unit)? = null,
) {
    val isApk = asset.name.endsWith(".apk", ignoreCase = true)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .background(MiuixTheme.colorScheme.surfaceContainer, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = asset.name,
                style = MiuixTheme.textStyles.footnote1,
                maxLines = 1,
            )
            Text(
                text = formatSize(asset.size),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        if (onCopy != null) {
            Text(
                text = "复制",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(start = 10.dp).clickable { onCopy(asset.url) },
            )
        }
        Text(
            text = if (isApk) "下载" else "打开",
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = FontWeight.Bold,
            color = MiuixTheme.colorScheme.primary,
            modifier = Modifier
                .padding(start = 12.dp)
                .clickable { if (isApk) onDownload() else onOpen(asset.url) },
        )
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes <= 0L -> ""
    bytes >= 1024 * 1024 -> "${bytes / (1024 * 1024)}.${(bytes % (1024 * 1024)) * 10 / (1024 * 1024)} MB"
    bytes >= 1024 -> "${bytes / 1024} KB"
    else -> "$bytes B"
}

@Composable
private fun GithubForkCard(
    fork: GithubFork,
    busy: Boolean,
    packing: Boolean,
    onOpen: (String) -> Unit,
    onPackage: () -> Unit,
    onFastForward: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = "${fork.owner}/${fork.repo}", style = MiuixTheme.textStyles.body1, fontWeight = FontWeight.Bold)
            Text(
                text = "上游 ${fork.parentOwner}/${fork.parentRepo} · ${fork.parentBranch}",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Text(
                text = when {
                    fork.error != null -> fork.error.orEmpty()
                    fork.canFastForward -> "落后上游 ${fork.behindBy} 个提交 · 可快进"
                    fork.behindBy > 0 && fork.aheadBy > 0 ->
                        "落后 ${fork.behindBy} · 领先 ${fork.aheadBy} 个提交，需要手动处理"
                    fork.behindBy > 0 -> "落后上游 ${fork.behindBy} 个提交"
                    fork.aheadBy > 0 -> "领先上游 ${fork.aheadBy} 个提交"
                    else -> "与上游一致"
                },
                style = MiuixTheme.textStyles.body2,
                color = when {
                    fork.error != null -> MiuixTheme.colorScheme.error
                    fork.canFastForward -> MiuixTheme.colorScheme.primary
                    else -> MiuixTheme.colorScheme.onSurface
                },
            )
                        // 打包状态常驻这一行：不用点「刷新打包状态」也能看到最近一次运行结果
            val packText = fork.packStatus ?: "未运行"
            Text(
                text = "打包：$packText",
                style = MiuixTheme.textStyles.footnote1,
                color = when (fork.packStatus) {
                    "成功" -> MiuixTheme.colorScheme.primary
                    "失败" -> MiuixTheme.colorScheme.error
                    null -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                    else -> MiuixTheme.colorScheme.primary
                },
                modifier = Modifier.clickable(enabled = fork.packUrl != null) {
                    fork.packUrl?.let(onOpen)
                },
            )
Row(horizontalArrangement = Arrangement.spacedBy(20.dp), modifier = Modifier.padding(top = 6.dp)) {
                if (fork.canFastForward) {
                    Text(
                        text = if (busy) "快进中…" else "快进更新",
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.clickable(enabled = !busy) { onFastForward() },
                    )
                }
                Text(
                    text = if (packing || fork.packing) "打包中…" else "打包",
                    style = MiuixTheme.textStyles.footnote1,
                    fontWeight = FontWeight.Bold,
                    color = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.clickable(enabled = !packing && !fork.packing) { onPackage() },
                )
                Text(
                    text = "对比",
                    style = MiuixTheme.textStyles.footnote1,
                    fontWeight = FontWeight.Bold,
                    color = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.clickable { onOpen(fork.compareUrl) },
                )
                Text(
                    text = "前往",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.clickable { onOpen(fork.repoUrl) },
                )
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


