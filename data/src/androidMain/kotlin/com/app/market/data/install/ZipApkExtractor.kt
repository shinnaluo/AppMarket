package com.app.market.data.install

import java.io.File
import java.util.zip.ZipFile

/**
 * 有些 Release 只上传了 zip（里面装着 apk），直接按下载流交给安装器会一路失败：
 * 校验说「不是有效的安装包」，用户只能自己去解压再装。这里在暂存完成后就地解包，
 * 让后面的校验、安装会话、保存副本都拿到真正的 APK。
 */
internal object ZipApkExtractor {
    /** 单个 apk 最多 300MB，既挡住 zip bomb，也足够覆盖正常的应用包。 */
    private const val MAX_APK_BYTES = 300L * 1024L * 1024L
    private const val MIN_APK_BYTES = 512L * 1024L

    /** ZIP 的本地文件头是 "PK\u0003\u0004"；只认这个，避免把别的格式误判成压缩包。 */
    fun looksLikeZip(file: File): Boolean = runCatching {
        if (!file.isFile || file.length() < 4) return false
        val head = ByteArray(4)
        file.inputStream().use { stream ->
            if (stream.read(head) < 4) return false
        }
        head[0] == 0x50.toByte() && head[1] == 0x4B.toByte() &&
            head[2] == 0x03.toByte() && head[3] == 0x04.toByte()
    }.getOrDefault(false)

    /**
     * 解出压缩包里第一个像样的 APK 到 [dest]。
     *
     * 「像样」的判定：`.apk` 结尾、不是目录、不小于 [MIN_APK_BYTES]（GitHub Release 里
     * 偶尔会附一个几百字节的占位 apk）。成功返回 true，并把 [source] 的扩展名视为可替换。
     */
    fun extractFirstApk(source: File, dest: File): Boolean = runCatching {
        ZipFile(source).use { zip ->
            val candidates = zip.entries().asSequence()
                .filter { !it.isDirectory && it.name.endsWith(".apk", ignoreCase = true) }
                .filter { it.size <= 0L || it.size in MIN_APK_BYTES..MAX_APK_BYTES }
                .toList()
            // .apks / .xapk 这类分卷包里有多个 apk（base + split），挑其中一个装上去必然缺资源，
            // 所以只有一个 apk 时才认定这是「zip 套 apk」，多包一律保持原样交给上层报错。
            val entry = candidates.singleOrNull() ?: return false
            if (entry.size > MAX_APK_BYTES) return false
            dest.parentFile?.mkdirs()
            var written = 0L
            zip.getInputStream(entry).use { input ->
                dest.outputStream().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        written += read
                        if (written > MAX_APK_BYTES) {
                            dest.delete()
                            return false
                        }
                        output.write(buffer, 0, read)
                    }
                }
            }
            written >= MIN_APK_BYTES
        }
    }.getOrDefault(false)
}