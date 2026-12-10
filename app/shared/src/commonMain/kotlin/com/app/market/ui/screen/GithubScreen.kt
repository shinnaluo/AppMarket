package com.app.market.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

/**
 * 「软件」页，页内三级切换：应用更新（本地已装应用）/ GitHub 软件更新 / Fork 跟进。
 */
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
                else -> Text(
                    text = if (forkState.loading) "检查中…" else "刷新",
                    fontWeight = FontWeight.Bold,
                    color = MiuixTheme.colorScheme.primary,
                    modifier = Modifier
                        .clickable(interactionSource = null, indication = null) { forkViewModel.refresh() }
                        .padding(horizontal = 12.dp),
                )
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
                    0 -> UpdatesTab(
                        viewModel = updatesViewModel,
                        bottomPadding = bottomPadding,
                        onOpenDetail = onOpenDetail,
                        embedded = true,
                    )
                    1 -> GithubUpdatesPane(githubViewModel, bottomPadding, scrollBehavior)
                    else -> GithubForkPane(forkViewModel, bottomPadding, scrollBehavior)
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
    var showAdd by remember { mutableStateOf(false) }
    var repoInput by remember { mutableStateOf("") }
    var packageInput by remember { mutableStateOf("") }
    var labelInput by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize().scrollEndHaptic().overScrollVertical()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        contentPadding = PaddingValues(top = 8.dp, bottom = bottomPadding + PageVerticalPadding),
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (showAdd) "收起添加" else "添加仓库",
                        style = MiuixTheme.textStyles.body1,
                        modifier = Modifier.weight(1f).clickable { showAdd = !showAdd },
                    )
                    Text(
                        text = "${state.items.size} 个仓库",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                if (showAdd) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp),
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
                                .padding(vertical = 8.dp),
                        )
                    }
                }
            }
        }

        if (state.items.isEmpty() && state.checked) {
            item {
                Text(
                    text = "还没有跟踪任何仓库。添加后这里会列出各仓库最新 Release。",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                )
            }
        } else {
            item { SectionTitle(text = "跟踪的仓库") }
            items(state.items, key = { it.app.key }) { item ->
                GithubUpdateCard(
                    item = item,
                    downloadState = downloadStates[item.app.packageName],
                    onOpen = viewModel::openUrl,
                    onRemove = viewModel::remove,
                    onDownload = { viewModel.download(item) },
                    onIgnore = { viewModel.ignoreTag(item) },
                    onTogglePrerelease = { viewModel.setPreferPrerelease(item, !item.app.preferPrerelease) },
                    onToggleActions = { viewModel.setCheckActions(item, !item.app.checkActions) },
                )
            }
        }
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

        if (state.forks.isEmpty() && state.checked) {
            item {
                Text(
                    text = "没有找到 fork 仓库。",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                )
            }
        } else if (state.forks.isNotEmpty()) {
            item { SectionTitle(text = "Fork 的仓库") }
            items(state.forks, key = { "${it.owner}/${it.repo}" }) { fork ->
                GithubForkCard(fork, onOpen = viewModel::openUrl)
            }
        }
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
    onOpen: (String) -> Unit,
    onRemove: (String) -> Unit,
    onDownload: () -> Unit,
    onIgnore: () -> Unit,
    onTogglePrerelease: () -> Unit,
    onToggleActions: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = item.app.label,
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                if (item.prerelease) {
                    Text(
                        text = "预发布",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.primary,
                    )
                }
            }
            Text(
                text = "${item.app.owner}/${item.app.repo} · ${item.app.packageName}",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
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
                        text = listOf(item.tag, item.publishedAt).filter { it.isNotEmpty() }.joinToString(" · "),
                        style = MiuixTheme.textStyles.body2,
                    )
                    if (item.notes.isNotEmpty()) {
                        Text(
                            text = item.notes,
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 3,
                        )
                    }
                    if (item.assets.isNotEmpty()) {
                        Text(
                            text = "APK 资源：" + item.assets.joinToString("、") { it.name },
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 2,
                        )
                    }
                }
            }
            if (item.ignored) {
                Text(
                    text = "已忽略 ${item.tag}，后续版本会继续提示",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp), modifier = Modifier.padding(top = 6.dp)) {
                if (item.hasRelease) {
                    Text(
                        text = downloadLabel(downloadState),
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.clickable { onDownload() },
                    )
                    if (!item.ignored) {
                        Text(
                            text = "忽略此版本",
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.clickable { onIgnore() },
                        )
                    }
                }
                if (item.releaseUrl.isNotEmpty()) {
                    Text(
                        text = "打开 Release",
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.clickable { onOpen(item.releaseUrl) },
                    )
                }
                Text(
                    text = "移除跟踪",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.clickable { onRemove(item.app.key) },
                )
            }
            if (item.app.checkActions) {
                Text(
                    text = if (item.runId > 0L) {
                        "最新构建 #${item.runId} · ${item.runBranch} · ${item.runDate}"
                    } else {
                        "暂时取不到 Actions 构建"
                    },
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.clickable { if (item.runUrl.isNotEmpty()) onOpen(item.runUrl) },
                )
            }
            Text(
                text = if (item.app.checkActions) "Actions 构建跟踪：已开启" else "Actions 构建跟踪：关闭",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.clickable { onToggleActions() },
            )
            Text(
                text = if (item.app.preferPrerelease) "预发布版本：已开启" else "预发布版本：关闭",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(top = 2.dp).clickable { onTogglePrerelease() },
            )
        }
    }
}

@Composable
private fun GithubForkCard(fork: GithubFork, onOpen: (String) -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text = "${fork.owner}/${fork.repo}", style = MiuixTheme.textStyles.body1, fontWeight = FontWeight.Bold)
            Text(
                text = "上游 ${fork.parentOwner}/${fork.parentRepo} · ${fork.branch}",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Text(
                text = when {
                    fork.error != null -> fork.error.orEmpty()
                    fork.canFastForward -> "落后上游 ${fork.behindBy} 个提交 · 可快进"
                    fork.behindBy > 0 -> "落后上游 ${fork.behindBy} 个提交，本地另有 ${fork.aheadBy} 个提交"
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
            Text(
                text = "在 GitHub 查看对比",
                style = MiuixTheme.textStyles.footnote1,
                fontWeight = FontWeight.Bold,
                color = MiuixTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 6.dp).clickable { onOpen(fork.compareUrl) },
            )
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
