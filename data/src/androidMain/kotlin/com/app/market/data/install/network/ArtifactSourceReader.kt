package com.app.market.data.install.network

import com.app.market.data.install.DeltaFallbackBus
import com.app.market.data.install.DownloadRouteNotifier
import com.app.market.data.install.InstallPipelineException
import com.app.market.data.install.patch.DeltaPatchEngine
import com.app.market.data.install.storage.MediaStorePackageStore
import com.app.market.data.platform.debugLog
import com.app.market.data.platform.eventLog
import com.app.market.domain.model.install.InstallArtifact
import com.app.market.domain.model.install.InstallFailureCode
import com.app.market.domain.model.install.InstallSource
import com.app.market.domain.model.install.RouteSwitch
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.request
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLProtocol
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.io.IOException
import java.io.OutputStream
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

/** 暂存数据与远端不一致（Range 被拒 / 校验失败），需要清空重下。 */
private class StaleStagingException : Exception()

/** 服务器不认 Range（返回 200 或忽略区间）：本次起整进程降级为单连接下载。 */
private class SegmentUnsupportedException : Exception()

internal class ArtifactSourceReader(
    private val http: InstallHttpClient,
    private val packageStore: MediaStorePackageStore,
    private val deltaFallbacks: DeltaFallbackBus,
    private val routes: DownloadRoutePlanner,
    private val routeNotifier: DownloadRouteNotifier,
) {
    /**
     * 只要有一条线路明确不认 Range，就不再对后续包尝试分片——省掉每次探测的额外往返。
     * 进程内记忆即可，重启后重新探测。
     */
    @Volatile
    private var segmentUnsupported = false

    /**
     * 确保 [artifact] 完整落在 [target]（增量补丁暂存在 [patchTarget]）；已有字节走 Range 续传。
     * [onProgress] 同时回调已传输字节与当前分母——增量降级为全量时分母会从补丁大小切到整包大小。
     */
    suspend fun stage(
        artifact: InstallArtifact,
        target: File,
        patchTarget: File,
        onProgress: suspend (transferred: Long, total: Long) -> Unit,
    ) {
        when (val source = artifact.source) {
            is InstallSource.Remote -> stageRemote(source, target, artifact.size, artifact.checksum) { bytes ->
                onProgress(bytes, artifact.size)
            }

            is InstallSource.Delta -> stageDelta(source, artifact, target, patchTarget, onProgress)
            is InstallSource.Local -> Unit
        }
    }

    /** 将已暂存的 [staged]（本地源则直接读源）流拷贝到 [outputs]。 */
    suspend fun copyTo(
        artifact: InstallArtifact,
        staged: File?,
        outputs: List<OutputStream>,
        onBytes: suspend (Long) -> Unit = {},
    ) {
        when (val source = artifact.source) {
            is InstallSource.Local -> copyLocal(source, outputs, onBytes)
            else -> copyFile(
                staged ?: throw InstallPipelineException(
                    InstallFailureCode.STORAGE,
                    "Staged artifact ${artifact.name} is missing",
                ),
                outputs,
                onBytes,
            )
        }
    }

    /**
     * 依次尝试 [DownloadRoutePlanner] 给出的线路：一条失败就换下一条，全部失败才报错。
     * 这是「请求超时」这类反馈的正解——换线比加超时/加重复次数有效得多。
     */
    private suspend fun stageRemote(
        source: InstallSource.Remote,
        target: File,
        expectedSize: Long,
        checksum: String,
        onBytes: suspend (Long) -> Unit,
    ) {
        if (!source.url.startsWith("https://", ignoreCase = true)) {
            throw InstallPipelineException(InstallFailureCode.NETWORK, "Only HTTPS package URLs are allowed")
        }
        // 带鉴权头的地址（私有仓库）只能直连：不能把 token 交给第三方镜像
        val authenticated = source.headers.keys.any { it.equals("Authorization", ignoreCase = true) }
        val plan = if (authenticated) {
            listOf(DownloadRoute(DownloadRoutePlanner.DIRECT_ID, "直连", source.url, direct = true))
        } else {
            routes.plan(source.url)
        }
        var lastError: InstallPipelineException? = null
        plan.forEachIndexed { index, route ->
            // 第 2 条起才提示：第一条失败时用户看到的是「同一条线路重试」，说换线反而糊涂
            if (index > 0) {
                routeNotifier.emit(
                    RouteSwitch(
                        artifactName = target.name,
                        index = index + 1,
                        total = plan.size,
                        label = route.label,
                    ),
                )
            }
            try {
                attemptWithStaleRetry(
                    url = route.url,
                    headers = if (route.direct) source.headers else emptyMap(),
                    target = target,
                    expectedSize = expectedSize,
                    checksum = checksum,
                    onBytes = onBytes,
                )
                routes.reportSuccess(route.id)
                return
            } catch (error: CancellationException) {
                throw error
            } catch (_: StaleStagingException) {
                // 同一条线路连试两次数据都对不上：内容不可信，清干净换下一条
                target.delete()
                onBytes(0L)
                routes.reportFailure(route.id)
                lastError = InstallPipelineException(
                    InstallFailureCode.INTEGRITY,
                    "Checksum mismatch for ${target.name}",
                )
            } catch (error: InstallPipelineException) {
                routes.reportFailure(route.id)
                eventLog("Download") {
                    "artifact=${target.name} route=${route.label} code=${error.code.name} message=${error.message}"
                }
                lastError = error
                if (error.code == InstallFailureCode.INTEGRITY) {
                    // 坏数据必须清掉，否则下一条线路会接着续传
                    target.delete()
                    onBytes(0L)
                }
            }
        }
        throw lastError ?: InstallPipelineException(
            InstallFailureCode.NETWORK,
            "Package download failed",
        )
    }

    /** 单条线路：先试一次，暂存与远端不一致就清空重来一次。 */
    private suspend fun attemptWithStaleRetry(
        url: String,
        headers: Map<String, String>,
        target: File,
        expectedSize: Long,
        checksum: String,
        onBytes: suspend (Long) -> Unit,
    ) {
        try {
            stageRemoteAttempt(url, headers, target, expectedSize, checksum, onBytes)
        } catch (_: StaleStagingException) {
            target.delete()
            onBytes(0L)
            stageRemoteAttempt(url, headers, target, expectedSize, checksum, onBytes)
        }
    }

    /** 全新下载用滚动摘要；续传改为完成后整文件校验一次，避免恢复前先重放已下载的几百 MB。 */
    private suspend fun stageRemoteAttempt(
        url: String,
        headers: Map<String, String>,
        target: File,
        expectedSize: Long,
        checksum: String,
        onBytes: suspend (Long) -> Unit,
    ) {
        if (expectedSize in 1..<target.length()) throw StaleStagingException()
        val existing = target.takeIf { it.isFile }?.length() ?: 0L
        val verifiesChecksum = checksum.isNotBlank()
        // 分片是乱序写入，没法边下边滚动摘要：超过分片门槛的包改成下完整文件校验一次
        val rollingDigest = checksum.takeIf {
            verifiesChecksum && existing == 0L && expectedSize < SEGMENT_MIN_BYTES
        }?.let(::messageDigest)
        var transferred = existing
        if (existing > 0L) onBytes(existing)
        if (expectedSize <= 0L || transferred < expectedSize) {
            transferred = fetchRemote(url, headers, target, transferred, expectedSize, rollingDigest, onBytes)
        }
        if (expectedSize > 0L && transferred != expectedSize) {
            // 服务器「干净地」提前收尾（EOF 早于 Content-Length）属于链路截断，不是数据损坏。
            // 判成 INTEGRITY 会让上一层把已下载的字节全删掉：带鉴权的地址只有直连一条线路，
            // 一个几百 MB 的包在 90% 断流就等于白下，重试还得从 0 开始。
            throw InstallPipelineException(
                InstallFailureCode.NETWORK,
                "Download interrupted ${target.name}: $transferred/$expectedSize",
            )
        }
        if (!verifiesChecksum) return
        val digest = rollingDigest ?: messageDigest(checksum).also { streamThroughDigest(target, it) }
        if (!digestMatches(digest, checksum)) throw StaleStagingException()
    }

    private suspend fun fetchRemote(
        url: String,
        headers: Map<String, String>,
        target: File,
        offset: Long,
        expectedSize: Long,
        digest: MessageDigest?,
        onBytes: suspend (Long) -> Unit,
    ): Long {
        // 全新下载且包够大时走分片并发：单连接在国内网络下经常只有几百 KB/s，
        // 4 段并发能把这一个包的等待时间压到三分之一上下；服务器不认 Range 会自动退回单连接
        if (offset == 0L && digest == null && expectedSize >= SEGMENT_MIN_BYTES && !segmentUnsupported) {
            val ranges = splitToRanges(expectedSize, SEGMENT_MIN_PART_BYTES, SEGMENT_MAX_PARTS)
            if (ranges.size > 1) {
                try {
                    return fetchSegmented(url, headers, target, ranges, expectedSize, onBytes)
                } catch (_: SegmentUnsupportedException) {
                    segmentUnsupported = true
                    target.delete()
                }
            }
        }
        return try {
        http.client.prepareGet(url) {
            headers.forEach { (name, value) ->
                if (!name.equals(HttpHeaders.Host, ignoreCase = true) &&
                    !name.equals(HttpHeaders.ContentLength, ignoreCase = true) &&
                    !name.equals(HttpHeaders.Range, ignoreCase = true)
                ) {
                    header(name, value)
                }
            }
            header(HttpHeaders.AcceptEncoding, "identity")
            if (offset > 0L) header(HttpHeaders.Range, "bytes=$offset-")
        }.execute { response ->
            if (offset > 0L && response.status == HttpStatusCode.RequestedRangeNotSatisfiable) {
                // 服务器已无更多字节：大小未知视为已完整，否则按过期数据重来
                if (expectedSize <= 0L) return@execute offset
                throw StaleStagingException()
            }
            if (!response.status.isSuccess()) {
                throw InstallPipelineException(
                    InstallFailureCode.NETWORK,
                    "Package download failed: HTTP ${response.status.value}",
                )
            }
            if (response.request.url.protocol != URLProtocol.HTTPS) {
                throw InstallPipelineException(InstallFailureCode.NETWORK, "Package redirect left HTTPS")
            }
            // 服务器忽略 Range 返回全量：丢弃暂存重下
            if (offset > 0L && response.status != HttpStatusCode.PartialContent) throw StaleStagingException()
            // 回了 206 但起点不是我们要的位置（镜像把区间当摆设）：接着写就是错位数据
            if (offset > 0L) {
                val serverStart = contentRangeStart(response.headers[HttpHeaders.ContentRange])
                if (serverStart != null && serverStart != offset) throw StaleStagingException()
            }
            target.parentFile?.mkdirs()
            var transferred = offset
            FileOutputStream(target, offset > 0L).buffered(IO_BUFFER_SIZE).use { output ->
                val channel = response.bodyAsChannel()
                val buffer = ByteArray(IO_BUFFER_SIZE)
                while (true) {
                    coroutineContext.ensureActive()
                    val read = channel.readAvailable(buffer, 0, buffer.size)
                    if (read < 0) break
                    if (read == 0) continue
                    output.write(buffer, 0, read)
                    digest?.update(buffer, 0, read)
                    transferred += read
                    onBytes(transferred)
                }
            }
            transferred
        }
    } catch (error: InstallPipelineException) {
        throw error
    } catch (error: StaleStagingException) {
        throw error
    } catch (error: CancellationException) {
        throw error
    } catch (error: Throwable) {
        throw InstallPipelineException(
            InstallFailureCode.NETWORK,
            error.message ?: "Package download failed",
            error,
        )
    }

    }

    /** 把一个包按字节范围切成若干片并发拉取，全部落齐才算完成。 */
    private suspend fun fetchSegmented(
        url: String,
        headers: Map<String, String>,
        target: File,
        ranges: List<LongRange>,
        expectedSize: Long,
        onBytes: suspend (Long) -> Unit,
    ): Long = coroutineScope {
        target.parentFile?.mkdirs()
        // 分片是各自 seek 写同一文件，旧的半成品必须先清掉
        if (target.exists()) target.delete()
        val progress = LongArray(ranges.size)
        val progressLock = Mutex()
        val jobs = ranges.mapIndexed { index, range ->
            async(Dispatchers.IO) {
                downloadSegment(url, headers, target, range, index, progress, progressLock)
            }
        }
        val reporter = launch {
            var last = -1L
            while (true) {
                delay(SEGMENT_REPORT_INTERVAL_MS)
                val sum = progressLock.withLock { progress.sum() }
                if (sum != last) {
                    last = sum
                    onBytes(sum)
                }
            }
        }
        try {
            jobs.awaitAll()
        } catch (error: Throwable) {
            // 半途失败的文件中间是空洞：长度看着够、内容其实是空的，
            // 留着会被后续「按长度续传」当成有效数据，直接删干净重下
            if (error is CancellationException) {
                target.delete()
                throw error
            }
            if (error !is SegmentUnsupportedException) target.delete()
            throw error
        } finally {
            reporter.cancel()
        }
        val total = progressLock.withLock { progress.sum() }
        onBytes(total)
        if (total != expectedSize) {
            target.delete()
            throw InstallPipelineException(
                InstallFailureCode.INTEGRITY,
                "Incomplete artifact ${target.name}: $total/$expectedSize",
            )
        }
        total
    }

    /** 单分片下载：只写自己那段区间，失败按次数指数退避重试，有进展就从断点继续。 */
    private suspend fun downloadSegment(
        url: String,
        headers: Map<String, String>,
        target: File,
        range: LongRange,
        index: Int,
        progress: LongArray,
        progressLock: Mutex,
    ) {
        val length = range.last - range.first + 1
        var attempt = 0
        while (true) {
            try {
                val start = range.first + progressLock.withLock { progress[index] }
                http.client.prepareGet(url) {
                    headers.forEach { (name, value) ->
                        if (!name.equals(HttpHeaders.Host, ignoreCase = true) &&
                            !name.equals(HttpHeaders.ContentLength, ignoreCase = true) &&
                            !name.equals(HttpHeaders.Range, ignoreCase = true)
                        ) {
                            header(name, value)
                        }
                    }
                    header(HttpHeaders.AcceptEncoding, "identity")
                    header(HttpHeaders.Range, "bytes=$start-${range.last}")
                }.execute { response ->
                    if (response.status != HttpStatusCode.PartialContent) {
                        // 只有这两种说明「这条线路没法按区间取」：200 = 不认 Range（或忽略区间回全量），
                        // 416 = 区间越界、远端内容已经变了。
                        // 其余（429/5xx/401/403…）是服务端一次性的问题，必须当成可重试的失败：
                        // 4 路并发比单连接撞上 5xx 的概率高得多，判成「不支持分片」会让整个进程此后
                        // 都只能用单连接下载——一个 503 就让后面每个包都慢好几倍。
                        if (response.status == HttpStatusCode.OK ||
                            response.status == HttpStatusCode.RequestedRangeNotSatisfiable
                        ) {
                            throw SegmentUnsupportedException()
                        }
                        throw IOException("Segment $index failed: HTTP ${response.status.value}")
                    }
                    // 分片路径没有摘要可校验（GitHub 附件本来就不给 checksum），整包写坏也发现不了：
                    // 镜像要是不认起点、每段都从 0 开始回，文件长度照样等于整包、内容却是错位的。
                    // 起点对不上就当这条线路不支持 Range，退回单连接（单连接按总长度兜得住）。
                    val serverStart = contentRangeStart(response.headers[HttpHeaders.ContentRange])
                    if (serverStart != null && serverStart != start) throw SegmentUnsupportedException()
                    if (response.request.url.protocol != URLProtocol.HTTPS) {
                        throw InstallPipelineException(
                            InstallFailureCode.NETWORK,
                            "Package redirect left HTTPS",
                        )
                    }
                    val channel = response.bodyAsChannel()
                    val buffer = ByteArray(IO_BUFFER_SIZE)
                    RandomAccessFile(target, "rw").use { raf ->
                        var position = start
                        raf.seek(position)
                        while (position <= range.last) {
                            coroutineContext.ensureActive()
                            val want = minOf(buffer.size.toLong(), range.last - position + 1).toInt()
                            val read = channel.readAvailable(buffer, 0, want)
                            if (read < 0) break
                            if (read == 0) continue
                            raf.write(buffer, 0, read)
                            position += read
                            progressLock.withLock { progress[index] = position - range.first }
                        }
                    }
                }
                if (progressLock.withLock { progress[index] } >= length) return
                // 连接正常结束但没写满：当成一次可重试的失败，从已写位置继续
                throw IOException("Segment $index ended early")
            } catch (error: CancellationException) {
                throw error
            } catch (error: SegmentUnsupportedException) {
                throw error
            } catch (error: InstallPipelineException) {
                throw error
            } catch (error: Throwable) {
                attempt++
                if (attempt > SEGMENT_MAX_RETRIES) {
                    throw InstallPipelineException(
                        InstallFailureCode.NETWORK,
                        error.message ?: "Segment download failed",
                        error,
                    )
                }
                delay(SEGMENT_RETRY_DELAY_MS * attempt)
            }
        }
    }

    /**
     * 增量失败一律降级全量：缺 so、base APK 被 ROM 重打包、协议版本变更在真机上都是常态。
     * 网络/存储类失败不降级——全量同样会失败，且会丢掉已续传的补丁数据。
     */
    private suspend fun stageDelta(
        source: InstallSource.Delta,
        artifact: InstallArtifact,
        target: File,
        patchTarget: File,
        onProgress: suspend (transferred: Long, total: Long) -> Unit,
    ) {
        val baseApk = File(source.baseApkPath)
        if (baseApk.isFile && baseApk.canRead()) {
            // 合成产物已完整（进程重启后恢复）：进度直接记满
            if (isStagedComplete(target, artifact.size, artifact.checksum)) {
                patchTarget.delete()
                onProgress(source.patchSize.coerceAtLeast(0L), source.patchSize)
                return
            }
            val failure = try {
                synthesizeDelta(source, artifact, target, patchTarget, onProgress)
                return
            } catch (error: CancellationException) {
                throw error
            } catch (error: InstallPipelineException) {
                if (error.code != InstallFailureCode.INTEGRITY) throw error
                error
            }
            debugLog("DeltaPatch") { "Falling back to full download for ${artifact.name}: ${failure.message}" }
            deltaFallbacks.emit(artifact.name, failure.message.orEmpty())
        } else {
            debugLog("DeltaPatch") { "Base APK unreadable for ${artifact.name}, downloading full package" }
            deltaFallbacks.emit(artifact.name, "base APK unreadable")
        }
        // 只丢补丁：target 装的是上次降级留下的整包续传进度（合成走 .delta.tmp，不会是半成品）
        patchTarget.delete()
        onProgress(0L, artifact.size)
        stageRemote(source.full, target, artifact.size, artifact.checksum) { bytes ->
            onProgress(bytes, artifact.size)
        }
    }

    private suspend fun synthesizeDelta(
        source: InstallSource.Delta,
        artifact: InstallArtifact,
        target: File,
        patchTarget: File,
        onProgress: suspend (transferred: Long, total: Long) -> Unit,
    ) {
        stageRemote(source.patch, patchTarget, source.patchSize, source.patchChecksum) { bytes ->
            onProgress(bytes, source.patchSize)
        }
        val synthesized = File(target.parentFile, "${target.name}.delta.tmp")
        try {
            DeltaPatchEngine.synthesize(source, patchTarget, synthesized)
            verifySynthesized(synthesized, artifact)
            target.delete()
            if (!synthesized.renameTo(target)) {
                throw InstallPipelineException(InstallFailureCode.STORAGE, "Unable to finalize synthesized APK")
            }
        } finally {
            synthesized.delete()
        }
        patchTarget.delete()
    }

    private suspend fun isStagedComplete(target: File, size: Long, checksum: String): Boolean {
        if (size <= 0L || !target.isFile || target.length() != size) return false
        val digest = checksum.takeIf { it.isNotBlank() }?.let(::messageDigest) ?: return true
        streamThroughDigest(target, digest)
        return digestMatches(digest, checksum)
    }

    private suspend fun verifySynthesized(file: File, artifact: InstallArtifact) {
        if (artifact.size > 0L && file.length() != artifact.size) {
            throw InstallPipelineException(
                InstallFailureCode.INTEGRITY,
                "Incomplete artifact ${artifact.name}: ${file.length()}/${artifact.size}",
            )
        }
        val digest = artifact.checksum.takeIf { it.isNotBlank() }?.let(::messageDigest) ?: return
        streamThroughDigest(file, digest)
        if (!digestMatches(digest, artifact.checksum)) {
            throw InstallPipelineException(
                InstallFailureCode.INTEGRITY,
                "Checksum mismatch for ${artifact.name}",
            )
        }
    }

    private suspend fun streamThroughDigest(file: File, digest: MessageDigest) {
        try {
            file.inputStream().use { input ->
                val buffer = ByteArray(IO_BUFFER_SIZE)
                while (true) {
                    coroutineContext.ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
        } catch (error: IOException) {
            throw InstallPipelineException(
                InstallFailureCode.STORAGE,
                error.message ?: "Unable to read staged artifact",
                error,
            )
        }
    }

    private suspend fun copyLocal(
        source: InstallSource.Local,
        outputs: List<OutputStream>,
        onBytes: suspend (Long) -> Unit,
    ) = try {
        packageStore.openInput(source.uri).use { input ->
            val buffer = ByteArray(IO_BUFFER_SIZE)
            while (true) {
                coroutineContext.ensureActive()
                val read = input.read(buffer)
                if (read < 0) break
                outputs.forEach { it.write(buffer, 0, read) }
                onBytes(read.toLong())
            }
        }
    } catch (error: IOException) {
        throw InstallPipelineException(
            InstallFailureCode.STORAGE,
            error.message ?: "Unable to read saved package",
            error,
        )
    }

    private suspend fun copyFile(
        file: File,
        outputs: List<OutputStream>,
        onBytes: suspend (Long) -> Unit,
    ) = try {
        file.inputStream().use { input ->
            val buffer = ByteArray(IO_BUFFER_SIZE)
            while (true) {
                coroutineContext.ensureActive()
                val read = input.read(buffer)
                if (read < 0) break
                outputs.forEach { it.write(buffer, 0, read) }
                onBytes(read.toLong())
            }
        }
    } catch (error: IOException) {
        throw InstallPipelineException(
            InstallFailureCode.STORAGE,
            error.message ?: "Unable to stream staged artifact",
            error,
        )
    }

    private fun digestMatches(digest: MessageDigest, checksum: String): Boolean =
        digest.digest().joinToString("") { byte -> "%02x".format(byte) } == checksum.trim().lowercase()

    /**
     * `Content-Range: bytes 1024-2047/8192` → `1024`。
     * 缺失或格式不认识时返回 `null`：当作「服务端没说是哪一段」，不去误判成不匹配。
     */
    private fun contentRangeStart(header: String?): Long? {
        val value = header?.trim().orEmpty()
        if (!value.startsWith("bytes", ignoreCase = true)) return null
        val spec = value.substringAfter(' ', "").substringBefore('/')
        return spec.substringBefore('-').trim().toLongOrNull()
    }

    private fun messageDigest(checksum: String): MessageDigest = MessageDigest.getInstance(
        when (checksum.trim().length) {
            64 -> "SHA-256"
            40 -> "SHA-1"
            else -> "MD5"
        }
    )

    private companion object {
        const val IO_BUFFER_SIZE = 128 * 1024

        /** 小于这个体积不值得切分：多开连接的头开销比省下的时间还多。 */
        const val SEGMENT_MIN_BYTES = 6L * 1024 * 1024

        /** 单片下限，保证每片都有足够字节摊薄握手成本。 */
        const val SEGMENT_MIN_PART_BYTES = 2L * 1024 * 1024

        /** 并发分片数：4 段在多数国内链路上已接近带宽上限，再多容易被限速。 */
        const val SEGMENT_MAX_PARTS = 4

        const val SEGMENT_MAX_RETRIES = 3
        const val SEGMENT_RETRY_DELAY_MS = 700L
        const val SEGMENT_REPORT_INTERVAL_MS = 120L
    }
}

/** 把 [size] 字节切成连续区间：片数受 [maxPartCount] 与 [minPartSize] 约束，余数分给靠前的分片。 */
private fun splitToRanges(size: Long, minPartSize: Long, maxPartCount: Int): List<LongRange> {
    require(size >= 1) { "size must be >= 1, passed: $size" }
    require(minPartSize >= 1) { "minPartSize must be >= 1, passed: $minPartSize" }
    require(maxPartCount >= 1) { "maxPartCount must be >= 1, passed: $maxPartCount" }
    val minParts = (size + minPartSize - 1) / minPartSize
    val partCount = minOf(maxPartCount.toLong(), minParts).toInt().coerceAtLeast(1)
    val idealPartSize = size / partCount
    val remainder = size % partCount
    val ranges = ArrayList<LongRange>(partCount)
    var start = 0L
    for (index in 0 until partCount) {
        val end = start + idealPartSize - 1 + if (index < remainder) 1L else 0L
        ranges.add(start..end)
        start = end + 1
    }
    return ranges
}
