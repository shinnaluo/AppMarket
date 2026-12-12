package com.app.market.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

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

object AppShapes {
    /** 普通卡片、浮层、弹层 */
    val Card = RoundedCornerShape(AppCorners.Card)

    /** 小提示条、内嵌小块 */
    val Small = RoundedCornerShape(AppCorners.Tag)

    /** 胶囊：筛选芯片、来源选择 */
    val Pill = RoundedCornerShape(AppCorners.Pill)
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
            maxLines = 1,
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
@Composable
fun ErrorLine(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.footnote1,
        color = MiuixTheme.colorScheme.error,
        modifier = modifier.fillMaxWidth().padding(vertical = 8.dp),
    )
}
