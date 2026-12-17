package com.app.market.ui.screen

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.market.domain.model.download.DownloadPhase
import com.app.market.domain.model.download.DownloadState
import com.app.market.resources.Res
import com.app.market.resources.download
import com.app.market.resources.download_failed
import com.app.market.resources.download_finished
import com.app.market.resources.download_paused
import com.app.market.resources.download_ready
import com.app.market.resources.downloading_apps
import com.app.market.resources.delete
import com.app.market.resources.downloading_apps_empty
import com.app.market.resources.downloading_short
import com.app.market.resources.installing_short
import com.app.market.resources.waiting_install_confirmation
import com.app.market.ui.component.AppSpacing
import com.app.market.ui.component.AppActionButton
import com.app.market.ui.component.downloadFailureText
import com.app.market.ui.component.AppColors
import com.app.market.ui.component.AppCorners
import com.app.market.ui.component.AppShapes
import com.app.market.ui.component.AppIcon
import com.app.market.ui.component.ErrorDetailToggle
import com.app.market.ui.component.CardSegmentContainer
import com.app.market.ui.component.MarketScaffold
import com.app.market.ui.component.PageVerticalPadding
import com.app.market.ui.model.AppActionKind
import com.app.market.ui.util.appDisplayName
import com.app.market.viewmodel.DownloadingAppsViewModel
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.squircle.squircleSurface
import com.app.market.resources.dl_failed_banner
import com.app.market.resources.dl_clear_failed
import com.app.market.resources.dl_pause_all
import com.app.market.resources.dl_resume_all
import com.app.market.resources.retry_all
import com.app.market.ui.component.EmptyHint

@Composable
fun DownloadingAppsScreen(
    viewModel: DownloadingAppsViewModel,
    onOpenDetail: (DownloadState) -> Unit,
    onBack: () -> Unit,
) {
    val states by viewModel.downloadStates.collectAsStateWithLifecycle()
    // 按「还需要你管」的顺序排：在下 > 排队 > 安装中 > 等确认 > 暂停 > 失败 > 已下完。
    // 以前纯按应用名排，正在下的几条会被字母序埋到列表中间，几十条时得往下翻着找。
    val entries = remember(states) {
        states.values.sortedWith(
            compareBy({ it.phase.attentionRank() }, { it.displayName }),
        )
    }
    // 一次网络抖动可能让「全部更新」十几条一起失败，顶部给一条聚合条
    val failedCount = remember(entries) { entries.count { it.phase == DownloadPhase.FAILED } }
    val downloadText = stringResource(Res.string.download)

    MarketScaffold(
        title = stringResource(Res.string.downloading_apps),
        onBack = onBack,
    ) { innerPadding, backdropModifier, scrollBehavior ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .then(backdropModifier)
                .scrollEndHaptic()
                .overScrollVertical()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + PageVerticalPadding,
                bottom = innerPadding.calculateBottomPadding() + PageVerticalPadding,
            ),
        ) {
            if (entries.isEmpty()) {
                item(key = "empty") {
                    EmptyHint(
                        text = stringResource(Res.string.downloading_apps_empty),
                        verticalPadding = 96,
                    )
                }
            } else {
                // 批量暂停/继续：全部更新一次排十几条时，不用逐条点
                val runningCount = entries.count {
                    it.phase == DownloadPhase.DOWNLOADING || it.phase == DownloadPhase.QUEUED
                }
                val pausedCount = entries.count { it.phase == DownloadPhase.PAUSED }
                if (runningCount > 0 || pausedCount > 0) {
                    item(key = "batch-actions") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (pausedCount > 0) {
                                Text(
                                    text = stringResource(Res.string.dl_resume_all),
                                    color = MiuixTheme.colorScheme.primary,
                                    style = MiuixTheme.textStyles.footnote1,
                                    modifier = Modifier
                                        .clickable(interactionSource = null, indication = null) {
                                            viewModel.resumeAllPaused()
                                        }
                                        .padding(horizontal = AppSpacing.ChipHorizontal, vertical = AppSpacing.ChipVertical),
                                )
                            }
                            if (runningCount > 0) {
                                Text(
                                    text = stringResource(Res.string.dl_pause_all),
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    style = MiuixTheme.textStyles.footnote1,
                                    modifier = Modifier
                                        .clickable(interactionSource = null, indication = null) {
                                            viewModel.pauseAll()
                                        }
                                        .padding(horizontal = AppSpacing.ChipHorizontal, vertical = AppSpacing.ChipVertical),
                                )
                            }
                        }
                    }
                }
                if (failedCount > 0) {
                    item(key = "failed-banner") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                                .background(
                                    color = MiuixTheme.colorScheme.errorContainer,
                                    shape = AppShapes.Small,
                                )
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(Res.string.dl_failed_banner, failedCount),
                                color = MiuixTheme.colorScheme.onErrorContainer,
                                style = MiuixTheme.textStyles.footnote1,
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(Res.string.retry_all),
                                    color = MiuixTheme.colorScheme.onErrorContainer,
                                    fontWeight = FontWeight.Bold,
                                    style = MiuixTheme.textStyles.footnote1,
                                    modifier = Modifier
                                        .clickable(interactionSource = null, indication = null) {
                                            viewModel.retryAllFailed()
                                        }
                                        .padding(start = 8.dp),
                                )
                                Text(
                                    text = stringResource(Res.string.dl_clear_failed),
                                    color = MiuixTheme.colorScheme.onErrorContainer,
                                    style = MiuixTheme.textStyles.footnote1,
                                    modifier = Modifier
                                        .clickable(interactionSource = null, indication = null) {
                                            viewModel.clearFailed()
                                        }
                                        .padding(start = 8.dp),
                                )
                            }
                        }
                    }
                }
                itemsIndexed(entries, key = { _, state -> state.packageName }) { index, state ->
                    CardSegmentContainer(
                        isFirst = index == 0,
                        isLast = index == entries.lastIndex,
                        modifier = Modifier.animateItem(placementSpec = null),
                    ) {
                        SwipeToDeleteRow(
                            onDelete = { viewModel.remove(state) },
                            onOpenDetail = { onOpenDetail(state) },
                            isFirst = index == 0,
                            isLast = index == entries.lastIndex,
                        ) {
                            DownloadingAppRow(
                                state = state,
                                actionText = downloadText,
                                onOpenDetail = { onOpenDetail(state) },
                                onResume = { viewModel.resume(state) },
                                onInstallDownloaded = viewModel::installDownloaded,
                                onCancel = viewModel::pause,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadingAppRow(
    state: DownloadState,
    actionText: String,
    onOpenDetail: () -> Unit,
    onResume: () -> Unit,
    onInstallDownloaded: (String) -> Unit,
    onCancel: (String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenDetail)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AppIcon(
            url = state.icon,
            contentDescription = appDisplayName(state.displayName, state.source),
            size = 48.dp,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = appDisplayName(state.displayName, state.source),
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MiuixTheme.textStyles.headline1.copy(fontWeight = FontWeight.Medium),
            )
            Text(
                text = statusText(state),
                // 失败那句通常带「去哪儿开权限」的指引，一行会被省略号吃掉关键半句
                maxLines = if (state.phase == DownloadPhase.FAILED) 2 else 1,
                overflow = TextOverflow.Ellipsis,
                style = MiuixTheme.textStyles.body2,
                // 失败的副标题用警示色，别和「下载中 42%」一个灰。
                // 用主题 error 而不是硬编码的红：深色模式下同一个色值糊在近黑卡面上会亮得发飘
                color = if (state.phase == DownloadPhase.FAILED) {
                    MiuixTheme.colorScheme.error
                } else {
                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                },
            )
            // 友好文案只说结论，原始报错（HTTP 码、校验失败、IO 异常）藏在 state 里；
            // 给一个「详情」口子，用户反馈问题时能直接把原文念出来
            if (state.phase == DownloadPhase.FAILED) {
                ErrorDetailToggle(detail = state.errorMessage, fallbackText = statusText(state))
            }
        }
        AppActionButton(
            packageName = state.packageName,
            actionText = actionText,
            actionKind = AppActionKind.INSTALL,
            downloadState = state,
            onAction = onResume,
            onResumeDownload = onResume,
            onInstallDownloaded = onInstallDownloaded,
            onCancel = onCancel,
            minHeight = 34.dp,
            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            modifier = Modifier.width(70.dp),
        )
    }
}

@Composable
private fun statusText(state: DownloadState): String = when (state.phase) {
    DownloadPhase.QUEUED -> stringResource(Res.string.downloading_short)
    DownloadPhase.DOWNLOADING -> state.progress?.let { "$it%" }
        ?: stringResource(Res.string.downloading_short)

    DownloadPhase.PAUSED -> state.progress
        ?.let { "${stringResource(Res.string.download_paused)} · $it%" }
        ?: stringResource(Res.string.download_paused)

    DownloadPhase.INSTALLING -> stringResource(Res.string.installing_short)
    DownloadPhase.AWAITING_USER_ACTION -> stringResource(Res.string.waiting_install_confirmation)
    DownloadPhase.DOWNLOADED -> if (state.isComplete) {
        stringResource(Res.string.download_ready)
    } else {
        stringResource(Res.string.download_finished)
    }

    DownloadPhase.FAILED -> downloadFailureText(state.errorMessage, state.failureCode)
}

/**
 * 左滑露出「删除」，松手超过阈值就删；不足阈值回弹。
 *
 * 不用系统 SwipeToDismiss：这一行右侧还有操作按钮，滑动要跟手势实时联动，
 * 用手指位移而不是速度判定，短滑也不会误删。
 */
@Composable
private fun SwipeToDeleteRow(
    onDelete: () -> Unit,
    onOpenDetail: () -> Unit,
    isFirst: Boolean,
    isLast: Boolean,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val actionWidthPx = with(density) { 96.dp.toPx() }
    val thresholdPx = actionWidthPx * 0.6f
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val currentOnDelete by rememberUpdatedState(onDelete)
    val deleteLabel = stringResource(Res.string.delete)

    Box(
        modifier = Modifier.fillMaxWidth(),
    ) {
        // 底层删除条：只在滑开时露出来
        // 只铺右侧一条 96dp：以前用 matchParentSize 铺满整卡，内容透明度一高（失败态、深色模式）
        // 整张卡就成了通红一片，看着像色板反了
        val cardColors = CardDefaults.defaultColors()
        val topCorner = if (isFirst) AppCorners.Card else 0.dp
        val bottomCorner = if (isLast) AppCorners.Card else 0.dp
        Box(
            modifier = Modifier.matchParentSize().padding(vertical = 2.dp),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(with(density) { 96.dp })
                    .squircleSurface(AppColors.Danger, 0.dp, topCorner, bottomCorner, 0.dp),
            )
            Text(
                text = deleteLabel,
                modifier = Modifier
                    .width(with(density) { 96.dp })
                    .clickable {
                        currentOnDelete()
                    },
                color = Color.White,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                style = MiuixTheme.textStyles.headline2,
            )
        }
        Box(
            modifier = Modifier
                .offset { IntOffset(offset.value.toInt(), 0) }
                // 内容必须自带同色底：卡片底是 Column 画的，这一层透明就会把删除条透出来
                .squircleSurface(cardColors.color, topCorner, topCorner, bottomCorner, bottomCorner)
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            scope.launch {
                                if (offset.value <= -thresholdPx) {
                                    currentOnDelete()
                                    offset.snapTo(0f)
                                } else {
                                    offset.animateTo(0f, tween(160))
                                }
                            }
                        },
                        onDragCancel = {
                            scope.launch { offset.animateTo(0f, tween(160)) }
                        },
                    ) { change, dragAmount ->
                        change.consume()
                        val next = (offset.value + dragAmount).coerceIn(-actionWidthPx, 0f)
                        scope.launch { offset.snapTo(next) }
                    }
                },
        ) {
            content()
        }
    }
}

/** 下载页的排序权重：数字越小越靠上。 */
private fun DownloadPhase.attentionRank(): Int = when (this) {
    DownloadPhase.DOWNLOADING -> 0
    DownloadPhase.QUEUED -> 1
    DownloadPhase.INSTALLING -> 2
    DownloadPhase.AWAITING_USER_ACTION -> 3
    DownloadPhase.PAUSED -> 4
    DownloadPhase.FAILED -> 5
    DownloadPhase.DOWNLOADED -> 6
}
