package com.app.market.ui.screen

import com.app.market.ui.component.AppCorners
import com.app.market.resources.ignore_version
import com.app.market.resources.update_history

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import coil3.SingletonImageLoader
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import com.app.market.domain.model.download.DownloadState
import com.app.market.domain.model.market.AppComment
import com.app.market.domain.model.market.AppDetail
import com.app.market.domain.model.market.AppPromotion
import com.app.market.domain.model.market.AppScreenshot
import com.app.market.domain.model.market.AppSource
import com.app.market.domain.model.market.AppVideo
import com.app.market.domain.model.market.MarketAppInfo
import com.app.market.domain.model.market.ScreenshotOrientation
import com.app.market.domain.model.market.isDownloadBlocked
import com.app.market.domain.model.market.isReservation
import com.app.market.platform.ImageSaveResult
import com.app.market.platform.UiPlatform
import com.app.market.resources.Res
import com.app.market.resources.age_rating
import com.app.market.resources.app_detail
import com.app.market.resources.app_info
import com.app.market.resources.app_size
import com.app.market.resources.app_update_time
import com.app.market.resources.app_version
import com.app.market.resources.cancel_download
import com.app.market.resources.comments_and_scores
import com.app.market.resources.date_full
import com.app.market.resources.download_count
import com.app.market.resources.featured_offers
import com.app.market.resources.historical_versions
import com.app.market.resources.historical_versions_summary
import com.app.market.resources.ic_star
import com.app.market.resources.ic_star_fill
import com.app.market.resources.image_save_failed
import com.app.market.resources.image_save_unsupported
import com.app.market.resources.image_saved
import com.app.market.resources.introduction
import com.app.market.resources.more_options
import com.app.market.resources.no_other_app_store
import com.app.market.resources.num_comments
import com.app.market.resources.open
import com.app.market.resources.open_in_other_app_store
import com.app.market.resources.open_link_failed
import com.app.market.resources.package_name
import com.app.market.resources.preview
import com.app.market.resources.privacy_policy
import com.app.market.resources.registration_num
import com.app.market.resources.reinstall
import com.app.market.resources.reserve
import com.app.market.resources.same_developer
import com.app.market.resources.save_image
import com.app.market.resources.tap_to_open
import com.app.market.resources.update
import com.app.market.resources.video_play
import com.app.market.resources.view_more
import com.app.market.resources.view_offer
import com.app.market.ui.component.AppActionButton
import com.app.market.ui.component.AppAsyncImage
import com.app.market.ui.component.AppButton
import com.app.market.ui.component.AppIcon
import com.app.market.ui.component.AppVideoViewer
import com.app.market.ui.component.CollapsibleMarketScaffold
import com.app.market.ui.component.LoadingBox
import com.app.market.ui.component.PageVerticalPadding
import com.app.market.ui.component.RelatedAppsCard
import com.app.market.ui.model.AppActionKind
import com.app.market.ui.model.actionKind
import com.app.market.ui.util.LocalStripAppNameSubtitle
import com.app.market.ui.util.allowColorSampling
import com.app.market.ui.util.animatedRect
import com.app.market.ui.util.appDisplayName
import com.app.market.ui.util.formatCount
import com.app.market.ui.util.formatSize
import com.app.market.ui.util.installActionText
import com.app.market.ui.util.localDateOf
import com.app.market.ui.util.splitAppDisplayName
import com.app.market.ui.util.topRegionLuminance
import com.app.market.viewmodel.AppDetailViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.number
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.DropdownImpl
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.ListPopupColumn
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.More
import top.yukonga.miuix.kmp.icon.extended.Play
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.overlay.OverlayListPopup
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

@Composable
internal fun DetailMoreMenu(
    canOpenOtherAppStore: Boolean,
    canRedownload: Boolean,
    canCancelDownload: Boolean,
    onOpenOtherAppStore: () -> Unit,
    onRedownload: () -> Unit,
    onClearDownload: () -> Unit,
    /** 有可更新版本时才给「忽略此版本」 */
    canIgnoreVersion: Boolean = false,
    onIgnoreVersion: (() -> Unit)? = null,
    onOpenUpdateHistory: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var showMenu by remember { mutableStateOf(false) }
    Box(modifier) {
        IconButton(
            onClick = { showMenu = true },
            holdDownState = showMenu,
            backgroundColor = MiuixTheme.colorScheme.secondaryVariant,
            cornerRadius = AppCorners.Pill,
            minHeight = 32.dp,
            minWidth = 32.dp,
        ) {
            Icon(
                imageVector = MiuixIcons.More,
                contentDescription = stringResource(Res.string.more_options),
                tint = MiuixTheme.colorScheme.onSecondaryVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        OverlayListPopup(
            show = showMenu,
            alignment = PopupPositionProvider.Align.End,
            onDismissRequest = { showMenu = false },
        ) {
            ListPopupColumn {
                val optionSize =
                    (if (canOpenOtherAppStore) 1 else 0) +
                            (if (canRedownload) 1 else 0) +
                            (if (canCancelDownload) 1 else 0) +
                            (if (canIgnoreVersion) 1 else 0) +
                            (if (onOpenUpdateHistory != null) 1 else 0)
                var optionIndex = 0
                if (canOpenOtherAppStore) {
                    DropdownImpl(
                        text = stringResource(Res.string.open_in_other_app_store),
                        optionSize = optionSize,
                        isSelected = false,
                        index = optionIndex++,
                        onSelectedIndexChange = {
                            showMenu = false
                            onOpenOtherAppStore()
                        },
                    )
                }
                if (canRedownload) {
                    DropdownImpl(
                        text = stringResource(Res.string.reinstall),
                        optionSize = optionSize,
                        isSelected = false,
                        index = optionIndex++,
                        onSelectedIndexChange = {
                            showMenu = false
                            onRedownload()
                        },
                    )
                }
                if (canCancelDownload) {
                    DropdownImpl(
                        text = stringResource(Res.string.cancel_download),
                        optionSize = optionSize,
                        isSelected = false,
                        index = optionIndex++,
                        onSelectedIndexChange = {
                            showMenu = false
                            onClearDownload()
                        },
                    )
                }
                // 之前这两个动作只藏在设置页里，详情页看到「有新版本」时无处可去
                if (canIgnoreVersion && onIgnoreVersion != null) {
                    DropdownImpl(
                        text = stringResource(Res.string.ignore_version),
                        optionSize = optionSize,
                        isSelected = false,
                        index = optionIndex++,
                        onSelectedIndexChange = {
                            showMenu = false
                            onIgnoreVersion()
                        },
                    )
                }
                if (onOpenUpdateHistory != null) {
                    DropdownImpl(
                        text = stringResource(Res.string.update_history),
                        optionSize = optionSize,
                        isSelected = false,
                        index = optionIndex,
                        onSelectedIndexChange = {
                            showMenu = false
                            onOpenUpdateHistory()
                        },
                    )
                }
            }
        }
    }
}

@Composable
internal fun DetailActionButton(
    packageName: String,
    actionText: String,
    actionKind: AppActionKind,
    downloadStateProvider: State<DownloadState?>,
    enabled: Boolean = true,
    onAction: () -> Unit,
    onResumeDownload: () -> Unit,
    onInstallDownloaded: (String) -> Unit,
    onCancel: (String) -> Unit,
    minHeight: Dp,
    modifier: Modifier = Modifier,
) {
    val downloadState = downloadStateProvider.value
    if (downloadState == null) {
        AppButton(
            text = actionText,
            onClick = onAction,
            enabled = enabled && actionKind != AppActionKind.RESERVE,
            colors = if (actionKind == AppActionKind.OPEN || actionKind == AppActionKind.RESERVE) {
                ButtonDefaults.buttonColors()
            } else {
                ButtonDefaults.buttonColorsPrimary()
            },
            cornerRadius = AppCorners.Pill,
            minHeight = minHeight,
            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            modifier = modifier,
        )
    } else {
        AppActionButton(
            packageName = packageName,
            actionText = actionText,
            actionKind = actionKind,
            downloadState = downloadState,
            enabled = enabled && actionKind != AppActionKind.RESERVE,
            onAction = onAction,
            onResumeDownload = onResumeDownload,
            onInstallDownloaded = onInstallDownloaded,
            onCancel = onCancel,
            minHeight = minHeight,
            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            modifier = modifier,
        )
    }
}

internal fun Modifier.saveImageOnLongPress(
    url: String,
    fileName: String,
    onClick: (() -> Unit)? = null,
    onSave: (String, String) -> Unit,
): Modifier = if (onClick == null) {
    pointerInput(url, fileName) {
        detectTapGestures(onLongPress = { onSave(url, fileName) })
    }
} else {
    combinedClickable(
        onClick = onClick,
        onLongClick = { onSave(url, fileName) },
    )
}

@Composable
internal fun SaveableImageBox(
    url: String,
    fileName: String,
    onClick: (() -> Unit)? = null,
    onSaveImage: (String, String) -> Unit,
    content: @Composable () -> Unit,
) {
    var showMenu by remember(url, fileName) { mutableStateOf(false) }
    Box(
        modifier = Modifier.saveImageOnLongPress(
            url = url,
            fileName = fileName,
            onClick = onClick,
            onSave = { _, _ -> showMenu = true },
        ),
    ) {
        content()
        OverlayListPopup(
            show = showMenu,
            alignment = PopupPositionProvider.Align.End,
            onDismissRequest = { showMenu = false },
        ) {
            ListPopupColumn {
                DropdownImpl(
                    text = stringResource(Res.string.save_image),
                    optionSize = 1,
                    isSelected = false,
                    index = 0,
                    onSelectedIndexChange = {
                        showMenu = false
                        onSaveImage(url, fileName)
                    },
                )
            }
        }
    }
}

@Composable
internal fun Screenshot(
    screenshot: AppScreenshot,
    ratio: Float,
    modifier: Modifier = Modifier,
) {
    AppAsyncImage(
        url = screenshot.url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier
            .height(PREVIEW_ITEM_HEIGHT)
            .aspectRatio(ratio),
    )
}

// 全屏截图查看层：变换阶段绘制独立图层，浏览阶段是纯 Pager，二者在进度端点处像素对齐无缝切换
@Composable
internal fun ScreenshotViewer(
    screenshots: List<AppScreenshot>,
    screenshotRatios: Map<String, Float>,
    cardBounds: Map<String, Rect>,
    initialPage: Int,
    onPageChange: (Int) -> Unit,
    onClosed: () -> Unit,
) {
    val pagerState = rememberPagerState(initialPage = initialPage) { screenshots.size }
    val currentOnPageChange by rememberUpdatedState(onPageChange)
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collect { currentOnPageChange(it) }
    }

    // 0 = 卡片位置，1 = 全屏
    val progress = remember { Animatable(0f) }
    var browsing by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(SCREENSHOT_VIEWER_ANIM_MS))
        browsing = true
    }
    val animationScope = rememberCoroutineScope()
    val dismiss: () -> Unit = {
        if (!closing) {
            closing = true
            browsing = false
            animationScope.launch {
                progress.animateTo(0f, tween(SCREENSHOT_VIEWER_ANIM_MS))
                onClosed()
            }
        }
    }

    val backState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = backState,
        isBackEnabled = !closing,
        onBackCompleted = dismiss,
    )

    // 卡片位置以根坐标系上报，需换算到查看层自身坐标系（宽屏侧栏等场景下两者原点不同）
    var viewerOrigin by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { viewerOrigin = it.positionInRoot() }
            .pointerInput(Unit) { detectTapGestures { dismiss() } },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = progress.value }
                .background(Color.Black),
        )

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = if (browsing) 1f else 0f },
            userScrollEnabled = browsing,
        ) { page ->
            val shot = screenshots[page]
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                AppAsyncImage(
                    url = shot.expandedUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    placeholderMemoryCacheUrl = shot.url,
                    modifier = Modifier.aspectRatio(
                        screenshotRatios[shot.url] ?: screenshotAspectRatio(shot.orientation)
                    ),
                )
            }
        }

        if (!browsing) {
            val shot = screenshots[pagerState.currentPage]
            val ratio = screenshotRatios[shot.url] ?: screenshotAspectRatio(shot.orientation)
            val containerWidth = constraints.maxWidth.toFloat()
            val containerHeight = constraints.maxHeight.toFloat()
            val fitWidth = minOf(containerWidth, containerHeight * ratio)
            val fitRect = Rect(
                Offset((containerWidth - fitWidth) / 2f, (containerHeight - fitWidth / ratio) / 2f),
                Size(fitWidth, fitWidth / ratio),
            )
            val cardRect = cardBounds[shot.url]?.translate(-viewerOrigin)
                ?: offscreenCardRect(screenshots, pagerState.currentPage, cardBounds, containerWidth, viewerOrigin)
                ?: fitRect
            // 圆角量化：squircleClip 每次半径变化都要重建笔刷
            val cornerDp by remember(progress) {
                derivedStateOf { (SCREENSHOT_CORNER_DP * (1f - progress.value)).roundToInt() }
            }
            AppAsyncImage(
                url = shot.expandedUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                placeholderMemoryCacheUrl = shot.url,
                modifier = Modifier
                    .animatedRect { lerp(cardRect, fitRect, progress.value) }
                    .squircleClip(cornerDp.dp),
            )
        }
    }
}

// 目标卡片已滚出视口时的收回终点：按最近已知卡片推算，飞向对应一侧屏幕外
internal fun offscreenCardRect(
    screenshots: List<AppScreenshot>,
    targetIndex: Int,
    cardBounds: Map<String, Rect>,
    containerWidth: Float,
    viewerOrigin: Offset,
): Rect? {
    val known = screenshots.withIndex().mapNotNull { (index, shot) ->
        cardBounds[shot.url]?.let { index to it.translate(-viewerOrigin) }
    }
    val nearest = known.minByOrNull { abs(it.first - targetIndex) } ?: return null
    val reference = nearest.second
    val left = if (targetIndex > nearest.first) containerWidth else -reference.width
    return Rect(Offset(left, reference.top), Size(reference.width, reference.height))
}

internal fun screenshotAspectRatio(orientation: ScreenshotOrientation): Float =
    when (orientation) {
        ScreenshotOrientation.PORTRAIT -> PORTRAIT_SCREENSHOT_RATIO
        ScreenshotOrientation.LANDSCAPE -> LANDSCAPE_SCREENSHOT_RATIO
    }

