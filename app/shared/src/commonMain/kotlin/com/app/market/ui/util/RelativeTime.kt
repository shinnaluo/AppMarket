package com.app.market.ui.util

import com.app.market.resources.Res
import org.jetbrains.compose.resources.stringResource
import com.app.market.resources.checked_days_ago
import com.app.market.resources.checked_hours_ago
import com.app.market.resources.checked_just_now
import com.app.market.resources.checked_minutes_ago
import com.app.market.resources.checked_never
import androidx.compose.runtime.Composable

import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * 「3 分钟前检查 / 7 小时前检查 / 2 天前检查」。
 *
 * 应用更新页和 GitHub 更新页都要显示「数据是什么时候拉的」，格式必须一致，
 * 所以不再各自写一份私有实现。
 */
@OptIn(ExperimentalTime::class)
@Composable
fun relativeCheckedAt(atMillis: Long): String {
    if (atMillis <= 0L) return stringResource(Res.string.checked_never)
    val diff = (Clock.System.now().toEpochMilliseconds() - atMillis).coerceAtLeast(0L)
    val minutes = diff / 60_000
    return when {
        minutes < 1 -> stringResource(Res.string.checked_just_now)
        minutes < 60 -> stringResource(Res.string.checked_minutes_ago, minutes)
        minutes < 60 * 24 -> stringResource(Res.string.checked_hours_ago, minutes / 60)
        else -> stringResource(Res.string.checked_days_ago, minutes / (60 * 24))
    }
}