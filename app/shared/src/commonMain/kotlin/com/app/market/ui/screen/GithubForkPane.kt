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
    val keyword by viewModel.keyword.collectAsStateWithLifecycle()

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
                                    onClick = { viewModel.setFilter(index) },
                                )
                            }
                        }
                        TextField(
                            value = keyword,
                            onValueChange = viewModel::setKeyword,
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
                    onRetry = { viewModel.retry(fork) },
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
            Text(text = "${fork.owner}/${fork.repo}", style = MiuixTheme.textStyles.body1, fontWeight = FontWeight.Bold)
            Text(
                text = "上游 ${fork.parentOwner}/${fork.parentRepo} · ${fork.parentBranch}",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Text(
                text = when {
                    fork.error != null -> forkErrorHeadline(fork.error.orEmpty())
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
                if (fork.error != null) {
                    Text(
                        text = if (busy) "重试中…" else "重试",
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.error,
                        modifier = Modifier.clickable(enabled = !busy) { onRetry() },
                    )
                }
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

/**
 * 把 compare 失败的原因归成几类，先说结论再给原文：
 * 限流、令牌、仓库不存在、超时、其他网络问题。
 */
private fun forkErrorHeadline(raw: String): String {
    val text = raw.lowercase()
    val kind = when {
        "403" in text || "rate limit" in text || "限额" in text -> "接口限流"
        "401" in text || "bad credentials" in text || "令牌" in text -> "令牌失效"
        "404" in text || "not found" in text -> "上游或分支不存在"
        "超时" in text || "timeout" in text -> "请求超时"
        "network" in text || "unable to resolve" in text || "connection" in text -> "网络不可达"
        else -> "对比失败"
    }
    return "$kind：$raw"
}
