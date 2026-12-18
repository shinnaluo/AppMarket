package com.app.market.data.platform

import android.util.Log
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

actual fun writeDebugLog(tag: String, message: String) {
    Log.i(tag, message)
}

/** 运行日志落盘器：追加写 `files/run.log`，超过上限只保留尾部。 */
object RunLogFile {
    private const val FILE_NAME = "run.log"
    private const val MAX_BYTES = 192L * 1024
    private const val KEEP_BYTES = 96L * 1024

    private val lock = Any()

    // 以前是 `SimpleDateFormat` 字段，而 `format()` 写在 synchronized 外面：
    // SimpleDateFormat 不是线程安全的（内部共用一个 Calendar / DigitList），检测协程、下载协程
    // 和 UI 线程同时写日志时时间戳会互相踩，实测 8 线程各写各的时间戳，360 万次里 236 万次是错的。
    // DateTimeFormatter 是不可变对象，天生可并发，且格式化不再需要占锁。
    private val stamp = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss.SSS", Locale.US)

    @Volatile
    private var dir: File? = null

    fun init(filesDir: File) {
        dir = filesDir
    }

    private fun file(): File? = dir?.let { File(it, FILE_NAME) }

    fun write(tag: String, message: String) {
        val target = file() ?: return
        val line = "${stamp.format(LocalDateTime.now())} $tag $message\n"
        synchronized(lock) {
            runCatching {
                target.parentFile?.mkdirs()
                if (target.exists() && target.length() > MAX_BYTES) trim(target)
                target.appendText(line, Charsets.UTF_8)
            }
        }
    }

    fun tail(maxLines: Int): String {
        val target = file() ?: return ""
        return synchronized(lock) {
            runCatching {
                if (!target.exists()) return ""
                val lines = target.readLines(Charsets.UTF_8)
                lines.takeLast(maxLines).joinToString("\n")
            }.getOrDefault("")
        }
    }

    fun clear() {
        val target = file() ?: return
        synchronized(lock) { runCatching { if (target.exists()) target.delete() } }
    }

    /** 只留尾部：整份重写比逐行删更省事，日志也就几十上百 KB。 */
    private fun trim(target: File) {
        val bytes = target.readBytes()
        if (bytes.size <= KEEP_BYTES) return
        val cut = bytes.size - KEEP_BYTES.toInt()
        // 按字节数切很容易落在某行中间、甚至切在 UTF-8 多字节字符里，日志开头就成了半截乱码。
        // 往后挪到下一个换行再写回；整段都没有换行时退回原位置。
        var start = cut
        while (start < bytes.size && bytes[start] != '\n'.code.toByte()) start++
        if (start >= bytes.size) start = cut else start++
        target.writeBytes(bytes.copyOfRange(start, bytes.size))
    }
}

actual fun writeEventLog(tag: String, message: String) {
    RunLogFile.write(tag, message)
    Log.i(tag, message)
}

actual fun readEventLog(maxLines: Int): String = RunLogFile.tail(maxLines)

actual fun clearEventLog() = RunLogFile.clear()
