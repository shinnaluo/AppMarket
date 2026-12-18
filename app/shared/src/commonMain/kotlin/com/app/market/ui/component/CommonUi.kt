package com.app.market.ui.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.app.market.resources.Res
import com.app.market.resources.error_detail_hide
import com.app.market.resources.error_detail_show
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlinx.coroutines.delay

/**
 * 圆角只有三档：卡片 16 / 小标签 8 / 胶囊 100。
 *
 * 以前每个页面各写 22dp、14dp、12dp、5dp 的魔法值，同一类元素在不同页面圆角不一样；
 * 现在组件的 `cornerRadius: Dp` 参数取 [AppCorners]，`Shape` 参数取 [AppShapes]，
 * 需要新档位先在这里加，不要在调用处写数字。
 */
object AppCorners {
    /** 卡片、浮层、输入框 */
    val Card = 16.dp

    /** 小标签、缩略图角标、内嵌小块 */
    val Tag = 8.dp

    /** 胶囊：按钮、筛选芯片、来源选择 */
    val Pill = 100.dp
}

/**
 * 间距只有这几档：4 / 8 / 12 / 16 / 24。
 *
 * 页面里大量出现 6、10、14、18、20 这类「就近取整」的魔法数字，同类元素在不同页面
 * 差两三个 dp，看起来就是「没对齐」。新写的布局从这里取，别在调用处写数字。
 */
object AppSpacing {
    /** 图标与文字、标题与副标题之间的紧凑间距 */
    val Tight = 4.dp

    /** 列表项之间、卡片内元素之间的默认间距 */
    val Stack = 8.dp

    /** 小标签 / 徽标的内边距 */
    val ChipHorizontal = 12.dp
    val ChipVertical = 8.dp

    /** 卡片内边距 */
    val Card = 16.dp

    /** 区块之间 */
    val Section = 24.dp
}

object AppShapes {
    /** 普通卡片、浮层、弹层 */
    val Card = RoundedCornerShape(AppCorners.Card)

    /** 正圆：圆形图标底、取消按钮、头像 */
    val Circle = CircleShape

    /** 小提示条、内嵌小块 */
    val Small = RoundedCornerShape(AppCorners.Tag)

    /** 胶囊：筛选芯片、来源选择 */
    val Pill = RoundedCornerShape(AppCorners.Pill)
}

/**
 * 不跟主题走的两个语义色。
 *
 * 评分星标不能跟主色（会被主题改成绿/蓝），删除条必须是警示红；
 * 以前这两处直接写 `Color(0x…)`，散在业务文件里，改主题时容易漏。
 */
object AppColors {
    /** 评分星标 */
    val Star = Color(0xFFFFC100)

    /** 破坏性操作（滑动删除底条） */
    val Danger = Color(0xFFE5484D)
}

/**
 * 一行横向滚动的芯片条。
 *
 * 分组芯片以前用 FlowRow 自动折行：攒到七八个分组就折出三四排，把导入页顶部撑得老高，
 * 往下看列表要先滚过一整屏芯片。改成固定一行、超出的横向滑。
 */
@Composable
fun ChipStrip(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/**
 * 统一的筛选芯片。
 *
 * 之前 SearchScreen、GithubForkPane 各写了一份 `FilterChip`，内外边距还不一样，
 * 现在只有这一份。
 */
@Composable
fun SelectChip(
    text: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .background(
                color = if (active) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.surfaceContainer,
                shape = AppShapes.Pill,
            )
            .clickable(interactionSource = null, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 5.dp),
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
            color = if (active) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface,
            // 分组名可以随便起，芯片只占一行：超长就省略，别把芯片撑成两行高
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 列表右侧的类型标识：APK / 模块 / HA / 其他。
 *
 * 只占一个 pill，不进点击区域，避免和右侧按钮抢手势。
 */
@Composable
fun TypeTag(
    text: String,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
) {
    Box(
        modifier = modifier
            .background(
                color = if (highlighted) {
                    MiuixTheme.colorScheme.primary
                } else {
                    MiuixTheme.colorScheme.surfaceContainer
                },
                shape = AppShapes.Pill,
            )
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote1,
            color = if (highlighted) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
        )
    }
}

/**
 * 统一的「什么都没有」状态：整宽居中、灰色一句说明。
 *
 * 对齐应用更新页原来的整屏居中样式，GitHub / Fork 之前那种左上角贴边的灰字都改成这个。
 */
@Composable
fun EmptyHint(
    text: String,
    modifier: Modifier = Modifier,
    verticalPadding: Int = 48,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = verticalPadding.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * 空状态卡：圆形浅底 + 对勾 + 标题 + 说明，用在「检查完没有更新」这类整页空白处，
 * 免得页面上只剩一行灰字。
 */
@Composable
fun EmptyStateCard(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    action: (@Composable () -> Unit)? = null,
) {
    Card(modifier = modifier.fillMaxWidth()) {
        val accent = MiuixTheme.colorScheme.primary
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(26.dp)) {
                    val path = Path().apply {
                        moveTo(size.width * 0.16f, size.height * 0.54f)
                        lineTo(size.width * 0.40f, size.height * 0.78f)
                        lineTo(size.width * 0.84f, size.height * 0.26f)
                    }
                    drawPath(
                        path = path,
                        color = accent,
                        style = Stroke(
                            width = size.minDimension * 0.12f,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )
                }
            }
            Text(
                text = title,
                style = MiuixTheme.textStyles.title4,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    textAlign = TextAlign.Center,
                )
            }
            action?.invoke()
        }
    }
}

/** 列表里的小胶囊主按钮：GitHub 列表的「更新」原来手写 Box，现在走 AppButton 一套。 */
@Composable
fun PrimaryPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    AppButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        cornerRadius = AppCorners.Pill,
        minWidth = 0.dp,
        minHeight = 28.dp,
        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        colors = ButtonDefaults.buttonColorsPrimary(),
    )
}
/**
 * 统一错误行：整宽、红色 footnote1、左右 20dp。
 *
 * 以前 Fork 卡是「红字 + 下面四个按钮」、GitHub 卡是另一套字号缩进、
 * 设置页校验结果又是蓝字，同一类失败在三个页面三种长相。
 * 现在所有「这句操作失败了」都走这里，颜色也只认主题的 error。
 */
/** 一行错误文案；给了 [detail] 时可以在下面展开原始报错（可选中复制）。 */
@Composable
fun ErrorLine(
    text: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
) {
    Column(modifier = modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.error,
        )
        ErrorDetailToggle(detail = detail, fallbackText = text)
    }
}

/**
 * 「详情 / 收起」开关：错误提示越来越友好，但把原始异常全吞了，
 * 遇到「下载失败」这种只说结论的提示用户没法反馈什么。这里把原文附在下面。
 */
@Composable
fun ErrorDetailToggle(
    detail: String?,
    modifier: Modifier = Modifier,
    fallbackText: String = "",
) {
    val raw = detail?.trim().orEmpty()
    if (raw.isEmpty() || raw == fallbackText.trim()) return
    var expanded by remember(raw) { mutableStateOf(false) }
    Column(modifier = modifier) {
        Text(
            text = stringResource(if (expanded) Res.string.error_detail_hide else Res.string.error_detail_show),
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.primary,
            modifier = Modifier
                .clickable(interactionSource = null, indication = null) { expanded = !expanded }
                .padding(top = 4.dp, bottom = 2.dp),
        )
        if (expanded) {
            SelectionContainer {
                Text(
                    text = raw,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

/**
 * 拖动排序手柄：三根短线。
 *
 * 设置页原来用一个 20sp 的 "≡" 文本，字形随字体变、基线还会被行高顶偏；
 * 这里按 14dp 画三根线，粗细和间距与 Miuix 图标一致。
 */
@Composable
fun DragHandle(
    color: Color,
    modifier: Modifier = Modifier,
    width: Dp = 14.dp,
    height: Dp = 12.dp,
) {
    Canvas(modifier.size(width = width, height = height)) {
        val stroke = size.height / 9f
        val inset = stroke / 2f
        listOf(0.15f, 0.5f, 0.85f).forEach { fraction ->
            val y = size.height * fraction
            drawLine(
                color = color,
                start = Offset(inset, y),
                end = Offset(size.width - inset, y),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
    }
}

/** 操作提示条的存活时间：够看完一行短句，又不至于一直挂在页面顶部。 */
internal const val MESSAGE_AUTO_DISMISS_MS = 4_500L

/**
 * 底部浮层提示（[HintBus]/[HintHost]）的存活时间。
 *
 * 比 [MESSAGE_AUTO_DISMISS_MS] 短：页面内提示条占的是标题下方的位置，看慢一点没关系；
 * 而浮层压在内容之上，停留越久越挡视线，所以收得更快。
 */
internal const val HINT_AUTO_DISMISS_MS = 2_600L

/**
 * 操作提示条的自动收尾。
 *
 * 这里的 message 都是「刚才这次操作的结果」（已导出到…、已排队 3 个、仓库格式不对），
 * 以前三个页面都只写不清，提示会一直挂在标题下面被误读成当前状态；统一走这个副作用收掉。
 */
@Composable
internal fun MessageAutoDismiss(
    message: String?,
    onDismiss: () -> Unit,
    durationMs: Long = MESSAGE_AUTO_DISMISS_MS,
) {
    LaunchedEffect(message, durationMs) {
        if (message == null) return@LaunchedEffect
        delay(durationMs)
        onDismiss()
    }
}
