package com.app.market.ui.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.market.domain.model.market.AppSource
import com.app.market.resources.Res
import com.app.market.resources.search_source_active
import com.app.market.resources.search_source_order
import com.app.market.resources.search_source_order_summary
import com.app.market.ui.component.CardSegmentContainer
import com.app.market.ui.component.DragHandle
import com.app.market.ui.component.MarketScaffold
import com.app.market.ui.component.PageVerticalPadding
import com.app.market.ui.util.appSourceLabel
import com.app.market.viewmodel.UpdatesViewModel
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import kotlin.math.roundToInt

/**
 * 搜索来源排序独立页。
 *
 * 排序列表原先内嵌在设置页的搜索卡片里，占掉一整段高度，把搜索相关开关挤到下面；拆成独立页后
 * 设置页只留一行入口，排序本身也有整屏高度可用，长按拖动的命中区域更大。
 * 顺序仍然同步到搜索框右侧的来源选择器，点击行即切换当前来源。
 */
@Composable
fun SearchSourceScreen(
    viewModel: UpdatesViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val order by viewModel.searchSourceOrder.collectAsStateWithLifecycle()
    val active by viewModel.searchSource.collectAsStateWithLifecycle()
    SearchSourceContent(
        order = order,
        active = active,
        onSelect = viewModel::setSearchSource,
        onMove = { from, to -> viewModel.moveSearchSource(from, to) },
        onBack = onBack,
        modifier = modifier,
    )
}

@Composable
private fun SearchSourceContent(
    order: List<AppSource>,
    active: AppSource,
    onSelect: (AppSource) -> Unit,
    onMove: (Int, Int) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val layoutDirection = LocalLayoutDirection.current
    // 独立页高度充裕，行高从设置页的 44dp 放到 56dp，长按拖动更容易命中，也不容易误触切换来源
    val rowHeight: Dp = 56.dp
    val rowHeightPx = with(LocalDensity.current) { rowHeight.toPx() }
    var draggingIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }

    MarketScaffold(
        title = stringResource(Res.string.search_source_order),
        onBack = onBack,
        modifier = modifier,
    ) { innerPadding, backdropModifier, scrollBehavior ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .then(backdropModifier)
                .scrollEndHaptic()
                .overScrollVertical()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                start = innerPadding.calculateStartPadding(layoutDirection) + 12.dp,
                end = innerPadding.calculateEndPadding(layoutDirection) + 12.dp,
                top = innerPadding.calculateTopPadding() + PageVerticalPadding,
                bottom = innerPadding.calculateBottomPadding() + PageVerticalPadding,
            ),
        ) {
            item(key = "summary") {
                Text(
                    text = stringResource(Res.string.search_source_order_summary),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 8.dp),
                )
            }
            item(key = "sources") {
                CardSegmentContainer(isFirst = true, isLast = true, horizontalPadding = 0.dp) {
                    order.forEachIndexed { index, source ->
                        val isDragging = draggingIndex == index
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(rowHeight)
                                .zIndex(if (isDragging) 1f else 0f)
                                .graphicsLayer { translationY = if (isDragging) dragOffset else 0f }
                                .pointerInput(order) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            draggingIndex = index
                                            dragOffset = 0f
                                        },
                                        onDrag = { change, amount ->
                                            change.consume()
                                            dragOffset += amount.y
                                        },
                                        onDragEnd = {
                                            val shift = (dragOffset / rowHeightPx).roundToInt()
                                            draggingIndex = null
                                            dragOffset = 0f
                                            if (shift != 0) {
                                                onMove(index, (index + shift).coerceIn(0, order.lastIndex))
                                            }
                                        },
                                        onDragCancel = {
                                            draggingIndex = null
                                            dragOffset = 0f
                                        },
                                    )
                                }
                                .clickable { onSelect(source) }
                                .padding(horizontal = 16.dp),
                        ) {
                            Text(
                                text = appSourceLabel(source),
                                style = MiuixTheme.textStyles.body1,
                                modifier = Modifier.weight(1f),
                            )
                            if (source == active) {
                                Text(
                                    text = stringResource(Res.string.search_source_active),
                                    style = MiuixTheme.textStyles.footnote1,
                                    fontWeight = FontWeight.Bold,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                            }
                            DragHandle(
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.padding(start = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}