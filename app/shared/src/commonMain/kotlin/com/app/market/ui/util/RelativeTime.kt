package com.app.market.ui.util

import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * 「3 分钟前检查 / 7 小时前检查 / 2 天前检查」。
 *
 * 应用更新页和 GitHub 更新页都要显示「数据是什么时候拉的」，格式必须一致，
 * 所以不再各自写一份私有实现。
 */
@OptIn(ExperimentalTime::class)
fun relativeCheckedAt(atMillis: Long): String {
    if (atMillis <= 0L) return "还没检查过"
    val diff = (Clock.System.now().toEpochMilliseconds() - atMillis).coerceAtLeast(0L)
    val minutes = diff / 60_000
    return when {
        minutes < 1 -> "刚刚检查"
        minutes < 60 -> "${minutes} 分钟前检查"
        minutes < 60 * 24 -> "${minutes / 60} 小时前检查"
        else -> "${minutes / (60 * 24)} 天前检查"
    }
}