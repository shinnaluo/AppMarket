package com.app.market.ui.screen

import com.app.market.resources.load_more_failed_retry
import com.app.market.resources.add_tracking
import com.app.market.resources.archived
import com.app.market.resources.check_apk
import com.app.market.resources.filter_recent_30
import com.app.market.resources.github_search_count
import com.app.market.resources.github_search_empty_hint
import com.app.market.resources.github_searching
import com.app.market.resources.has_apk
import com.app.market.resources.lang_all
import com.app.market.resources.lang_value
import com.app.market.resources.load_more
import com.app.market.resources.loading
import com.app.market.resources.looks_like_app
import com.app.market.resources.no_apk
import com.app.market.resources.querying
import com.app.market.resources.search_history_hint
import com.app.market.resources.showing_count
import com.app.market.resources.tracked
import com.app.market.resources.updated_at

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.app.market.domain.model.download.DownloadState
import com.app.market.domain.model.market.MarketAppInfo
import com.app.market.resources.Res
import com.app.market.resources.retry
import com.app.market.resources.cancel
import com.app.market.resources.clear_history
import com.app.market.resources.nav_search
import com.app.market.resources.no_results
import com.app.market.resources.open
import com.app.market.resources.reserve
import com.app.market.resources.search_hint
import com.app.market.resources.search_history
import com.app.market.resources.update
import com.app.market.ui.component.AppCompactButton
import com.app.market.ui.component.AppSpacing
import com.app.market.ui.component.AdaptiveTopAppBar
import com.app.market.ui.component.AppRow
import com.app.market.ui.component.AppTextButton
import com.app.market.ui.component.LoadingBox
import com.app.market.ui.component.PageVerticalPadding
import com.app.market.ui.component.SelectChip
import com.app.market.ui.component.blur.BlurredBar
import com.app.market.ui.component.blur.rememberBlurBackdrop
import com.app.market.ui.model.AppActionKind
import com.app.market.ui.util.installActionText
import com.app.market.ui.util.rememberIsWideScreen
import com.app.market.viewmodel.SearchUiState
import com.app.market.viewmodel.SearchViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import com.app.market.resources.search_other_sources
import com.app.market.resources.search_other_sources_probing
import org.jetbrains.compose.resources.stringResource
import com.app.market.ui.util.appSourceLabel
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Close
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import kotlin.math.roundToInt
import com.app.market.ui.component.AppShapes

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun SearchTab(
    viewModel: SearchViewModel,
    githubViewModel: com.app.market.viewmodel.GithubDiscoverViewModel,
    bottomPadding: Dp,
    onOpenDetail: (MarketAppInfo) -> Unit,
    isCurrentPage: Boolean = true,
    focusRequestId: Int = 0,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val downloadStates = viewModel.downloadStates.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()

    // Infinite scroll: fire on entering the bottom zone; distinctUntilChanged stops a stale "at bottom"
    // from re-firing after a new search.
    LaunchedEffect(listState) {
        snapshotFlow {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            lastVisible >= 0 && info.totalItemsCount > 0 && lastVisible >= info.totalItemsCount - 3
        }
            .distinctUntilChanged()
            .collect { atBottom -> if (atBottom) viewModel.loadMore() }
    }
    // Reset scroll to top on every completed search (epoch changes even for a same-keyword re-search).
    LaunchedEffect(state.searchEpoch) {
        if (state.searchEpoch > 0) listState.scrollToItem(0)
    }

    val scrollBehavior = MiuixScrollBehavior()
    val isWideScreen = rememberIsWideScreen()
    // 大标题折叠时把搜索框上方 12dp 收到 0；宽屏顶栏不折叠，恒为 0
    val collapsingTopPadding = Modifier.collapsingTopPadding(
        max = if (isWideScreen) 0.dp else 12.dp,
        fraction = { scrollBehavior.state.collapsedFraction },
    )
    var searchExpanded by remember { mutableStateOf(false) }
    var sourceMenuOpen by remember { mutableStateOf(false) }
    // GitHub 源跟着偏好走：以前是 rememberSaveable，冷启动就回落成商店源
    val githubMode by viewModel.githubMode.collectAsStateWithLifecycle()
    val githubState by githubViewModel.uiState.collectAsStateWithLifecycle()
    val githubHistory by githubViewModel.history.collectAsStateWithLifecycle()
    val searchSourceOrder by viewModel.searchSourceOrder.collectAsStateWithLifecycle()
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    var handledFocusRequestId by remember { mutableIntStateOf(focusRequestId) }

    // GitHub 源的搜索也写同一份历史，切回商店源时重新读一次，免得历史栏还是旧的
    LaunchedEffect(githubMode) {
        if (!githubMode) viewModel.refreshHistory()
    }

    LaunchedEffect(focusRequestId) {
        if (isCurrentPage && focusRequestId != handledFocusRequestId) {
            handledFocusRequestId = focusRequestId
            searchExpanded = true
            // Let InputField apply its expanded state before requesting focus. This is required by
            // its Android 8 focus workaround, which temporarily disables the collapsed text field.
            withFrameNanos { }
            focusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    // A search is "active" when the field is actually focused or a keyword is present (e.g. searched
    // via a history chip, which does not focus the field). Using the real focus state (not the
    // sticky `searchExpanded`, which only flips true on focus gain) keeps the cancel button and the
    // Back gating from sticking after focus is lost.
    // 只有一个输入框，但两个来源各有各的搜索词。以前输入框死绑商店的 keyword，
    // 切到 GitHub 源时它显示的还是上一个商店词，和下面的 GitHub 结果对不上
    val queryText = if (githubMode) githubState.query else state.keyword
    val searchActive = isFocused || queryText.isNotEmpty()
    val dismissSearchInput: () -> Unit = {
        focusManager.clearFocus()
        keyboardController?.hide()
    }
    val cancelSearch: () -> Unit = {
        if (githubMode) githubViewModel.clearSearch() else viewModel.clearSearch()
        searchExpanded = false
        dismissSearchInput()
    }

    // While a search is active, Back clears it first (taking priority over the pager's
    // back-to-home handler); only once there is no active search does Back fall through.
    val backState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = backState,
        isBackEnabled = isCurrentPage && searchActive,
        onBackCompleted = cancelSearch,
    )

    val backdrop = rememberBlurBackdrop()
    val blurActive = backdrop != null
    val barColor = if (blurActive) Color.Transparent else MiuixTheme.colorScheme.surface

    Scaffold(
        topBar = {
            BlurredBar(backdrop = backdrop, blurActive = blurActive) {
                AdaptiveTopAppBar(
                    title = stringResource(Res.string.nav_search),
                    color = barColor,
                    scrollBehavior = scrollBehavior,
                    bottomContent = {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp)
                                .padding(bottom = 6.dp).then(collapsingTopPadding),
                        ) {
                            val currentSource = state.source
                            // 来源与取消都收进输入框右端：自带清空图标被 trailingIcon 顶替，不会再叠在一起
                            InputField(
                                query = queryText,
                                // 输入进哪个源，就写哪个源的词：GitHub 源以前只在按搜索时抄一次，
                                // 打字过程中界面上「查询中」的判定读的是另一份状态
                                onQueryChange = { value ->
                                    if (githubMode) {
                                        githubViewModel.setQuery(value)
                                    } else {
                                        viewModel.setKeyword(value)
                                    }
                                },
                                onSearch = {
                                    if (githubMode) {
                                        githubViewModel.searchQuery(queryText)
                                    } else {
                                        viewModel.runSearch()
                                    }
                                    dismissSearchInput()
                                },
                                expanded = searchExpanded,
                                onExpandedChange = { searchExpanded = it },
                                label = stringResource(Res.string.search_hint),
                                interactionSource = interactionSource,
                                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                                trailingIcon = {
                                    // 内边距交给这里控制：不贴圆角，来源和叉之间留 8dp
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(start = 8.dp, end = 16.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .clip(AppShapes.Pill)
                                                .clickable(interactionSource = null, indication = null) {
                                                    // 打开来源小卡片时先收键盘，避免遮住列表下半截
                                                    dismissSearchInput()
                                                    sourceMenuOpen = true
                                                }
                                                .padding(horizontal = 2.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = if (githubMode) "GitHub" else appSourceLabel(currentSource),
                                                style = MiuixTheme.textStyles.footnote1,
                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.widthIn(max = 52.dp),
                                            )
                                            Spacer(Modifier.width(1.dp))
                                            DownChevron(
                                                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                                modifier = Modifier.size(9.dp),
                                            )
                                        }
                                        if (searchActive) {
                                            Spacer(Modifier.width(8.dp))
                                            SearchCancelDot(onClick = cancelSearch)
                                        }
                                    }
                                },
                            )
                            if (sourceMenuOpen) {
                                // 小卡片贴在来源名下面，宽度固定，点空白处即收起
                                Popup(
                                    alignment = Alignment.TopEnd,
                                    onDismissRequest = { sourceMenuOpen = false },
                                    properties = PopupProperties(focusable = true),
                                ) {
                                    // 菜单贴右边缘固定 12dp：以前跟着「取消点」在 36/12 之间切，打开瞬间会横跳一格
                                    Column(
                                        modifier = Modifier
                                            .padding(top = 46.dp, end = 12.dp)
                                            .width(128.dp)
                                            .shadow(8.dp, AppShapes.Card)
                                            .clip(AppShapes.Card)
                                            .background(MiuixTheme.colorScheme.surface)
                                            .padding(vertical = 4.dp),
                                    ) {
                                        val githubEnabled by githubViewModel.enabled.collectAsStateWithLifecycle()
                                        if (githubEnabled) SourceMenuItem(
                                            label = "GitHub",
                                            active = githubMode,
                                            onClick = {
                                                sourceMenuOpen = false
                                                viewModel.setGithubMode(true)
                                            },
                                        )
                                        searchSourceOrder.forEach { source ->
                                            SourceMenuItem(
                                                label = appSourceLabel(source),
                                                active = !githubMode && source == currentSource,
                                                onClick = {
                                                    sourceMenuOpen = false
                                                    viewModel.setGithubMode(false)
                                                    viewModel.setSearchSource(source)
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    },
                )
            }
        },
    ) { innerPadding ->
        val backdropModifier = if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier
        val contentPadding = PaddingValues(
            start = 12.dp,
            end = 12.dp,
            top = innerPadding.calculateTopPadding() + PageVerticalPadding,
            bottom = bottomPadding + PageVerticalPadding,
        )
        Box(Modifier.fillMaxHeight()) {
            if (githubMode) {
                GithubSearchResults(
                    state = githubState,
                    contentPadding = contentPadding,
                    modifier = Modifier.fillMaxSize().then(backdropModifier),
                    onTrack = githubViewModel::track,
                    onLoadMore = githubViewModel::loadMore,
                    onCheckApk = githubViewModel::checkApk,
                    onApkOnlyChange = githubViewModel::setApkOnly,
                    onRecentOnlyChange = githubViewModel::setRecentOnly,
                    onLanguageCycle = githubViewModel::cycleLanguage,
                    history = githubHistory,
                    onHistoryPick = {
                        // 输入框跟着历史走，切回商店源时看得见刚搜过什么
                        viewModel.setKeyword(it)
                        githubViewModel.searchQuery(it)
                    },
                    onHistoryRemove = githubViewModel::removeHistory,
                )
            } else Crossfade(
                targetState = state.loading && state.results.isEmpty(),
                modifier = Modifier
                    .fillMaxSize()
                    .then(backdropModifier),
                label = "search",
            ) { fullScreenLoading ->
                if (fullScreenLoading) {
                    LoadingBox(Modifier.fillMaxSize().padding(contentPadding))
                } else {
                    SearchResultsList(
                        state = state,
                        listState = listState,
                        downloadStates = downloadStates,
                        contentPadding = contentPadding,
                        scrollBehavior = scrollBehavior,
                        viewModel = viewModel,
                        onSearchHistory = { item ->
                            viewModel.searchWith(item)
                            dismissSearchInput()
                        },
                        onOpenDetail = onOpenDetail,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
/** 顶部留白按 [fraction] 从 [max] 收到 0，在布局阶段求值，组合不订阅折叠进度。 */
private fun Modifier.collapsingTopPadding(max: Dp, fraction: () -> Float): Modifier = layout { measurable, constraints ->
    val extra = (max.toPx() * (1f - fraction())).roundToInt().coerceAtLeast(0)
    val placeable = measurable.measure(constraints.offset(vertical = -extra))
    layout(placeable.width, placeable.height + extra) {
        placeable.place(0, extra)
    }
}

@Composable
private fun SearchResultsList(
    state: SearchUiState,
    listState: LazyListState,
    downloadStates: State<Map<String, DownloadState>>,
    contentPadding: PaddingValues,
    scrollBehavior: ScrollBehavior,
    viewModel: SearchViewModel,
    onSearchHistory: (String) -> Unit,
    onOpenDetail: (MarketAppInfo) -> Unit,
) {
    val installText = installActionText()
    val updateText = stringResource(Res.string.update)
    val openText = stringResource(Res.string.open)
    val reserveText = stringResource(Res.string.reserve)
    val noResults = stringResource(Res.string.no_results)
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .scrollEndHaptic()
            .overScrollVertical()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = contentPadding,
    ) {
        // Compact spinner only for a re-search (results present) — a fresh search uses the centered
        // full-screen one; the gate also prevents a stray spinner mid-Crossfade (loading true, no results).
        if (state.loading && state.results.isNotEmpty()) item(key = "loading") { LoadingBox() }
        if (state.errorMessage.isNotEmpty()) {
            item(key = "error") {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        state.errorMessage,
                        color = MiuixTheme.colorScheme.onErrorContainer,
                    )
                    // 超时/断网时以前只有一行红字，得自己再敲一遍关键词；给一条就地重试
                    AppTextButton(
                        text = stringResource(Res.string.retry),
                        onClick = { viewModel.runSearch() },
                    )
                }
            }
        } else if (state.showNoResults) {
            item(key = "empty") {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                    Text(
                        noResults,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    // 当前源没有不等于全网没有：小众包常常只在一家商店上架，
                    // 这里把「别家有几条」直接摆出来，点一下就切源重搜，省得用户自己挨个试
                    when {
                        state.probingOtherSources -> Text(
                            stringResource(Res.string.search_other_sources_probing),
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(top = 10.dp),
                        )
                        state.otherSourceHits.isNotEmpty() -> {
                            Text(
                                stringResource(Res.string.search_other_sources),
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.padding(top = 10.dp, bottom = 6.dp),
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                state.otherSourceHits.forEach { (source, count) ->
                                    AppCompactButton(
                                        text = "${appSourceLabel(source)} · $count",
                                        onClick = { viewModel.setSearchSource(source) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 空闲态常驻一张卡：有记录就列最近 10 条，没有也给一句说明，页面上不再是一大片空白
        if (state.results.isEmpty() && state.keyword.isBlank()) {
            item(key = "history") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(Res.string.search_history),
                                style = MiuixTheme.textStyles.title4,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            if (state.history.isNotEmpty()) {
                                Text(
                                    text = stringResource(Res.string.clear_history),
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .clip(AppShapes.Pill)
                                        .clickable(
                                            interactionSource = null,
                                            indication = null,
                                            onClick = viewModel::clearHistory,
                                        )
                                        .padding(horizontal = AppSpacing.ChipHorizontal, vertical = AppSpacing.ChipVertical),
                                )
                            }
                        }
                        if (state.history.isEmpty()) {
                            Text(
                                text = stringResource(Res.string.search_history_hint),
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 14.dp),
                            )
                        } else {
                            state.history.take(20).forEachIndexed { index, item ->
                                if (index > 0) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(start = 16.dp)
                                            .height(1.dp)
                                            .background(MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.15f)),
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(interactionSource = null, indication = null) { onSearchHistory(item) }
                                        .padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = item,
                                        style = MiuixTheme.textStyles.body1,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Icon(
                                        imageVector = MiuixIcons.Close,
                                        contentDescription = null,
                                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        modifier = Modifier
                                            .clip(AppShapes.Pill)
                                            .clickable(
                                                interactionSource = null,
                                                indication = null,
                                                onClick = { viewModel.removeHistory(item) },
                                            )
                                            .padding(6.dp)
                                            .size(14.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        items(state.results, key = { it.app.packageName }) { item ->
            val app = item.app
            val packageName = app.packageName
            val downloadState by remember(packageName) {
                derivedStateOf { downloadStates.value[packageName] }
            }
            AppRow(
                app = app,
                modifier = Modifier.animateItem(placementSpec = null),
                actionText = when (item.actionKind) {
                    AppActionKind.INSTALL -> installText
                    AppActionKind.UPDATE -> updateText
                    AppActionKind.OPEN -> openText
                    AppActionKind.RESERVE -> reserveText
                },
                actionKind = item.actionKind,
                downloadState = downloadState,
                onOpenDetail = { onOpenDetail(app) },
                onAction = { viewModel.onAction(item) },
                onResumeDownload = { viewModel.download(app, item.actionKind == AppActionKind.UPDATE) },
                onInstallDownloaded = viewModel::installDownloaded,
                onCancel = viewModel::cancelDownload,
                showSearchTags = true,
            )
        }

        // 应用搜索结果：底部给一个「加载更多 / 重试」入口。
        // 无限滚动只在「重新进入底部」时触发一次，滚到底后失败或没触发就再也不会重来，
        // 页面上又没有任何可点的东西——历史版本页早就同时给了错误文案和重试按钮。
        if (state.hasMore && !state.loading && state.results.isNotEmpty()) {
            item(key = "loadmore") {
                if (state.loadingMore) {
                    LoadingBox()
                } else {
                    Text(
                        text = if (state.loadMoreFailed) {
                            stringResource(Res.string.load_more_failed_retry)
                        } else {
                            stringResource(Res.string.load_more)
                        },
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = FontWeight.Bold,
                        color = if (state.loadMoreFailed) {
                            MiuixTheme.colorScheme.error
                        } else {
                            MiuixTheme.colorScheme.primary
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.loadMore() }
                            .padding(vertical = 12.dp),
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

/** 来源浮层里的一行：选中项用主色加粗，其余常规色。 */
@Composable
private fun SourceMenuItem(label: String, active: Boolean, onClick: () -> Unit) {
    Text(
        text = label,
        style = MiuixTheme.textStyles.body2,
        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
        color = if (active) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
        maxLines = 1,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(interactionSource = null, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
    )
}


/** GitHub 源的结果列表：仓库卡 + 加入更新跟踪 + 加载更多。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GithubSearchResults(
    state: com.app.market.viewmodel.GithubDiscoverUiState,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    onTrack: (com.app.market.domain.model.github.GithubRepoSummary) -> Unit,
    onLoadMore: () -> Unit,
    onCheckApk: (com.app.market.domain.model.github.GithubRepoSummary) -> Unit,
    onApkOnlyChange: (Boolean) -> Unit,
    onRecentOnlyChange: (Boolean) -> Unit,
    onLanguageCycle: () -> Unit,
    history: List<String>,
    onHistoryPick: (String) -> Unit,
    onHistoryRemove: (String) -> Unit,
) {
    val visible = state.visible
    val filtering = state.apkOnly || state.recentOnly || state.language.isNotBlank()
    LazyColumn(
        modifier = modifier,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
          Column(Modifier.fillMaxWidth()) {
            Text(
                text = when {
                    state.loading && state.items.isEmpty() -> stringResource(Res.string.github_searching)
                    state.message != null -> state.message.orEmpty()
                    state.items.isEmpty() -> stringResource(Res.string.github_search_empty_hint)
                    else -> stringResource(Res.string.github_search_count, state.items.size)
                },
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            )
            // 空结果时先铺最近搜过的仓库关键词，省得每次重打
            if (state.items.isEmpty() && state.query.isBlank() && history.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 6.dp),
                ) {
                    history.take(12).forEach { keyword ->
                        SelectChip(
                            text = keyword,
                            active = false,
                            onClick = { onHistoryPick(keyword) },
                        )
                    }
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 2.dp),
            ) {
                SelectChip(stringResource(Res.string.has_apk), state.apkOnly, onClick = { onApkOnlyChange(!state.apkOnly) })
                SelectChip(stringResource(Res.string.filter_recent_30), state.recentOnly, onClick = { onRecentOnlyChange(!state.recentOnly) })
                SelectChip(
                    text = if (state.language.isBlank()) {
                            stringResource(Res.string.lang_all)
                        } else {
                            stringResource(Res.string.lang_value, state.language)
                        },
                    active = state.language.isNotBlank(),
                    onClick = { onLanguageCycle() },
                )
                if (filtering) {
                    Text(
                        text = stringResource(Res.string.showing_count, visible.size, state.items.size),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 2.dp, top = 4.dp),
                    )
                }
            }
          }
        }
        items(visible, key = { it.fullName }) { repo ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(text = repo.fullName, style = MiuixTheme.textStyles.body1, fontWeight = FontWeight.Bold)
                    if (repo.description.isNotBlank()) {
                        Text(
                            text = repo.description,
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 2,
                        )
                    }
                    Text(
                        text = listOfNotNull(
                            "★ ${repo.stars}",
                            repo.language.takeIf { it.isNotBlank() },
                            repo.updatedAt.takeIf { it.isNotBlank() }?.let { stringResource(Res.string.updated_at, it) },
                            if (repo.archived) stringResource(Res.string.archived) else null,
                            if (repo.looksLikeApp) stringResource(Res.string.looks_like_app) else null,
                        ).joinToString(" · "),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (repo.fullName in state.tracked) {
                            stringResource(Res.string.tracked)
                        } else {
                            stringResource(Res.string.add_tracking)
                        },
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = FontWeight.Bold,
                        color = if (repo.fullName in state.tracked) {
                            MiuixTheme.colorScheme.onSurfaceVariantSummary
                        } else {
                            MiuixTheme.colorScheme.primary
                        },
                        modifier = Modifier
                            .clickable(enabled = repo.fullName !in state.tracked) { onTrack(repo) }
                            .padding(top = 4.dp),
                    )
                    // 只留 UiState.hasApk 一份判定，别在 UI 里再写一遍同样的兜底
                    val known = state.hasApk(repo)
                    Text(
                        text = when {
                            repo.fullName !in state.apkState && !repo.hasApk -> stringResource(Res.string.check_apk)
                            repo.fullName in state.apkState && state.apkState[repo.fullName] == null -> stringResource(Res.string.querying)
                            known -> stringResource(Res.string.has_apk)
                            else -> stringResource(Res.string.no_apk)
                        },
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier
                            .clickable(enabled = state.apkState[repo.fullName] == null) { onCheckApk(repo) }
                            .padding(top = 4.dp),
                    )
                    }
                }
            }
        }
        if (state.hasMore) {
            item {
                Text(
                    text = if (state.loading) stringResource(Res.string.loading) else stringResource(Res.string.load_more),
                    style = MiuixTheme.textStyles.footnote1,
                    fontWeight = FontWeight.Bold,
                    color = MiuixTheme.colorScheme.primary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !state.loading) { onLoadMore() }
                        .padding(vertical = 12.dp),
                )
            }
        }
    }
}

/**
 * 输入框内的取消：灰色圆点里一个叉，替代原来贴在右边的「取消」文字。
 * 清空关键字、收起键盘、退出搜索态。
 */
@Composable
private fun SearchCancelDot(onClick: () -> Unit) {
    val dotColor = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.42f)
    val crossColor = MiuixTheme.colorScheme.surface
    // 视觉还是 20dp 的圆点，但点击区放大到 36dp，避免清空关键字时点不中
    Box(
        modifier = Modifier
            .size(36.dp)
            .clickable(interactionSource = null, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(20.dp).clip(CircleShape)) {
            drawCircle(color = dotColor, radius = size.minDimension / 2f)
            val arm = size.minDimension * 0.22f
            val stroke = size.minDimension * 0.1f
            drawLine(crossColor, Offset(center.x - arm, center.y - arm), Offset(center.x + arm, center.y + arm), strokeWidth = stroke, cap = StrokeCap.Round)
            drawLine(crossColor, Offset(center.x + arm, center.y - arm), Offset(center.x - arm, center.y + arm), strokeWidth = stroke, cap = StrokeCap.Round)
        }
    }
}

/** 自绘的下拉箭头：比矢量图标小尺寸下更干净，不会被裁出毛刺。 */
@Composable
private fun DownChevron(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val stroke = size.width * 0.16f
        drawLine(tint, Offset(size.width * 0.1f, size.height * 0.34f), Offset(size.width * 0.5f, size.height * 0.68f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(tint, Offset(size.width * 0.5f, size.height * 0.68f), Offset(size.width * 0.9f, size.height * 0.34f), strokeWidth = stroke, cap = StrokeCap.Round)
    }
}
