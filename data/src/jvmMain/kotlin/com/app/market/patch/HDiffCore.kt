package com.app.market.patch

// 增量补丁的对外入口：分格式选择、并行分块、zstd 解压。
// 具体的位流/容器编解码在 HDiffFormats.kt，classic 格式在 HDiffClassic.kt。

import java.io.File
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future

internal const val COVER_CHUNK = 256 * 1024
internal const val NORM_READ_CHUNK = 64 * 1024

object HDiffCore {

    /** 全堆版本：单元测试与小数据用；生产走 [applyFiles]。 */
    fun apply(patch: ByteArray, old: ByteArray, zstd: ZstdDecoder): ByteArray {
        val out = applyBufs(Buf.wrap(patch), Buf.wrap(old), zstd) { _, size ->
            if (size > Int.MAX_VALUE) fail("buffer too large: $size")
            Buf.allocate(size.toInt())
        }
        return out.toByteArray()
    }

    /** 映射文件版本：堆占用与 APK 大小无关；临时文件挂在 [outputFile] 同目录。 */
    fun applyFiles(patchFile: File, oldFile: File, outputFile: File) {
        val dir = outputFile.parentFile ?: fail("output file has no parent directory")
        MappedBufAllocator(dir, outputFile.name).use { alloc ->
            val patch = alloc.mapFile(patchFile, patchFile.length(), readOnly = true)
            val old = alloc.mapFile(oldFile, oldFile.length(), readOnly = true)
            val out = applyBufs(patch, old, ZstdPure) { name, size ->
                if (name == "out") alloc.mapFile(outputFile, size, readOnly = false)
                else alloc.temp(name, size)
            }
            out.buf.force()
        }
    }

    /** OPPO file-by-file patches carry standard HDIFF13 sections compressed with zlib. */
    fun applyClassicFiles(patchFile: File, oldFile: File, outputFile: File) {
        val dir = outputFile.parentFile ?: fail("output file has no parent directory")
        MappedBufAllocator(dir, outputFile.name).use { allocator ->
            val patch = allocator.mapFile(patchFile, patchFile.length(), readOnly = true)
            val old = if (oldFile.length() == 0L) {
                Buf.allocate(0)
            } else {
                allocator.mapFile(oldFile, oldFile.length(), readOnly = true)
            }
            val out = applyClassicBufs(patch, old) { name, size ->
                when {
                    size < 0L || size > Int.MAX_VALUE -> fail("HDIFF13 buffer too large: $size")
                    size == 0L -> Buf.allocate(0)
                    name == "out" -> allocator.mapFile(outputFile, size, readOnly = false)
                    else -> allocator.temp("hdiff13-$name", size)
                }
            }
            out.buf.force()
        }
    }

    private fun applyBufs(patch: Buf, old: Buf, zstd: ZstdDecoder, alloc: (String, Long) -> Buf): BufSink {
        val h = parseContainer(patch)
        if (old.size.toLong() != h.oldSize) fail("old size mismatch")
        if (!h.compressorZstd) fail("unsupported compressor")

        val tblSrc = slice(patch, h.tablePos, h.tblCompressed, "table region out of range")
        if (h.tblUncompressed > Int.MAX_VALUE) fail("decoded block too large")
        val tbl = BufSink(Buf.allocate(h.tblUncompressed.toInt()))
        zstdDecode(zstd, tblSrc, tbl)
        val (ta, tb) = decodeTables(tbl.buf, h.countA, h.countB)

        val ih = parseInner(patch, h.innerPos)
        if (!ih.compressTypeZstd) fail("unsupported inner compressor")
        val diffSrc = slice(patch, ih.diffDataPos, ih.compressedSize, "diff region out of range")
        val diff = BufSink(alloc("diff", ih.uncompressedSize))

        val cores = Runtime.getRuntime().availableProcessors().coerceIn(1, 8)
        val pool = Executors.newFixedThreadPool(cores)
        try {
            // diff 解压与 normalize 无数据依赖，并发执行
            val diffTask = pool.submit<Unit> { zstdDecode(zstd, diffSrc, diff) }

            val tbLayout = RecordLayout(tb, old.size)
            val noldExpected = tbLayout.normOff[tb.size] + (old.size - tbLayout.prevEnd(tb.size))
            if (noldExpected != ih.oldDataSize) fail("normalized old size mismatch")
            val noldBuf = alloc("nold", ih.oldDataSize)
            runPartitioned(pool, tb, tbLayout, cores) { a, b ->
                val sink = BufSink(noldBuf.slice(0, noldBuf.size), start = tbLayout.normOff[a].toInt())
                normalizeRange(old.slice(0, old.size), tb, tbLayout, a, b, sink)
                val end = if (b == tb.size) noldExpected else tbLayout.normOff[b]
                if (sink.len.toLong() != end) fail("normalize partition length mismatch: ${sink.len} != $end")
            }
            joinTask(diffTask)

            val nnew = BufSink(alloc("nnew", ih.newDataSize))
            applyInner(diff.buf, noldBuf, ih.coverCount, nnew)
            if (nnew.len.toLong() != ih.newDataSize) fail("normalized new size mismatch")

            val outBuf = alloc("out", h.newSize)
            val taLayout = RecordLayout(ta, outBuf.size)
            val outExpected = taLayout.prevEnd(ta.size) + (nnew.len - taLayout.normOff[ta.size])
            if (outExpected != h.newSize) fail("new size mismatch")
            runPartitioned(pool, ta, taLayout, cores) { a, b ->
                val sink = BufSink(outBuf.slice(0, outBuf.size), start = taLayout.prevEnd(a))
                denormalizeRange(nnew.buf.slice(0, nnew.buf.size), ta, taLayout, a, b, sink)
                val end = if (b == ta.size) outExpected else taLayout.prevEnd(b).toLong()
                if (sink.len.toLong() != end) fail("denormalize partition length mismatch: ${sink.len} != $end")
            }
            return BufSink(outBuf, start = h.newSize.toInt())
        } finally {
            pool.shutdown()
        }
    }

    /** 分片起点下标；切分点须无跨片共享输出字节（有 gap 或 startBit 字节对齐）。 */
    private fun partitionCuts(recs: List<Record>, layout: RecordLayout, cores: Int): List<Int> {
        val total = layout.normOff[recs.size]
        val parts = minOf(cores.toLong(), maxOf(1L, total / PARALLEL_MIN_CHUNK)).toInt()
        val cuts = mutableListOf(0)
        if (parts > 1 && recs.isNotEmpty()) {
            val target = total / parts
            var threshold = target
            for (k in 1 until recs.size) {
                if (layout.normOff[k] < threshold) continue
                if (layout.byteStart[k] > layout.byteEnd[k - 1] || (recs[k].startBit and 7L) == 0L) {
                    cuts.add(k)
                    if (cuts.size == parts) break
                    threshold = layout.normOff[k] + target
                }
            }
        }
        return cuts
    }

    private fun runPartitioned(
        pool: ExecutorService,
        recs: List<Record>,
        layout: RecordLayout,
        cores: Int,
        body: (from: Int, until: Int) -> Unit,
    ) {
        val cuts = partitionCuts(recs, layout, cores)
        if (cuts.size == 1) {
            body(0, recs.size)
            return
        }
        val futures = cuts.mapIndexed { ci, a ->
            val b = if (ci + 1 < cuts.size) cuts[ci + 1] else recs.size
            pool.submit<Unit> { body(a, b) }
        }
        var error: Throwable? = null
        for (f in futures) {
            try {
                f.get()
            } catch (e: ExecutionException) {
                if (error == null) error = e.cause ?: e
            }
        }
        error?.let { throw it }
    }

    private fun joinTask(task: Future<Unit>) {
        try {
            task.get()
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        }
    }

    private fun slice(b: Buf, pos: Int, len: Long, msg: String): Buf {
        if (pos < 0 || len < 0 || pos + len > b.size) fail(msg)
        return b.slice(pos, pos + len.toInt())
    }

    private fun zstdDecode(zstd: ZstdDecoder, src: Buf, out: BufSink) {
        zstd.decode(src, out)
        if (out.len != out.buf.size) fail("zstd size mismatch")
    }

    private const val PARALLEL_MIN_CHUNK = 8L shl 20
}
