package com.app.market.platform

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.Inflater

/**
 * 只读远程 APK 的 AndroidManifest.xml，不把整包下来。
 *
 * 思路：HTTP Range 取 zip 尾部（EOCD + 中央目录）→ 找到 AndroidManifest.xml 的
 * 压缩数据区间 → 只取那几 KB → Inflater 解压 → 解析二进制 XML，读出 package /
 * versionCode / versionName。一次检查从「几十兆下载」降到「几十 KB」。
 *
 * 任何一步对不上（服务端不支持 Range、zip64、数据异常、解析失败）都返回 null，
 * 调用方照旧走整包下载，保证结果正确。
 */
internal object ApkRemoteManifest {

    private const val TAIL_BYTES = 256 * 1024
    private const val MAX_CD_BYTES = 4 * 1024 * 1024
    private const val MAX_ENTRY_BYTES = 8 * 1024 * 1024

    /** 读不到就返回 null，异常一律吞掉由调用方兜底。 */
    fun read(url: String, headers: Map<String, String>): ApkManifestInfo? = runCatching {
        val total = totalSize(url, headers) ?: return null
        if (total <= 32) return null
        val tailLen = minOf(total, TAIL_BYTES.toLong()).toInt()
        val tailStart = total - tailLen
        val tail = fetch(url, headers, tailStart, total - 1) ?: return null
        if (tail.size < 22) return null
        val eocd = findEocd(tail) ?: return null
        val cdSize = u32(tail, eocd + 12)
        val cdOffset = u32(tail, eocd + 16)
        if (cdSize <= 0 || cdOffset <= 0) return null
        if (cdSize > MAX_CD_BYTES || cdOffset + cdSize > total) return null

        val cd: ByteArray = if (cdOffset >= tailStart) {
            val from = (cdOffset - tailStart).toInt()
            val to = (cdOffset - tailStart + cdSize).toInt()
            if (to > tail.size) return null
            tail.copyOfRange(from, to)
        } else {
            fetch(url, headers, cdOffset, cdOffset + cdSize - 1) ?: return null
        }

        val entry = findManifestEntry(cd) ?: return null
        val (method, compressedSize, localOffset) = entry
        if (compressedSize <= 0 || compressedSize > MAX_ENTRY_BYTES) return null

        val localHeader = fetch(url, headers, localOffset, localOffset + 29) ?: return null
        if (localHeader.size < 30 || u32(localHeader, 0) != 0x04034b50L) return null
        val nameLen = u16(localHeader, 26)
        val extraLen = u16(localHeader, 28)
        val dataStart = localOffset + 30 + nameLen + extraLen
        val raw = fetch(url, headers, dataStart, dataStart + compressedSize - 1) ?: return null
        val manifest = when (method) {
            0 -> raw
            8 -> inflate(raw) ?: return null
            else -> return null
        }
        parseManifest(manifest)
    }.getOrNull()

    // ---------------------------------------------------------------- 网络

    private fun totalSize(url: String, headers: Map<String, String>): Long? {
        val conn = open(url, headers + ("Range" to "bytes=0-0"))
        return try {
            val code = conn.responseCode
            when (code) {
                206 -> conn.getHeaderField("Content-Range")
                    ?.substringAfter('/', "-1")?.trim()?.toLongOrNull()
                200 -> null // 服务端不认 Range，交回整包下载
                else -> null
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun fetch(url: String, headers: Map<String, String>, start: Long, end: Long): ByteArray? {
        if (start < 0 || end < start) return null
        val conn = open(url, headers + ("Range" to "bytes=$start-$end"))
        return try {
            if (conn.responseCode != 206) return null
            val expected = end - start + 1
            conn.inputStream.use { input ->
                val out = ByteArrayOutputStream(expected.toInt())
                input.copyTo(out, 64 * 1024)
                val bytes = out.toByteArray()
                if (bytes.size.toLong() != expected) null else bytes
            }
        } finally {
            conn.disconnect()
        }
    }

    /** 手动跟 302（GitHub 资产会跳到 S3 / CDN），保证每跳都带上 Range。
     *  跳到别的域名时不再带 Authorization：S3 预签名地址带了鉴权头会直接 400。 */
    private fun open(url: String, headers: Map<String, String>): HttpURLConnection {
        var current = URL(url)
        var currentHeaders = headers
        repeat(6) {
            val conn = current.openConnection() as HttpURLConnection
            conn.connectTimeout = 12_000
            conn.readTimeout = 20_000
            conn.instanceFollowRedirects = false
            currentHeaders.forEach { (k, v) -> conn.setRequestProperty(k, v) }
            val code = conn.responseCode
            if (code in 300..399) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) error("重定向地址为空")
                val next = URL(current, location)
                if (next.host != current.host) {
                    currentHeaders = headers.filterKeys { it.equals("Range", true) || it.equals("User-Agent", true) }
                }
                current = next
            } else {
                return conn
            }
        }
        error("重定向过多")
    }

    // ---------------------------------------------------------------- zip

    private fun findEocd(bytes: ByteArray): Int? {
        var i = bytes.size - 22
        val floor = maxOf(0, bytes.size - 22 - 65_535)
        while (i >= floor) {
            if (u32(bytes, i) == 0x06054b50L) return i
            i--
        }
        return null
    }

    private data class Entry(val method: Int, val compressedSize: Long, val localOffset: Long)

    private fun findManifestEntry(cd: ByteArray): Entry? {
        var p = 0
        while (p + 46 <= cd.size) {
            if (u32(cd, p) != 0x02014b50L) return null
            val method = u16(cd, p + 10)
            val compressed = u32(cd, p + 20)
            val nameLen = u16(cd, p + 28)
            val extraLen = u16(cd, p + 30)
            val commentLen = u16(cd, p + 32)
            val local = u32(cd, p + 42)
            if (p + 46 + nameLen > cd.size) return null
            val name = String(cd, p + 46, nameLen, Charsets.UTF_8)
            if (name == "AndroidManifest.xml") return Entry(method, compressed, local)
            p += 46 + nameLen + extraLen + commentLen
        }
        return null
    }

    private fun inflate(raw: ByteArray): ByteArray? = runCatching {
        val inflater = Inflater(true)
        try {
            inflater.setInput(raw)
            val out = ByteArrayOutputStream(raw.size * 8)
            val buffer = ByteArray(16 * 1024)
            while (!inflater.finished()) {
                val n = inflater.inflate(buffer)
                if (n == 0) break
                out.write(buffer, 0, n)
            }
            out.toByteArray().takeIf { it.isNotEmpty() }
        } finally {
            inflater.end()
        }
    }.getOrNull()

    // ---------------------------------------------------------- 二进制 XML

    private fun parseManifest(bytes: ByteArray): ApkManifestInfo? {
        if (bytes.size < 8) return null
        if (u16(bytes, 0) != 0x0003) return null
        var p = u16(bytes, 2)
        var pool: List<String>? = null
        while (p + 8 <= bytes.size) {
            val type = u16(bytes, p)
            val headerSize = u16(bytes, p + 2)
            val size = u32(bytes, p + 4).toInt()
            if (size <= 0 || p + size > bytes.size) return null
            when (type) {
                0x0001 -> pool = readStringPool(bytes, p)
                0x0102 -> {
                    val strings = pool ?: return null
                    var nameIndex = u32(bytes, p + 20).toInt()
                    var name = strings.getOrNull(nameIndex).orEmpty()
                    // 个别打包器把节点名放在 headerSize 之后，兜底再读一次
                    if (name.isBlank()) {
                        nameIndex = u32(bytes, p + headerSize + 4).toInt()
                        name = strings.getOrNull(nameIndex).orEmpty()
                    }
                    if (name == "manifest") return readManifestAttributes(bytes, p, headerSize, strings)
                }
            }
            p += size
        }
        return null
    }

    private fun readStringPool(bytes: ByteArray, start: Int): List<String> {
        val headerSize = u16(bytes, start + 2)
        val count = u32(bytes, start + 8).toInt()
        val flags = u32(bytes, start + 16).toInt()
        val stringsStart = u32(bytes, start + 20).toInt()
        val utf8 = flags and 0x100 != 0
        val offsets = start + headerSize
        val result = ArrayList<String>(count)
        for (i in 0 until count) {
            val offset = u32(bytes, offsets + i * 4).toInt()
            var pos = start + stringsStart + offset
            if (pos < 0 || pos >= bytes.size) {
                result.add("")
                continue
            }
            result.add(
                if (utf8) readUtf8(bytes, pos) else readUtf16(bytes, pos),
            )
        }
        return result
    }

    private fun readUtf8(bytes: ByteArray, start: Int): String {
        var pos = start
        // 字符数（跳过）+ 字节数
        var len = bytes[pos].toInt() and 0xFF
        if (len and 0x80 != 0) {
            len = ((len and 0x7F) shl 8) or (bytes[pos + 1].toInt() and 0xFF)
            pos += 2
        } else {
            pos += 1
        }
        var byteLen = bytes[pos].toInt() and 0xFF
        if (byteLen and 0x80 != 0) {
            byteLen = ((byteLen and 0x7F) shl 8) or (bytes[pos + 1].toInt() and 0xFF)
            pos += 2
        } else {
            pos += 1
        }
        if (byteLen <= 0 || pos + byteLen > bytes.size) return ""
        return String(bytes, pos, byteLen, Charsets.UTF_8)
    }

    private fun readUtf16(bytes: ByteArray, start: Int): String {
        var pos = start
        var len = u16(bytes, pos)
        if (len and 0x8000 != 0) {
            len = ((len and 0x7FFF) shl 16) or u16(bytes, pos + 2)
            pos += 4
        } else {
            pos += 2
        }
        if (len <= 0 || pos + len * 2 > bytes.size) return ""
        return String(bytes, pos, len * 2, Charsets.UTF_16LE)
    }

    private fun readManifestAttributes(
        bytes: ByteArray,
        chunkStart: Int,
        headerSize: Int,
        strings: List<String>,
    ): ApkManifestInfo? {
        val ext = chunkStart + headerSize
        val attributeStart = u16(bytes, ext + 8)
        val attributeSize = u16(bytes, ext + 10).coerceAtLeast(20)
        val attributeCount = u16(bytes, ext + 12)
        var p = ext + attributeStart
        var packageName = ""
        var versionCode = 0L
        var versionName = ""
        for (index in 0 until attributeCount) {
            if (p + 20 > bytes.size) break
            val nameIndex = u32(bytes, p + 4).toInt()
            val rawIndex = u32(bytes, p + 8).toInt()
            val dataType = bytes[p + 15].toInt() and 0xFF
            val data = u32(bytes, p + 16).toInt()
            val name = strings.getOrNull(nameIndex).orEmpty()
            when (name) {
                "package" -> packageName = when {
                    rawIndex in strings.indices -> strings[rawIndex]
                    dataType == 0x03 -> strings.getOrNull(data).orEmpty()
                    else -> ""
                }
                "versionCode" -> if (dataType == 0x10 || dataType == 0x11) versionCode = data.toLong() and 0xFFFFFFFFL
                "versionName" -> versionName = when {
                    rawIndex in strings.indices -> strings[rawIndex]
                    dataType == 0x03 -> strings.getOrNull(data).orEmpty()
                    else -> ""
                }
            }
            p += attributeSize
        }
        if (packageName.isBlank()) return null
        return ApkManifestInfo(packageName = packageName, versionCode = versionCode, versionName = versionName)
    }

    // ---------------------------------------------------------------- 小工具

    private fun u16(bytes: ByteArray, offset: Int): Int {
        if (offset < 0 || offset + 2 > bytes.size) return 0
        return (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)
    }

    private fun u32(bytes: ByteArray, offset: Int): Long {
        if (offset < 0 || offset + 4 > bytes.size) return -1L
        return ((bytes[offset].toLong() and 0xFF)) or
            ((bytes[offset + 1].toLong() and 0xFF) shl 8) or
            ((bytes[offset + 2].toLong() and 0xFF) shl 16) or
            ((bytes[offset + 3].toLong() and 0xFF) shl 24)
    }
}