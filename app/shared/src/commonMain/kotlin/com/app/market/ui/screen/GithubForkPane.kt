package com.app.market.ui.screen

import com.app.market.resources.filter_all
import com.app.market.resources.filter_failed
import com.app.market.resources.fork_ahead
import com.app.market.resources.fork_behind
import com.app.market.resources.fork_behind_ff
import com.app.market.resources.fork_compare
import com.app.market.resources.fork_diverged
import com.app.market.resources.fork_empty_none
import com.app.market.resources.fork_empty_pull
import com.app.market.resources.fork_err_line
import com.app.market.resources.fork_err_missing
import com.app.market.resources.fork_err_network_line
import com.app.market.resources.fork_err_other
import com.app.market.resources.fork_err_rate_limit
import com.app.market.resources.fork_err_timeout
import com.app.market.resources.fork_err_token
import com.app.market.resources.fork_fast_forward_all
import com.app.market.resources.fork_ff_action
import com.app.market.resources.fork_ff_running
import com.app.market.resources.fork_filter_ff
import com.app.market.resources.fork_filter_identical
import com.app.market.resources.fork_identical
import com.app.market.resources.fork_no_token
import com.app.market.resources.fork_open
import com.app.market.resources.fork_artifact_install_hint
import com.app.market.resources.fork_artifacts
import com.app.market.resources.fork_artifacts_empty
import com.app.market.resources.fork_pack
import com.app.market.resources.fork_pack_all
import com.app.market.resources.fork_pack_line
import com.app.market.resources.fork_pack_not_run
import com.app.market.resources.fork_failed_count
import com.app.market.resources.fork_packing
import com.app.market.resources.retry_all
import com.app.market.resources.fork_retrying
import com.app.market.resources.fork_section_title
import com.app.market.resources.fork_upstream_line
import com.app.market.resources.download
import com.app.market.resources.processing
import com.app.market.resources.retry
import com.app.market.resources.tab_fork_follow

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.runtime.DisposableEffect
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
import com.app.market.domain.model.github.CheckFailure
import com.app.market.domain.model.github.GithubFork
import com.app.market.domain.model.github.PackStatus
import com.app.market.domain.model.github.RepoKind
import com.app.market.ui.util.formatSize
import com.app.market.ui.util.relativeCheckedAt
import com.app.market.ui.component.AppCompactButton
import com.app.market.ui.component.AppQuietButton
import com.app.market.ui.component.AppShapes
import com.app.market.ui.component.MarkdownText
import com.app.market.viewmodel.GithubDiscoverViewModel
import org.koin.compose.viewmodel.koinViewModel
import com.app.market.domain.model.github.GithubUpdate
import com.app.market.domain.model.market.MarketAppInfo
import com.app.market.ui.component.MainTabScaffold
import com.app.market.ui.component.PageVerticalPadding
import com.app.market.ui.component.SectionTitle
import com.app.market.ui.component.TypeTag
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
import com.app.market.resources.Res
import com.app.market.resources.check_err_connect
import com.app.market.resources.check_err_dns
import com.app.market.resources.check_err_timeout
import com.app.market.resources.pack_state_unknown
import com.app.market.resources.pack_state_failed
import com.app.market.resources.pack_state_success
import com.app.market.resources.pack_state_running
import com.app.market.resources.pack_state_queued
import com.app.market.resources.fork_search_hint
import com.app.market.resources.repo_kind_app
import com.app.market.resources.repo_kind_module
import com.app.market.resources.repo_kind_home
import com.app.market.resources.repo_kind_other
import org.jetbrains.compose.resources.stringResource
import com.app.market.ui.component.SelectChip
import com.app.market.ui.component.EmptyHint
import com.app.market.ui.component.ErrorLine


@Composable
internal fun GithubForkPane(
    viewModel: GithubForkViewModel,
    bottomPadding: Dp,
    scrollBehavior: ScrollBehavior,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val savedToken by viewModel.token.collectAsStateWithLifecycle()
    val actionMessage by viewModel.actionMessage.collectAsStateWithLifecycle()
    val forwarding by viewModel.forwarding.collectAsStateWithLifecycle()
    val packing by viewModel.packing.collectAsStateWithLifecycle()
    val retryingAll by viewModel.retryingAll.collectAsStateWithLifecycle()
    // 筛选与关键词存在 ViewModel 里：切到别的子页再回来不会丢
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val kindFilter by viewModel.kindFilter.collectAsStateWithLifecycle()
    val keyword by viewModel.keyword.collectAsStateWithLifecycle()
    val artifacts by viewModel.artifacts.collectAsStateWithLifecycle()
    val artifactLoading by viewModel.artifactLoading.collectAsStateWithLifecycle()

    // 页面可见性：切走/切后台就停掉打包轮询的网络请求
    DisposableEffect(Unit) {
        viewModel.setVisible(true)
        onDispose { viewModel.setVisible(false) }
    }

    val fastForwardable = state.forks.count { it.canFastForward }
    val identical = state.forks.count { it.error == null && !it.canFastForward && it.behindBy == 0 && it.aheadBy == 0 }
    val failed = state.forks.count { it.error != null }
    val filters = listOf(
        stringResource(Res.string.filter_all) to state.forks.size,
        stringResource(Res.string.fork_filter_ff) to fastForwardable,
        stringResource(Res.string.fork_filter_identical) to identical,
        stringResource(Res.string.filter_failed) to failed,
    )
    val appCount = state.forks.count { it.kind == RepoKind.APP }
    val kindFilters = listOf(
        stringResource(Res.string.filter_all) to state.forks.size,
        stringResource(Res.string.repo_kind_app) to appCount,
        stringResource(Res.string.repo_kind_module) to state.forks.count { it.kind == RepoKind.MODULE },
        stringResource(Res.string.repo_kind_home) to state.forks.count { it.kind == RepoKind.HOME },
    )
    // 与 GithubScreen 的 visible 同样处理：过滤结果只在列表或条件变化时重算
    val visible = remember(state.forks, filter, kindFilter, keyword) {
        val key = keyword.trim()
        state.forks.filter { fork ->
            val byFilter = when (filter) {
                1 -> fork.canFastForward
                2 -> fork.error == null && !fork.canFastForward && fork.behindBy == 0 && fork.aheadBy == 0
                3 -> fork.error != null
                else -> true
            }
            val byKind = when (kindFilter) {
                1 -> fork.kind == RepoKind.APP
                2 -> fork.kind == RepoKind.MODULE
                3 -> fork.kind == RepoKind.HOME
                else -> true
            }
            byFilter && byKind && (key.isEmpty() ||
                "${fork.owner}/${fork.repo}".contains(key, true) ||
                "${fork.parentOwner}/${fork.parentRepo}".contains(key, true))
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().scrollEndHaptic().overScrollVertical()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        contentPadding = PaddingValues(top = 8.dp, bottom = bottomPadding + PageVerticalPadding),
    ) {
        if (savedToken.isBlank()) {
            item {
                EmptyHint(
                    text = stringResource(Res.string.fork_no_token),
                    verticalPadding = 24,
                )
            }
        }

        state.error?.let { message ->
            item {
                ErrorLine(text = message, modifier = Modifier.padding(horizontal = 20.dp))
            }
        }

        if (state.forks.isNotEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // 上次对比时间跟「GitHub 软件更新」页同一个位置：标题右侧一行淡色小字
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(Res.string.tab_fork_follow),
                                style = MiuixTheme.textStyles.body1,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = relativeCheckedAt(state.lastCheckedAt),
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        // 四档 + 四个仓库类型：一行放不下（长中文标签必溢出被裁），
                        // 改成 FlowRow 自动换行，与「应用更新」「搜索」页的筛选行一致
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            filters.forEachIndexed { index, (label, count) ->
                                SelectChip(
                                    text = if (count > 0) "$label $count" else label,
                                    active = filter == index,
                                    onClick = { viewModel.setFilter(index) },
                                )
                            }
                        }
                        // 第二排按仓库类型筛：APK / 模块 / HA，和上面几档叠加
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            kindFilters.forEachIndexed { index, (label, count) ->
                                SelectChip(
                                    text = if (count > 0) "$label $count" else label,
                                    active = kindFilter == index,
                                    onClick = { viewModel.setKindFilter(index) },
                                )
                            }
                        }
                        TextField(
                            value = keyword,
                            onValueChange = viewModel::setKeyword,
                            label = stringResource(Res.string.fork_search_hint),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            if (fastForwardable > 0) {
                                Text(
                                    text = stringResource(Res.string.fork_fast_forward_all, fastForwardable),
                                    fontWeight = FontWeight.Bold,
                                    color = MiuixTheme.colorScheme.primary,
                                    modifier = Modifier.clickable { viewModel.fastForwardAll() }
                                        .padding(vertical = 4.dp),
                                )
                            }
                            if (appCount > 0) {
                                Text(
                                    text = stringResource(Res.string.fork_pack_all, appCount),
                                    fontWeight = FontWeight.Bold,
                                    color = MiuixTheme.colorScheme.primary,
                                    modifier = Modifier.clickable { viewModel.packApps() }
                                        .padding(vertical = 4.dp),
                                )
                            }
                        }
                        // 失败聚合：一眼看到有几条没比成功，一次补跑，不用翻列表逐条点
                        if (failed > 0) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        color = MiuixTheme.colorScheme.errorContainer,
                                        shape = AppShapes.Small,
                                    )
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = stringResource(Res.string.fork_failed_count, failed),
                                    color = MiuixTheme.colorScheme.onErrorContainer,
                                    style = MiuixTheme.textStyles.footnote1,
                                )
                                Text(
                                    text = if (retryingAll) {
                                        stringResource(Res.string.fork_retrying)
                                    } else {
                                        stringResource(Res.string.retry_all)
                                    },
                                    color = MiuixTheme.colorScheme.onErrorContainer,
                                    fontWeight = FontWeight.Bold,
                                    style = MiuixTheme.textStyles.footnote1,
                                    modifier = Modifier
                                        .clickable(interactionSource = null, indication = null) {
                                            viewModel.retryFailed()
                                        }
                                        .padding(start = 8.dp),
                                )
                            }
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
            item { SectionTitle(text = stringResource(Res.string.fork_section_title)) }
            items(visible, key = { "${it.owner}/${it.repo}" }) { fork ->
                val id = "${fork.owner}/${fork.repo}"
                GithubForkCard(
                    fork = fork,
                    busy = id in forwarding,
                    packing = id in packing,
                    artifacts = artifacts[id].orEmpty(),
                    artifactLoading = id in artifactLoading,
                    onOpen = viewModel::openUrl,
                    onPackage = { viewModel.triggerPackage(fork) },
                    onFastForward = { viewModel.fastForward(fork) },
                    onRetry = { viewModel.retry(fork) },
                    onLoadArtifacts = { viewModel.loadArtifacts(fork) },
                    onDownloadArtifact = { viewModel.downloadArtifact(fork, it) },
                )
            }
        } else if (!state.checked && state.error == null && savedToken.isNotBlank() && !state.loading) {
            item {
                EmptyHint(
                    text = stringResource(Res.string.fork_empty_pull),
                    verticalPadding = 24,
                )
            }
        } else if (state.checked && state.error == null) {
            item {
                EmptyHint(
                    text = stringResource(Res.string.fork_empty_none),
                    verticalPadding = 24,
                )
            }
        }
    }
}

@Composable
private fun GithubForkCard(
    fork: GithubFork,
    busy: Boolean,
    packing: Boolean,
    artifacts: List<com.app.market.domain.model.github.GithubArtifact>,
    artifactLoading: Boolean,
    onOpen: (String) -> Unit,
    onPackage: () -> Unit,
    onFastForward: () -> Unit,
    onRetry: () -> Unit,
    onLoadArtifacts: () -> Unit,
    onDownloadArtifact: (com.app.market.domain.model.github.GithubArtifact) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${fork.owner}/${fork.repo}",
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                // 右侧类型标识：决定这个仓库打包出的是 apk 还是 zip
                TypeTag(
                    text = repoKindLabel(fork.kind),
                    highlighted = fork.kind == RepoKind.APP,
                )
            }
            Text(
                text = stringResource(Res.string.fork_upstream_line, fork.parentOwner, fork.parentRepo, fork.parentBranch),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Text(
                text = when {
                    fork.error != null -> checkFailureText(fork.error.orEmpty())
                    fork.canFastForward -> stringResource(Res.string.fork_behind_ff, fork.behindBy)
                    fork.behindBy > 0 && fork.aheadBy > 0 ->
                        stringResource(Res.string.fork_diverged, fork.behindBy, fork.aheadBy)
                    fork.behindBy > 0 -> stringResource(Res.string.fork_behind, fork.behindBy)
                    fork.aheadBy > 0 -> stringResource(Res.string.fork_ahead, fork.aheadBy)
                    else -> stringResource(Res.string.fork_identical)
                },
                style = MiuixTheme.textStyles.body2,
                color = when {
                    fork.error != null -> MiuixTheme.colorScheme.error
                    fork.canFastForward -> MiuixTheme.colorScheme.primary
                    else -> MiuixTheme.colorScheme.onSurface
                },
            )
                        // 打包状态常驻这一行：不用点「刷新打包状态」也能看到最近一次运行结果
            // 只显示本 App 派发过的那次：没点过就是「未发起」，不拿仓库里别的运行冒充
            val packText = if (fork.packRequestedAt <= 0L) {
                stringResource(Res.string.fork_pack_not_run)
            } else {
                fork.packStatus?.let { packStateLabel(it) }
                    ?: stringResource(Res.string.pack_state_queued)
            }
            Text(
                text = stringResource(Res.string.fork_pack_line, packText),
                style = MiuixTheme.textStyles.footnote1,
                color = when (fork.packStatus) {
                    PackStatus.SUCCESS -> MiuixTheme.colorScheme.primary
                    PackStatus.FAILED -> MiuixTheme.colorScheme.error
                    null -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                    else -> MiuixTheme.colorScheme.primary
                },
                modifier = Modifier.clickable(enabled = fork.packUrl != null) {
                    fork.packUrl?.let(onOpen)
                },
            )
            // 打包成功才给产物入口：没产物没运行的时候点它只会白跑一次请求
            if (fork.packStatus == PackStatus.SUCCESS && fork.packRunId > 0L) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    Text(
                        text = if (artifactLoading) {
                            stringResource(Res.string.processing)
                        } else {
                            stringResource(Res.string.fork_artifacts)
                        },
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.clickable(enabled = !artifactLoading) { onLoadArtifacts() },
                    )
                    Text(
                        text = stringResource(Res.string.fork_artifact_install_hint),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                artifacts.forEach { artifact ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = artifact.name,
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = if (artifact.size > 0) formatSize(artifact.size) else "",
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        AppQuietButton(
                            text = stringResource(Res.string.download),
                            onClick = { onDownloadArtifact(artifact) },
                        )
                    }
                }
                if (artifacts.isEmpty() && !artifactLoading) {
                    Text(
                        text = stringResource(Res.string.fork_artifacts_empty),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 8.dp),
            ) {
                if (fork.canFastForward) {
                    AppCompactButton(
                        text = if (busy) stringResource(Res.string.fork_ff_running) else stringResource(Res.string.fork_ff_action),
                        enabled = !busy,
                        onClick = onFastForward,
                    )
                }
                AppCompactButton(
                    text = if (packing) {
                            stringResource(Res.string.fork_packing)
                        } else {
                            stringResource(Res.string.fork_pack)
                        },
                    enabled = !packing,
                    onClick = onPackage,
                )
                if (fork.error != null) {
                    AppCompactButton(
                        text = if (busy) {
                            stringResource(Res.string.fork_retrying)
                        } else {
                            stringResource(Res.string.retry)
                        },
                        enabled = !busy,
                        onClick = onRetry,
                    )
                }
                AppQuietButton(
                    text = stringResource(Res.string.fork_compare),
                    onClick = { onOpen(fork.compareUrl) },
                )
                AppQuietButton(
                    text = stringResource(Res.string.fork_open),
                    onClick = { onOpen(fork.repoUrl) },
                )
            }
        }
    }
}

/** 类型标识的短文案：APK 高亮，其余淡色。 */
@Composable
private fun repoKindLabel(kind: String): String = when (kind) {
    RepoKind.APP -> stringResource(Res.string.repo_kind_app)
    RepoKind.MODULE -> stringResource(Res.string.repo_kind_module)
    RepoKind.HOME -> stringResource(Res.string.repo_kind_home)
    else -> stringResource(Res.string.repo_kind_other)
}

/** 打包状态编码翻成当前语言。 */
@Composable
private fun packStateLabel(code: String): String = when (code) {
    PackStatus.QUEUED -> stringResource(Res.string.pack_state_queued)
    PackStatus.RUNNING -> stringResource(Res.string.pack_state_running)
    PackStatus.SUCCESS -> stringResource(Res.string.pack_state_success)
    PackStatus.FAILED -> stringResource(Res.string.pack_state_failed)
    else -> stringResource(Res.string.pack_state_unknown)
}
