package com.app.market.patch

// classic（BSDiff 风格）补丁：自带 zlib 压缩的 section 流。
// 与 HDiffFormats.kt 的 SFPat21 互不依赖，只是同属一套增量更新格式。

import java.util.zip.DataFormatException
import java.util.zip.Inflater


internal data class ClassicSection(
    val size: Long,
    val compressedSize: Long,
    var offset: Int = 0,
) {
    val storedSize: Long
        get() = compressedSize.takeIf { it > 0L } ?: size
}

internal data class ClassicHeader(
    val compressor: String,
    val newSize: Long,
    val oldSize: Long,
    val coverCount: Long,
    val cover: ClassicSection,
    val rleControl: ClassicSection,
    val rleCode: ClassicSection,
    val newDataDiff: ClassicSection,
)

/** HDIFF13 byte-RLE stream. Literal regions consume RLE bytes but intentionally ignore them. */
internal class ClassicRle(
    private val control: Buf,
    private val code: Buf,
) {
    private val controlReader = Reader(control, 0)
    private val codeReader = Reader(code, 0)
    private var runType = -1
    private var runRemaining = 0L
    private var repeatedValue = 0
    var consumed = 0L
        private set

    fun skip(length: Long) = consume(length, null, 0)

    fun addTo(bytes: ByteArray, length: Int) = consume(length.toLong(), bytes, 0)

    fun requireFinished(expectedSize: Long) {
        if (consumed != expectedSize || runRemaining != 0L ||
            controlReader.i != control.size || codeReader.i != code.size
        ) {
            fail("HDIFF13 RLE stream not fully consumed")
        }
    }

    private fun consume(length: Long, target: ByteArray?, targetOffset: Int) {
        if (length < 0L || targetOffset < 0 || (target != null && length > target.size - targetOffset)) {
            fail("HDIFF13 RLE range out of bounds")
        }
        var remaining = length
        var outputOffset = targetOffset
        while (remaining > 0L) {
            if (runRemaining == 0L) readRun()
            val count = minOf(remaining, runRemaining, Int.MAX_VALUE.toLong()).toInt()
            if (target != null) {
                when (runType) {
                    0 -> Unit
                    1 -> for (index in 0 until count) {
                        val at = outputOffset + index
                        target[at] = (target[at].toInt() - 1).toByte()
                    }

                    2 -> for (index in 0 until count) {
                        val at = outputOffset + index
                        target[at] = (target[at].toInt() + repeatedValue).toByte()
                    }

                    3 -> for (index in 0 until count) {
                        val at = outputOffset + index
                        target[at] = (target[at].toInt() + codeReader.u8()).toByte()
                    }

                    else -> fail("invalid HDIFF13 RLE type")
                }
            } else if (runType == 3) {
                val next = codeReader.i.toLong() + count
                if (next > code.size) fail("HDIFF13 RLE code overrun")
                codeReader.i = next.toInt()
            }
            remaining -= count
            runRemaining -= count
            outputOffset += count
            consumed += count
        }
    }

    private fun readRun() {
        if (controlReader.i >= control.size) fail("HDIFF13 RLE control overrun")
        runType = control.u8(controlReader.i) ushr 6
        runRemaining = controlReader.varintTag(2) + 1L
        if (runRemaining <= 0L) fail("invalid HDIFF13 RLE length")
        repeatedValue = if (runType == 2) codeReader.u8() else 0
    }
}

internal fun parseClassicHeader(patch: Buf): ClassicHeader {
    val magic = "HDIFF13&"
    if (patch.size < magic.length + 1 || patch.asString(0, magic.length) != magic) {
        fail("not a HDIFF13 patch")
    }
    var terminator = magic.length
    while (terminator < patch.size && patch.u8(terminator) != 0) terminator++
    if (terminator >= patch.size) fail("HDIFF13 compressor has no terminator")
    val compressor = patch.asString(magic.length, terminator)
    val reader = Reader(patch, terminator + 1)
    val header = ClassicHeader(
        compressor = compressor,
        newSize = reader.varint(),
        oldSize = reader.varint(),
        coverCount = reader.varint(),
        cover = ClassicSection(reader.varint(), reader.varint()),
        rleControl = ClassicSection(reader.varint(), reader.varint()),
        rleCode = ClassicSection(reader.varint(), reader.varint()),
        newDataDiff = ClassicSection(reader.varint(), reader.varint()),
    )
    if (header.newSize < 0L || header.oldSize < 0L || header.coverCount < 0L) {
        fail("negative HDIFF13 header value")
    }
    var offset = reader.i.toLong()
    listOf(header.cover, header.rleControl, header.rleCode, header.newDataDiff).forEach { section ->
        if (section.size < 0L || section.compressedSize < 0L || section.storedSize > Int.MAX_VALUE) {
            fail("HDIFF13 section size out of range")
        }
        if (offset > Int.MAX_VALUE || offset + section.storedSize > patch.size) {
            fail("HDIFF13 section outside patch")
        }
        section.offset = offset.toInt()
        offset += section.storedSize
    }
    if (offset != patch.size.toLong()) fail("trailing or missing HDIFF13 data")
    if (header.compressor.isNotEmpty() && header.compressor != "zlib") {
        fail("unsupported HDIFF13 compressor: ${header.compressor}")
    }
    return header
}

internal fun inflateZlib(source: Buf, output: BufSink) {
    if (source.size == 0) fail("empty HDIFF13 zlib section")
    // HDiffPatch's "zlib" plugin stores one signed windowBits byte before the stream and uses
    // raw deflate for the normal -9..-15 values. Accept a conventional zlib stream as well for
    // compatibility with older/non-reference producers.
    val windowBits = source.u8(0).toByte().toInt()
    val hasSavedWindowBits = windowBits in -15..-9 || windowBits in 9..15
    val inflater = Inflater(hasSavedWindowBits && windowBits < 0)
    val input = ByteArray(64 * 1024)
    val decoded = ByteArray(64 * 1024)
    var sourceOffset = if (hasSavedWindowBits) 1 else 0
    try {
        while (!inflater.finished()) {
            if (inflater.needsInput()) {
                if (sourceOffset >= source.size) fail("truncated HDIFF13 zlib section")
                val count = minOf(input.size, source.size - sourceOffset)
                source.copyInto(input, 0, sourceOffset, sourceOffset + count)
                sourceOffset += count
                inflater.setInput(input, 0, count)
            }
            val count = try {
                inflater.inflate(decoded)
            } catch (error: DataFormatException) {
                throw HDiffPatchException(error.message ?: "invalid HDIFF13 zlib section")
            }
            when {
                count > 0 -> output.extend(decoded, 0, count)
                inflater.needsDictionary() -> fail("HDIFF13 zlib dictionary is unsupported")
                !inflater.needsInput() && !inflater.finished() -> fail("stalled HDIFF13 zlib decoder")
            }
        }
        val consumed = sourceOffset - inflater.remaining
        if (consumed != source.size || output.len != output.buf.size) {
            fail("HDIFF13 zlib section size mismatch")
        }
    } finally {
        inflater.end()
    }
}

internal fun classicSection(
    patch: Buf,
    section: ClassicSection,
    compressor: String,
    name: String,
    allocate: (String, Long) -> Buf,
): Buf {
    val source = patch.slice(section.offset, section.offset + section.storedSize.toInt())
    if (section.compressedSize == 0L) return source
    if (compressor != "zlib") fail("compressed HDIFF13 section without zlib")
    val decoded = allocate(name, section.size)
    inflateZlib(source, BufSink(decoded))
    return decoded
}

internal fun applyClassicBufs(
    patch: Buf,
    old: Buf,
    allocate: (String, Long) -> Buf,
): BufSink {
    val header = parseClassicHeader(patch)
    if (header.oldSize != old.size.toLong()) fail("HDIFF13 old size mismatch")
    if (header.newSize > Int.MAX_VALUE) fail("HDIFF13 output is too large")
    if (header.coverCount > Int.MAX_VALUE) fail("HDIFF13 cover count is too large")
    val coverData = classicSection(patch, header.cover, header.compressor, "cover", allocate)
    val rleControl = classicSection(patch, header.rleControl, header.compressor, "rle-control", allocate)
    val rleCode = classicSection(patch, header.rleCode, header.compressor, "rle-code", allocate)
    val literals = classicSection(patch, header.newDataDiff, header.compressor, "literals", allocate)
    val covers = Reader(coverData, 0)
    val rle = ClassicRle(rleControl, rleCode)
    val output = BufSink(allocate("out", header.newSize))
    val transfer = ByteArray(256 * 1024)
    var oldEnd = 0L
    var newEnd = 0L
    var literalOffset = 0

    fun copyLiterals(length: Long) {
        if (length < 0L || length > Int.MAX_VALUE || literalOffset + length > literals.size) {
            fail("HDIFF13 literal range out of bounds")
        }
        rle.skip(length)
        output.extendFrom(literals, literalOffset, literalOffset + length.toInt())
        literalOffset += length.toInt()
    }

    repeat(header.coverCount.toInt()) {
        if (covers.i >= coverData.size) fail("HDIFF13 cover stream truncated")
        val negative = coverData.u8(covers.i) ushr 7 != 0
        val oldDelta = covers.varintTag(1)
        val oldPosition = if (negative) oldEnd - oldDelta else oldEnd + oldDelta
        val literalLength = covers.varint()
        val coverLength = covers.varint()
        if (oldPosition < 0L || oldPosition > old.size ||
            coverLength < 0L || coverLength > old.size.toLong() - oldPosition ||
            newEnd < 0L || newEnd > header.newSize ||
            literalLength < 0L || literalLength > header.newSize - newEnd ||
            coverLength > header.newSize - newEnd - literalLength
        ) {
            fail("HDIFF13 cover outside input or output")
        }
        copyLiterals(literalLength)
        var sourceOffset = oldPosition.toInt()
        var remaining = coverLength
        while (remaining > 0L) {
            val count = minOf(remaining, transfer.size.toLong()).toInt()
            old.copyInto(transfer, 0, sourceOffset, sourceOffset + count)
            rle.addTo(transfer, count)
            output.extend(transfer, 0, count)
            sourceOffset += count
            remaining -= count
        }
        oldEnd = oldPosition + coverLength
        newEnd += literalLength + coverLength
    }
    copyLiterals(header.newSize - newEnd)
    if (covers.i != coverData.size || literalOffset != literals.size || output.len.toLong() != header.newSize) {
        fail("HDIFF13 streams were not fully consumed")
    }
    rle.requireFinished(header.newSize)
    return output
}
