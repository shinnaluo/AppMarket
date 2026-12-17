package com.app.market.ui.screen

import com.app.market.ui.component.AppCorners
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
import com.app.market.domain.model.install.InstallFailureCode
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
import com.app.market.resources.app_not_listed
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
import com.app.market.resources.load_more_failed_retry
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
import com.app.market.ui.component.downloadFailureText
import com.app.market.ui.component.AppButton
import com.app.market.ui.component.AppIcon
import com.app.market.ui.component.AppTextButton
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
import com.app.market.viewmodel.APP_NOT_LISTED_CODE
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

internal val PREVIEW_ITEM_HEIGHT = 200.dp
internal val PROMOTION_PREVIEW_WIDTH = 256.dp
internal const val PORTRAIT_SCREENSHOT_RATIO = 5f / 9f
internal const val SCREENSHOT_RATIO_TIMEOUT_MS = 5_000L
internal const val SCREENSHOT_RATIO_SAMPLE_PX = 256
internal const val SCREENSHOT_RATIO_CONCURRENCY = 3

internal const val SCREENSHOT_VIEWER_ANIM_MS = 400
internal const val SCREENSHOT_CORNER_DP = 16f
internal const val LANDSCAPE_SCREENSHOT_RATIO = 16f / 9f

internal const val PROMOTION_EXPANDED_RATIO = 9f / 16f
internal val PROMOTION_SHEET_MAX_WIDTH = 420.dp

// miuix sheet 把手区 24dp + 空标题行 18dp
internal val PROMOTION_SHEET_CHROME_HEIGHT = 42.dp

@Composable
fun AppDetailScreen(
    viewModel: AppDetailViewModel,
    appId: Long,
    packageName: String,
    externalQuery: String? = null,
    source: AppSource = AppSource.XIAOMI,
    onOpenDetail: (MarketAppInfo) -> Unit,
    onOpenHistory: (MarketAppInfo) -> Unit,
    /** 详情页里忽略当前可更新版本（写入「忽略一次」名单）。 */
    onIgnoreVersion: ((MarketAppInfo) -> Unit)? = null,
    /** 打开全局更新历史。 */
    onOpenUpdateHistory: (() -> Unit)? = null,
    onBack: () -> Unit,
) {
    val uiPlatform = koinInject<UiPlatform>()
    LaunchedEffect(appId, packageName, externalQuery, source) {
        viewModel.load(appId, packageName, externalQuery, source)
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val downloadStates = viewModel.downloadStates.collectAsStateWithLifecycle()
    val showComments by viewModel.showComments.collectAsStateWithLifecycle()
    val showSameDeveloper by viewModel.showSameDeveloper.collectAsStateWithLifecycle()
    val showPromotions by viewModel.showPromotions.collectAsStateWithLifecycle()

    val installText = installActionText()
    val updateText = stringResource(Res.string.update)
    val openText = stringResource(Res.string.open)
    val reserveText = stringResource(Res.string.reserve)
    val current = state.detail
    val currentActionKind = state.actionKind
    val currentPackageName = current?.app?.packageName
    // 进度每变 1% 就是新值：只传 State，顶层仅订阅离散布尔，读取下沉到按钮与菜单
    val currentDownloadState = remember(currentPackageName) {
        derivedStateOf { currentPackageName?.let { downloadStates.value[it] } }
    }
    val canRedownload = current != null && currentActionKind == AppActionKind.OPEN
    val canCancelDownload by remember(currentDownloadState) {
        derivedStateOf { currentDownloadState.value?.isComplete == false }
    }
    val actionKind = currentActionKind ?: current?.app?.actionKind()
    val actionText = when (actionKind) {
        AppActionKind.INSTALL -> installText
        AppActionKind.UPDATE -> updateText
        AppActionKind.OPEN -> openText
        AppActionKind.RESERVE -> reserveText
        null -> ""
    }
    val collapsedTitle = current?.app
        ?.let { appDisplayName(it.displayName, it.source) }
        ?: stringResource(Res.string.app_detail)

    // 存图 / 转商店的提示文案与回调一起收进两个 remember，主流程只留它们的调用
    val saveImage = rememberImageSaver(uiPlatform)
    val openInOtherAppStore = rememberOpenInOtherAppStore(uiPlatform)
    val canOpenOtherAppStore = uiPlatform.packageInstallationSupported
    val phase = when {
        current != null -> DetailPhase.Content
        state.errorMessage.isNotEmpty() -> DetailPhase.Error
        else -> DetailPhase.Loading
    }
    val screenshotRatios = rememberScreenshotRatios(current?.screenshots)

    var expandedScreenshot by rememberSaveable(appId) { mutableIntStateOf(-1) }
    val screenshotCardBounds = remember { mutableStateMapOf<String, Rect>() }
    var playingVideo by remember(appId) { mutableStateOf<AppVideo?>(null) }
    val videoCardBounds = remember { mutableStateMapOf<String, Rect>() }

    SelectionContainer(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
            CollapsibleMarketScaffold(
                title = collapsedTitle,
                onBack = onBack,
                actions = {
                    if (current != null && actionKind != null) {
                        DetailActionButton(
                            packageName = current.app.packageName,
                            actionText = actionText,
                            actionKind = actionKind,
                            downloadStateProvider = currentDownloadState,
                            enabled = actionKind == AppActionKind.OPEN || !current.app.isDownloadBlocked(),
                            onAction = {
                                when (actionKind) {
                                    AppActionKind.OPEN -> viewModel.openApp(current.app)
                                    AppActionKind.INSTALL, AppActionKind.UPDATE -> viewModel.install(current.app)
                                    AppActionKind.RESERVE -> Unit
                                }
                            },
                            onResumeDownload = {
                                when (actionKind) {
                                    AppActionKind.OPEN -> viewModel.redownload(current.app)
                                    AppActionKind.INSTALL, AppActionKind.UPDATE -> viewModel.install(current.app)
                                    AppActionKind.RESERVE -> Unit
                                }
                            },
                            onInstallDownloaded = viewModel::installDownloaded,
                            onCancel = viewModel::cancelDownload,
                            minHeight = 32.dp,
                        )
                    }
                    if (current != null && (canOpenOtherAppStore || canRedownload || canCancelDownload || onOpenUpdateHistory != null)) {
                        DetailMoreMenu(
                            canOpenOtherAppStore = canOpenOtherAppStore,
                            canRedownload = canRedownload,
                            canCancelDownload = canCancelDownload,
                            onOpenOtherAppStore = { openInOtherAppStore(current.app.packageName) },
                            onRedownload = { viewModel.redownload(current.app) },
                            onClearDownload = { viewModel.clearDownload(current.app.packageName) },
                            canIgnoreVersion = currentActionKind == AppActionKind.UPDATE && onIgnoreVersion != null,
                            onIgnoreVersion = { onIgnoreVersion?.invoke(current.app) },
                            onOpenUpdateHistory = onOpenUpdateHistory,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                },
                expandedContent = {
                    if (current != null && actionKind != null) {
                        Box(Modifier.padding(bottom = 12.dp)) {
                            AppDetailHeading(
                                detail = current,
                                onIgnoreVersion = onIgnoreVersion?.let { act -> { act(current.app) } },
                                onOpenUpdateHistory = onOpenUpdateHistory,
                                actionText = actionText,
                                actionKind = actionKind,
                                downloadStateProvider = currentDownloadState,
                                canOpenOtherAppStore = canOpenOtherAppStore,
                                canRedownload = canRedownload,
                                canCancelDownload = canCancelDownload,
                                onOpenOtherAppStore = { openInOtherAppStore(current.app.packageName) },
                                onRedownload = { viewModel.redownload(current.app) },
                                onClearDownload = { viewModel.clearDownload(current.app.packageName) },
                                onAction = {
                                    when (actionKind) {
                                        AppActionKind.OPEN -> viewModel.openApp(current.app)
                                        AppActionKind.INSTALL, AppActionKind.UPDATE -> viewModel.install(
                                            current.app
                                        )

                                        AppActionKind.RESERVE -> Unit
                                    }
                                },
                                onResumeDownload = {
                                    when (actionKind) {
                                        AppActionKind.OPEN -> viewModel.redownload(current.app)
                                        AppActionKind.INSTALL, AppActionKind.UPDATE -> viewModel.install(
                                            current.app
                                        )

                                        AppActionKind.RESERVE -> Unit
                                    }
                                },
                                onInstallDownloaded = viewModel::installDownloaded,
                                onCancel = viewModel::cancelDownload,
                                onSaveImage = saveImage,
                            )
                        }
                    }
                },
            ) { innerPadding, backdropModifier, scrollBehavior ->
                val layoutDirection = LocalLayoutDirection.current
                val contentPadding = PaddingValues(
                    start = innerPadding.calculateStartPadding(layoutDirection),
                    end = innerPadding.calculateEndPadding(layoutDirection),
                    top = innerPadding.calculateTopPadding() + PageVerticalPadding,
                    bottom = innerPadding.calculateBottomPadding() + PageVerticalPadding,
                )
                Crossfade(
                    targetState = phase,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MiuixTheme.colorScheme.surface)
                        .then(backdropModifier),
                    label = "detail",
                ) { target ->
                    when (target) {
                        DetailPhase.Loading -> LoadingBox(Modifier.fillMaxSize())
                        DetailPhase.Error -> Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = detailErrorMessage(state.errorMessage, null),
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                style = MiuixTheme.textStyles.main,
                                textAlign = TextAlign.Center,
                            )
                        }

                        DetailPhase.Content -> current?.let { detail ->
                            AppDetailContent(
                                current = detail,
                                optionalFailed = state.optionalFailed,
                                downloadStates = downloadStates,
                                showComments = showComments,
                                showSameDeveloper = showSameDeveloper,
                                showPromotions = showPromotions,
                                contentPadding = contentPadding,
                                scrollBehavior = scrollBehavior,
                                viewModel = viewModel,
                                uiPlatform = uiPlatform,
                                saveImage = saveImage,
                                onOpenDetail = onOpenDetail,
                                onOpenHistory = onOpenHistory,
                                screenshotRatios = screenshotRatios,
                                hiddenScreenshot = expandedScreenshot,
                                onExpandScreenshot = { expandedScreenshot = it },
                                onScreenshotCardPositioned = { url, bounds ->
                                    if (bounds == null) screenshotCardBounds.remove(url) else screenshotCardBounds[url] = bounds
                                },
                                onPlayVideo = { playingVideo = it },
                                playingVideoUrl = playingVideo?.url,
                                onVideoCardPositioned = { url, bounds ->
                                    if (bounds == null) videoCardBounds.remove(url) else videoCardBounds[url] = bounds
                                },
                            )
                        }
                    }
                }
            }

            current?.takeIf { expandedScreenshot >= 0 && it.screenshots.isNotEmpty() }?.let { detail ->
                ScreenshotViewer(
                    screenshots = detail.screenshots,
                    screenshotRatios = screenshotRatios,
                    cardBounds = screenshotCardBounds,
                    initialPage = expandedScreenshot.coerceIn(0, detail.screenshots.lastIndex),
                    onPageChange = { expandedScreenshot = it },
                    onClosed = { expandedScreenshot = -1 },
                )
            }

            playingVideo?.let { video ->
                AppVideoViewer(
                    video = video,
                    cardBounds = videoCardBounds[video.url],
                    onClosed = { playingVideo = null },
                )
            }
        }
    }
}

private enum class DetailPhase { Loading, Error, Content }

@Composable
private fun AppDetailContent(
    current: AppDetail,
    optionalFailed: Boolean,
    downloadStates: State<Map<String, DownloadState>>,
    showComments: Boolean,
    showSameDeveloper: Boolean,
    showPromotions: Boolean,
    contentPadding: PaddingValues,
    scrollBehavior: ScrollBehavior,
    viewModel: AppDetailViewModel,
    uiPlatform: UiPlatform,
    saveImage: (String, String) -> Unit,
    onOpenDetail: (MarketAppInfo) -> Unit,
    onOpenHistory: (MarketAppInfo) -> Unit,
    screenshotRatios: Map<String, Float>,
    hiddenScreenshot: Int,
    onExpandScreenshot: (Int) -> Unit,
    onScreenshotCardPositioned: (String, Rect?) -> Unit,
    onPlayVideo: (AppVideo) -> Unit,
    playingVideoUrl: String?,
    onVideoCardPositioned: (String, Rect?) -> Unit,
    onIgnoreVersion: (() -> Unit)? = null,
    onOpenUpdateHistory: (() -> Unit)? = null,
) {
    val installText = installActionText()
    val reserveText = stringResource(Res.string.reserve)
    val previewTitle = stringResource(Res.string.preview)
    val promotionsTitle = stringResource(Res.string.featured_offers)
    val appInfoTitle = stringResource(Res.string.app_info)
    val historicalVersionsLabel = stringResource(Res.string.historical_versions)
    val historicalVersionsSummary = stringResource(Res.string.historical_versions_summary)

    val commentCount = maxOf(current.commentCount, current.comments.size.toLong())
    val commentsLabel = stringResource(
        Res.string.num_comments,
        formatCount(commentCount).ifBlank { "0" }
    )
    val commentsTitle = stringResource(Res.string.comments_and_scores)

    val sameDeveloperTitle = stringResource(Res.string.same_developer)
    val ageLabel = stringResource(Res.string.age_rating)
    val downloadCountLabel = stringResource(Res.string.download_count)
    val registrationLabel = stringResource(Res.string.registration_num)
    val privacyLabel = stringResource(Res.string.privacy_policy)
    val packageNameLabel = stringResource(Res.string.package_name)
    val tapToOpenText = stringResource(Res.string.tap_to_open)
    val viewMoreText = stringResource(Res.string.view_more)
    val appSizeLabel = stringResource(Res.string.app_size)
    val versionLabel = stringResource(Res.string.app_version)
    val updateTimeLabel = stringResource(Res.string.app_update_time)
    val introduction = current.introduction.ifBlank { current.brief }
    val stripNameSubtitle = LocalStripAppNameSubtitle.current
    val uriHandler = LocalUriHandler.current
    var showCommentsSheet by rememberSaveable(current.app.appId) { mutableStateOf(false) }
    var showPromotionSheet by rememberSaveable(current.app.appId) { mutableStateOf(false) }
    var promotionSheetIndex by rememberSaveable(current.app.appId) { mutableIntStateOf(0) }
    val sheetPromotion = current.promotions.getOrNull(promotionSheetIndex)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .scrollEndHaptic()
            .overScrollVertical()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(key = "stats") {
            AppDetailStatsRow(
                rating = formatRating(current.app.ratingScore),
                reviews = commentsLabel,
                downloads = current.downloadCount
                    .takeUnless { current.app.source == AppSource.SAMSUNG }
                    ?.let { formatCount(it).ifBlank { "0" } },
                downloadsLabel = downloadCountLabel,
                appSize = formatSize(current.app.apkSize).ifBlank { "--" },
                appSizeLabel = appSizeLabel,
                ageClassification = current.ageClassification,
                ageLabel = ageLabel,
                onReviewsClick = if (current.comments.isNotEmpty()) {
                    { showCommentsSheet = true }
                } else {
                    null
                },
            )
        }

        val showPromotionsSection = showPromotions && current.promotions.isNotEmpty()
        if (showPromotionsSection || current.videos.isNotEmpty() || current.screenshots.isNotEmpty() || introduction.isNotBlank()) {
            item(key = "preview") {
                PreviewAndIntroductionSection(
                    current = current,
                    showPromotions = showPromotionsSection,
                    promotionsTitle = promotionsTitle,
                    screenshotsTitle = previewTitle,
                    screenshotRatios = screenshotRatios,
                    hiddenScreenshot = hiddenScreenshot,
                    onExpandScreenshot = onExpandScreenshot,
                    onScreenshotCardPositioned = onScreenshotCardPositioned,
                    onPlayVideo = onPlayVideo,
                    playingVideoUrl = playingVideoUrl,
                    onVideoCardPositioned = onVideoCardPositioned,
                    introduction = introduction,
                    onOpenPromotion = {
                        promotionSheetIndex = it
                        showPromotionSheet = true
                    },
                    onSaveImage = saveImage,
                )
            }
        }

        item(key = "appinfo") {
            DetailSection(
                title = appInfoTitle,
            ) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    cornerRadius = AppCorners.Card,
                    insideMargin = PaddingValues(16.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        InfoLine(packageNameLabel, current.app.packageName)
                        InfoLine(versionLabel, current.app.versionName)
                        if (current.updateTime > 0L) {
                            val date = localDateOf(current.updateTime)
                            InfoLine(
                                updateTimeLabel,
                                stringResource(
                                    Res.string.date_full,
                                    date.year,
                                    date.month.number,
                                    date.day
                                ),
                            )
                        }
                        if (current.registrationNum.isNotBlank()) {
                            InfoLine(registrationLabel, current.registrationNum)
                        }
                        if (current.privacyUrl.isNotBlank()) {
                            InfoLine(
                                label = privacyLabel,
                                value = tapToOpenText,
                                valueColor = MiuixTheme.colorScheme.primary,
                                onValueClick = { uriHandler.openUri(current.privacyUrl) },
                            )
                        }
                        if (current.app.source == AppSource.WANDOUJIA) {
                            InfoLine(
                                label = historicalVersionsLabel,
                                value = historicalVersionsSummary,
                                valueColor = MiuixTheme.colorScheme.primary,
                                onValueClick = { onOpenHistory(current.app) },
                            )
                        }
                    }
                }
            }
        }

        if (showComments && current.comments.isNotEmpty()) {
            item(key = "comments") {
                val displayedComments = current.comments.take(2)
                DetailSection(
                    title = commentsTitle,
                ) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        cornerRadius = AppCorners.Card,
                        insideMargin = PaddingValues(16.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            Column {
                                Text(
                                    text = formatRating(current.app.ratingScore),
                                    color = MiuixTheme.colorScheme.onSurface,
                                    style = MiuixTheme.textStyles.title1.copy(lineHeight = 40.sp),
                                )
                                Text(
                                    text = commentsLabel,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    style = MiuixTheme.textStyles.body2.copy(lineHeight = 18.sp),
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                displayedComments.forEach { comment ->
                                    CommentContent(comment)
                                }
                            }
                            if (current.comments.size > 2) {
                                Text(
                                    text = viewMoreText,
                                    color = MiuixTheme.colorScheme.primary,
                                    style = MiuixTheme.textStyles.main.copy(lineHeight = 22.sp),
                                    modifier = Modifier.clickable { showCommentsSheet = true },
                                )
                            }
                        }
                    }
                }
            }
        }

        // 评论/同开发者拉取失败时给一条重试，别让「拉失败」长得像「这应用没内容」
        if (optionalFailed && (showComments || showSameDeveloper)) {
            item(key = "optional-retry") {
                AppTextButton(
                    text = stringResource(Res.string.load_more_failed_retry),
                    onClick = { viewModel.retryOptionalSections() },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                )
            }
        }

        val sameDeveloper = current.sameDeveloperApps
            .filter {
                it.appId != current.app.appId &&
                        !it.packageName.equals(current.app.packageName, ignoreCase = true)
            }
            .take(3)
        if (showSameDeveloper && sameDeveloper.isNotEmpty()) {
            item(key = "samedev") {
                DetailSection(
                    title = sameDeveloperTitle,
                ) {
                    Box(Modifier.padding(horizontal = 12.dp)) {
                        RelatedAppsCard(
                            apps = sameDeveloper,
                            onOpenApp = onOpenDetail,
                            title = { app -> app.displayName.splitAppDisplayName(app.source).appName },
                            summary = { app ->
                                (if (stripNameSubtitle) "" else app.displayName.splitAppDisplayName(app.source).description)
                                    .ifBlank { app.publisherName }
                            },
                            colors = CardDefaults.defaultColors(),
                        ) { app ->
                            val reservation = app.isReservation()
                            val rowDownloadState = remember(app.packageName) {
                                derivedStateOf { downloadStates.value[app.packageName] }
                            }
                            DetailActionButton(
                                packageName = app.packageName,
                                actionText = if (reservation) reserveText else installText,
                                actionKind = if (reservation) AppActionKind.RESERVE else AppActionKind.INSTALL,
                                downloadStateProvider = rowDownloadState,
                                onAction = { viewModel.install(app) },
                                onResumeDownload = { viewModel.install(app) },
                                onInstallDownloaded = viewModel::installDownloaded,
                                onCancel = viewModel::cancelDownload,
                                minHeight = 34.dp,
                            )
                        }
                    }
                }
            }
        }
    }

    OverlayBottomSheet(
        show = showCommentsSheet,
        title = commentsTitle,
        onDismissRequest = { showCommentsSheet = false },
        enableNestedScroll = true,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "comments-summary") {
                Column {
                    Text(
                        text = formatRating(current.app.ratingScore),
                        color = MiuixTheme.colorScheme.onSurface,
                        style = MiuixTheme.textStyles.title1.copy(lineHeight = 40.sp),
                    )
                    Text(
                        text = commentsLabel,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        style = MiuixTheme.textStyles.body2.copy(lineHeight = 18.sp),
                    )
                }
            }
            itemsIndexed(
                items = current.comments,
                key = { index, comment -> "${index}_${comment.userName}" },
            ) { _, comment ->
                CommentContent(comment)
            }
        }
    }

    var promotionHandleColor by remember(sheetPromotion?.expandedImageUrl) { mutableStateOf(Color.White) }
    OverlayBottomSheet(
        show = showPromotionSheet && sheetPromotion != null,
        dragHandleColor = promotionHandleColor,
        sheetMaxWidth = PROMOTION_SHEET_MAX_WIDTH,
        insideMargin = DpSize(0.dp, 0.dp),
        onDismissRequest = { showPromotionSheet = false },
        allowDismiss = true,
        enableNestedScroll = true,
    ) {
        val openLinkFailedText = stringResource(Res.string.open_link_failed)
        sheetPromotion?.let { promotion ->
            PromotionDetails(
                promotion = promotion,
                onOpenOffer = promotion.jumpUrl.takeIf(String::isNotBlank)?.let { jumpUrl ->
                    {
                        runCatching { uriHandler.openUri(jumpUrl) }
                            .onFailure { uiPlatform.showToast(openLinkFailedText) }
                    }
                },
                onHandleColor = { promotionHandleColor = it },
            )
        }
    }
}

@Composable
private fun AppDetailStatsRow(
    rating: String,
    reviews: String,
    downloads: String?,
    downloadsLabel: String,
    appSize: String,
    appSizeLabel: String,
    /** 空串表示没有分级信息，整格连同分隔线一起省掉。 */
    ageClassification: String,
    ageLabel: String,
    /** 无评论正文时传 null，否则点开只是空面板。 */
    onReviewsClick: (() -> Unit)?,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DetailStat(
            value = rating,
            label = reviews,
            showStar = true,
            modifier = Modifier
                .weight(1f)
                .then(
                    if (onReviewsClick != null) {
                        Modifier.clickable(
                            interactionSource = null,
                            indication = null,
                            onClick = onReviewsClick,
                        )
                    } else {
                        Modifier
                    }
                ),
        )
        if (downloads != null) {
            DetailStatDivider()
            DetailStat(
                value = downloads,
                label = downloadsLabel,
                modifier = Modifier.weight(1f),
            )
        }
        DetailStatDivider()
        DetailStat(
            value = appSize,
            label = appSizeLabel,
            modifier = Modifier.weight(1f),
        )
        if (ageClassification.isNotBlank()) {
            DetailStatDivider()
            DetailStat(
                value = ageClassification,
                label = ageLabel,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun DetailStat(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    showStar: Boolean = false,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = value,
                color = MiuixTheme.colorScheme.onSurface,
                style = MiuixTheme.textStyles.main.copy(lineHeight = 20.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (showStar) {
                Icon(
                    painter = painterResource(Res.drawable.ic_star_fill),
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        Text(
            text = label,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            style = MiuixTheme.textStyles.body2.copy(fontSize = 12.sp, lineHeight = 16.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DetailStatDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(28.dp)
            .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.12f)),
    )
}

@Composable
private fun DetailSection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Zero vertical inside margin: the list's 20.dp item spacing and this column's 8.dp gap
        // own the vertical rhythm, matching the app-wide SectionTitle look.
        SmallTitle(
            text = title,
            insideMargin = PaddingValues(horizontal = 28.dp, vertical = 0.dp),
        )
        content()
    }
}

@Composable
private fun AppDetailHeading(
    detail: AppDetail,
    actionText: String,
    actionKind: AppActionKind,
    downloadStateProvider: State<DownloadState?>,
    canOpenOtherAppStore: Boolean,
    canRedownload: Boolean,
    canCancelDownload: Boolean,
    onOpenOtherAppStore: () -> Unit,
    onAction: () -> Unit,
    onResumeDownload: () -> Unit,
    onInstallDownloaded: (String) -> Unit,
    onCancel: (String) -> Unit,
    onRedownload: () -> Unit,
    onClearDownload: () -> Unit,
    onSaveImage: (String, String) -> Unit,
    onIgnoreVersion: (() -> Unit)? = null,
    onOpenUpdateHistory: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .padding(top = 12.dp)
            .padding(horizontal = 12.dp)
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SaveableImageBox(
            url = detail.app.icon,
            fileName = "${detail.app.packageName}_icon",
            onSaveImage = onSaveImage,
        ) {
            AppIcon(
                url = detail.app.icon,
                contentDescription = appDisplayName(detail.app.displayName, detail.app.source),
                size = 96.dp,
            )
        }
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.Start,
        ) {
            Column {
                Text(
                    text = appDisplayName(detail.app.displayName, detail.app.source),
                    modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                    color = MiuixTheme.colorScheme.onSurface,
                    style = MiuixTheme.textStyles.title2.copy(lineHeight = 30.sp),
                    maxLines = 1,
                )
                Text(
                    text = detail.app.publisherName.ifBlank { detail.app.packageName },
                    modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                    color = MiuixTheme.colorScheme.onSurfaceVariantActions,
                    style = MiuixTheme.textStyles.body2.copy(lineHeight = 18.sp),
                    maxLines = 1,
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DetailActionButton(
                    packageName = detail.app.packageName,
                    actionText = actionText,
                    actionKind = actionKind,
                    downloadStateProvider = downloadStateProvider,
                    enabled = actionKind == AppActionKind.OPEN || !detail.app.isDownloadBlocked(),
                    onAction = onAction,
                    onResumeDownload = onResumeDownload,
                    onInstallDownloaded = onInstallDownloaded,
                    onCancel = onCancel,
                    minHeight = 32.dp,
                )
                if (canOpenOtherAppStore || canRedownload || canCancelDownload || onOpenUpdateHistory != null) {
                    DetailMoreMenu(
                        canOpenOtherAppStore = canOpenOtherAppStore,
                        canRedownload = canRedownload,
                        canCancelDownload = canCancelDownload,
                        onOpenOtherAppStore = onOpenOtherAppStore,
                        onRedownload = onRedownload,
                        onClearDownload = onClearDownload,
                        canIgnoreVersion = actionKind == AppActionKind.UPDATE && onIgnoreVersion != null,
                        onIgnoreVersion = onIgnoreVersion,
                        onOpenUpdateHistory = onOpenUpdateHistory,
                    )
                }
            }
        }
    }
}

/** 顶栏与展开头部共用的 ⋮ 菜单按钮，弹窗锚定在按钮处。 */

/** 详情加载失败时的提示：错误码走资源，其它（网络/解析报错原文）原样显示。 */
@Composable
private fun detailErrorMessage(raw: String, code: InstallFailureCode?): String =
    if (raw == APP_NOT_LISTED_CODE) {
        stringResource(Res.string.app_not_listed)
    } else {
        downloadFailureText(raw, code)
    }

/** 存图到相册并给出提示；四段文案只在组合期取一次。 */
@Composable
private fun rememberImageSaver(uiPlatform: UiPlatform): (String, String) -> Unit {
    val scope = rememberCoroutineScope()
    val savedText = stringResource(Res.string.image_saved)
    val failedText = stringResource(Res.string.image_save_failed)
    val unsupportedText = stringResource(Res.string.image_save_unsupported)
    return remember(uiPlatform, savedText, failedText, unsupportedText, scope) {
        { url, fileName ->
            scope.launch {
                val message = when (uiPlatform.saveImageToPictures(url, fileName)) {
                    ImageSaveResult.Saved -> savedText
                    ImageSaveResult.Failed -> failedText
                    ImageSaveResult.Unsupported -> unsupportedText
                }
                uiPlatform.showToast(message)
            }
        }
    }
}

/** 跳到其他应用商店；打不开时提示，而不是静默失败。 */
@Composable
private fun rememberOpenInOtherAppStore(uiPlatform: UiPlatform): (String) -> Unit {
    val noOtherAppStoreText = stringResource(Res.string.no_other_app_store)
    return remember(uiPlatform, noOtherAppStoreText) {
        { packageName ->
            if (!uiPlatform.openInOtherAppStore(packageName)) {
                uiPlatform.showToast(noOtherAppStoreText)
            }
        }
    }
}

/**
 * 预取截图真实宽高比：只要比例，所以限解码尺寸、限并发、限时。
 *
 * 失败或超时退回按 orientation 估的比例，界面不会因为一张图卡住而空着。
 */
@Composable
private fun rememberScreenshotRatios(screenshots: List<AppScreenshot>?): Map<String, Float> {
    val platformContext = LocalPlatformContext.current
    val ratios = remember(screenshots) { mutableStateMapOf<String, Float>() }
    LaunchedEffect(screenshots) {
        if (screenshots.isNullOrEmpty()) return@LaunchedEffect
        val imageLoader = SingletonImageLoader.get(platformContext)
        val slots = Semaphore(SCREENSHOT_RATIO_CONCURRENCY)
        for (shot in screenshots) {
            if (ratios.containsKey(shot.url)) continue
            launch {
                val image = slots.withPermit {
                    withTimeoutOrNull(SCREENSHOT_RATIO_TIMEOUT_MS.milliseconds) {
                        imageLoader.execute(
                            ImageRequest.Builder(platformContext)
                                .data(shot.url)
                                .size(SCREENSHOT_RATIO_SAMPLE_PX)
                                .build()
                        ).image
                    }
                }
                ratios[shot.url] = if (image != null && image.width > 0 && image.height > 0) {
                    image.width.toFloat() / image.height
                } else {
                    screenshotAspectRatio(shot.orientation)
                }
            }
        }
    }
    return ratios
}
