package com.app.market.data.platform

import kotlin.concurrent.Volatile

/** 诊断日志开关，由 composition root 打开；关闭时消息 lambda 不求值。 */
object DebugLogging {
    @Volatile
    var enabled: Boolean = false
}

expect fun writeDebugLog(tag: String, message: String)

inline fun debugLog(tag: String, message: () -> String) {
    if (DebugLogging.enabled) writeDebugLog(tag, message())
}


/**
 * 运行日志：release 也记录，用来回答「卡在验证」「下载失败」这类非崩溃问题。
 *
 * 和 [writeDebugLog] 分开：调试日志只在 debuggable 包打开，运行日志始终落盘，
 * 但只记关键节点（换线、失败原因），不写每个进度回调，避免放大 IO。
 */
expect fun writeEventLog(tag: String, message: String)

/** 读最近 [maxLines] 行，供设置页展示/复制。 */
expect fun readEventLog(maxLines: Int): String

expect fun clearEventLog()

fun eventLog(tag: String, message: () -> String) {
    runCatching { writeEventLog(tag, message()) }
}
