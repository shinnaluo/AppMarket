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
import com.app.market.resources.fork_pack
import com.app.market.resources.fork_pack_all
import com.app.market.resources.fork_pack_line
import com.app.market.resources.fork_pack_not_run
import com.app.market.resources.fork_packing
import com.app.market.resources.fork_retrying
import com.app.market.resources.fork_section_title
import com.app.market.resources.fork_upstream_line
import com.app.market.resources.retry
import com.app.market.resources.tab_fork_follow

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
import com.app.market.domain.model.github.CheckFailure
import com.app.market.domain.model.github.GithubFork
import com.app.market.domain.model.github.PackStatus
import com.app.market.domain.model.github.RepoKind
import com.app.market.ui.util.relativeCheckedAt
import com.app.market.ui.component.AppCompactButton
import com.app.market.ui.component.AppQuietButton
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
    // 筛选与关键词存在 ViewModel 里：切到别的子页再回来不会丢
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val kindFilter by viewModel.kindFilter.collectAsStateWithLifecycle()
    val keyword by viewModel.keyword.collectAsStateWithLifecycle()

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
    val visible = state.forks.filter { fork ->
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
        val key = keyword.trim()
        byFilter && byKind && (key.isEmpty() ||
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
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            filters.forEachIndexed { index, (label, count) ->
                                SelectChip(
                                    text = if (count > 0) "$label $count" else label,
                                    active = filter == index,
                                    onClick = { viewModel.setFilter(index) },
                                )
                            }
                        }
                        // 第二排按仓库类型筛：APK / 模块 / HA，和上面几档叠加
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    onOpen = viewModel::openUrl,
                    onPackage = { viewModel.triggerPackage(fork) },
                    onFastForward = { viewModel.fastForward(fork) },
                    onRetry = { viewModel.retry(fork) },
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
    onOpen: (String) -> Unit,
    onPackage: () -> Unit,
    onFastForward: () -> Unit,
    onRetry: () -> Unit,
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
                    fork.error != null -> forkErrorHeadline(fork.error.orEmpty())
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

@Composable
private fun forkErrorHeadline(raw: String): String {
    // 新格式：仓库层给出机器可读编码（net_dns / timeout / rate_limit …），界面只翻译
    val kind = CheckFailure.kindOf(raw)
    val detail = CheckFailure.detailOf(raw)
    if (kind != null) {
        return when (kind) {
            CheckFailure.DNS -> stringResource(Res.string.check_err_dns, detail)
            CheckFailure.CONNECT -> stringResource(Res.string.check_err_connect, detail)
            CheckFailure.TIMEOUT -> stringResource(Res.string.check_err_timeout)
            CheckFailure.RATE_LIMIT ->
                stringResource(Res.string.fork_err_line, stringResource(Res.string.fork_err_rate_limit), detail)
            CheckFailure.AUTH ->
                stringResource(Res.string.fork_err_line, stringResource(Res.string.fork_err_token), detail)
            CheckFailure.NOT_FOUND ->
                stringResource(Res.string.fork_err_line, stringResource(Res.string.fork_err_missing), detail)
            CheckFailure.UNKNOWN ->
                stringResource(Res.string.fork_err_line, stringResource(Res.string.fork_err_other), detail)
        }
    }
    // 旧缓存里存的还是纯中文句子，按原样兜底（不再作为主判定路径）
    val text = raw.lowercase()
    val legacy = when {
        "403" in text || "rate limit" in text || "限额" in text || "限流" in raw ->
            stringResource(Res.string.fork_err_rate_limit)
        "401" in text || "bad credentials" in text || "令牌" in text ->
            stringResource(Res.string.fork_err_token)
        "404" in text || "not found" in text || "找不到" in raw ->
            stringResource(Res.string.fork_err_missing)
        "超时" in raw || "timeout" in text -> stringResource(Res.string.fork_err_timeout)
        "解析不到" in raw || "连不上" in raw || "network" in text ||
            "unable to resolve" in text || "connection" in text ->
            return stringResource(Res.string.fork_err_network_line, raw)
        else -> null
    }
    return if (legacy != null) stringResource(Res.string.fork_err_line, legacy, raw) else stringResource(Res.string.fork_err_other)
}
