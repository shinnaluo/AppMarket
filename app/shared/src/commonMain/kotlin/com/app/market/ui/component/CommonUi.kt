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
 * 全局圆角档位。以前每个页面各写一个 14dp / 50 的魔法值，
 * 卡片、浮层、胶囊现在都从这里取，改一处全站一致。
 */
object AppShapes {
    /** 普通卡片 */
    val Card = RoundedCornerShape(16.dp)

    /** 浮层、弹层 */
    val Popup = RoundedCornerShape(14.dp)

    /** 小提示条、内嵌小块 */
    val Small = RoundedCornerShape(12.dp)

    /** 胶囊：筛选芯片、来源选择 */
    val Pill = RoundedCornerShape(50)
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
        cornerRadius = 100.dp,
        minWidth = 0.dp,
        minHeight = 28.dp,
        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        colors = ButtonDefaults.buttonColorsPrimary(),
    )
}