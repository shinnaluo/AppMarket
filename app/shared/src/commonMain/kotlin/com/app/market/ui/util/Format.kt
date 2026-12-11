package com.app.market.ui.util

import androidx.compose.runtime.Composable
import com.app.market.domain.model.market.MarketAppInfo
import com.app.market.resources.Res
import com.app.market.resources.count_scale_1_threshold
import com.app.market.resources.count_scale_1_unit
import com.app.market.resources.count_scale_2_threshold
import com.app.market.resources.count_scale_2_unit
import com.app.market.resources.count_scale_3_threshold
import com.app.market.resources.count_scale_3_unit
import com.app.market.resources.install_count
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn
import kotlin.math.round
import kotlin.time.Clock
import org.jetbrains.compose.resources.stringResource
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** 大小标签：不足 1MB 用 B/KB，不足 1000MB 显示 "12.3MB"，否则 "1.5GB"；非正数返回空串。 */
fun formatSize(size: Long): String {
    if (size <= 0) return ""
    if (size < 1024) return "${size}B"
    if (size < 1024 * 1024) return "${size / 1024}KB"
    val mb = size / 1024.0 / 1024.0
    val scaledMb = round(mb * 10).toLong()
    if (scaledMb < 10_000) return "${scaledMb / 10}.${scaledMb % 10}MB"
    val scaledGb = round(mb / 1024 * 10).toLong()
    return "${scaledGb / 10}.${scaledGb % 10}GB"
}

private const val WAN = 10_000L
private const val YI = 100_000_000L

/**
 * 缩放计数并接上本地化的单位。阈值和单位都由资源给出，中文走「万 / 亿」，
 * 英文走「K / M / B」，各自保持本语言的进位习惯。
 */
internal fun scaledCount(count: Long, thresholds: List<Long>, units: List<String>): String {
    if (count <= 0) return ""
    var tier = -1
    for (index in thresholds.indices) {
        if (index < units.size && count >= thresholds[index]) tier = index else break
    }
    if (tier < 0) return count.toString()
    return oneDecimal(count, thresholds[tier]) + units[tier]
}

/** 人类可读的计数，带当前语言的单位；非正数返回空串。 */
@Composable
fun formatCount(count: Long): String = scaledCount(
    count,
    listOf(
        stringResource(Res.string.count_scale_1_threshold).toLongOrNull() ?: WAN,
        stringResource(Res.string.count_scale_2_threshold).toLongOrNull() ?: YI,
        stringResource(Res.string.count_scale_3_threshold).toLongOrNull() ?: YI,
    ),
    listOf(
        stringResource(Res.string.count_scale_1_unit),
        stringResource(Res.string.count_scale_2_unit),
        stringResource(Res.string.count_scale_3_unit),
    ),
)

/** 「今日」应用卡片副标题，优先展示商店分类和安装次数。 */
@Composable
fun MarketAppInfo.todayAppSummary(): String {
    val installs = formatCount(downloadCount)
        .takeIf(String::isNotBlank)
        ?.let { stringResource(Res.string.install_count, it) }
    return summaryJoin(category, installs, publisherName, packageName)
}

/** 分类 / 安装量两段拼成副标题，都缺时回落到发行方或包名。 */
internal fun summaryJoin(
    category: String,
    installs: String?,
    publisherName: String,
    packageName: String,
): String = buildList {
    category.trim().takeIf(String::isNotBlank)?.let(::add)
    installs?.takeIf(String::isNotBlank)?.let(::add)
}.joinToString(" | ").ifBlank { publisherName.ifBlank { packageName } }

/** 今日奖项标签：标题已经是应用名时不重复显示应用名。 */
fun todayAwardLabel(awardName: String, title: String, appName: String?): String {
    val normalizedTitle = title.trim()
    return if (normalizedTitle.isBlank() || normalizedTitle == appName?.trim()) {
        awardName
    } else {
        "$awardName · $normalizedTitle"
    }
}

/** 以 [unit] 为单位缩放并保留一位小数，整数时省略小数部分（5.0 -> "5"）。 */
private fun oneDecimal(value: Long, unit: Long): String {
    val scaled = round(value.toDouble() / unit * 10).toLong()
    return if (scaled % 10 == 0L) "${scaled / 10}" else "${scaled / 10}.${scaled % 10}"
}

@OptIn(ExperimentalTime::class)
fun localDateOf(epochMillis: Long): LocalDate =
    Instant.fromEpochMilliseconds(epochMillis).toLocalDateTime(TimeZone.currentSystemDefault()).date

@OptIn(ExperimentalTime::class)
fun currentLocalDate(): LocalDate = Clock.System.todayIn(TimeZone.currentSystemDefault())

/** "HH:mm" 时刻标签（系统时区）。 */
@OptIn(ExperimentalTime::class)
fun formatTimeHm(epochMillis: Long): String {
    val time = Instant.fromEpochMilliseconds(epochMillis).toLocalDateTime(TimeZone.currentSystemDefault()).time
    return "${time.hour.toString().padStart(2, '0')}:${time.minute.toString().padStart(2, '0')}"
}
