package com.pokedaisy.app

import com.pokedaisy.app.companion.data.crc32 as romCrc

/**
 * The two older patch formats PATCH A ROM reads beside BPS and xdelta. Pure, no Android: [SimplePatchesTest].
 *
 * - [UpsPatch]: byuu's UPS (`UPS1`), the source / target sizes, then runs of bytes XORed into the source, then the
 *   source, target and patch CRC32s: its base is found by its CRC32, like a BPS patch's.
 * - [IpsPatch]: `PATCH`, then records (a 3-byte offset, a 2-byte length and the bytes, or a length of 0 and a run of
 *   one byte), `EOF`, maybe a 3-byte size to cut the result to. It names nothing of its base and checks nothing, so
 *   the host has to find its base another way (AndroidRomPatches: a result it knows by hash, or the patch's name).
 */
class UpsPatch private constructor(
    private val bytes: ByteArray,
    val sourceSize: Long,
    val targetSize: Long,
    private val recordsStart: Int,
    val sourceCrc: Long,
    val targetCrc: Long,
) {
    /** [source] patched; [source] and the result checked against the patch's CRC32s. */
    fun apply(source: ByteArray): ByteArray {
        if (source.size.toLong() != sourceSize || romCrc(source) != sourceCrc) throw BpsPatch.Error(BpsPatch.Reason.WRONG_SOURCE)
        if (targetSize > BpsPatch.MAX_BYTES) throw BpsPatch.Error(BpsPatch.Reason.TOO_BIG)
        val target = source.copyOf(targetSize.toInt())
        val end = bytes.size - FOOTER
        var at = recordsStart
        var pos = 0L
        while (at < end) {
            val skip = number(bytes, at, end).also { at = it.second }.first
            pos += skip
            while (true) {
                if (at >= end) throw BpsPatch.Error(BpsPatch.Reason.DAMAGED)
                val x = bytes[at++].toInt() and 0xFF
                if (pos >= targetSize && x != 0) throw BpsPatch.Error(BpsPatch.Reason.DAMAGED)
                if (x == 0) { pos++; break }
                target[pos.toInt()] = (target[pos.toInt()].toInt() xor x).toByte()
                pos++
            }
        }
        if (romCrc(target) != targetCrc) throw BpsPatch.Error(BpsPatch.Reason.BAD_RESULT)
        return target
    }

    companion object {
        private const val FOOTER = 12

        fun looksLikeUps(head: ByteArray) = head.size >= 4 && head.copyOfRange(0, 4).decodeToString() == "UPS1"

        /** Reads [bytes] as a UPS patch: its own CRC32 checked, the sizes read. Throws [BpsPatch.Error]. */
        fun parse(bytes: ByteArray): UpsPatch {
            if (!looksLikeUps(bytes)) throw BpsPatch.Error(BpsPatch.Reason.NOT_BPS)
            if (bytes.size < 4 + 2 + FOOTER) throw BpsPatch.Error(BpsPatch.Reason.DAMAGED)
            val end = bytes.size - FOOTER
            if (romCrc(bytes, len = bytes.size - 4) != u32(bytes, bytes.size - 4)) throw BpsPatch.Error(BpsPatch.Reason.DAMAGED)
            val (source, a) = number(bytes, 4, end)
            val (target, b) = number(bytes, a, end)
            return UpsPatch(bytes, source, target, b, u32(bytes, end), u32(bytes, end + 4))
        }

        /** UPS's numbers are BPS's: 7 bits a byte, the last one's top bit set. (value, where the next one starts) */
        private fun number(bytes: ByteArray, from: Int, end: Int): Pair<Long, Int> {
            var at = from
            var data = 0L
            var shift = 1L
            while (true) {
                if (at >= end) throw BpsPatch.Error(BpsPatch.Reason.DAMAGED)
                val x = bytes[at++].toInt() and 0xFF
                data += (x and 0x7F) * shift
                if (data < 0) throw BpsPatch.Error(BpsPatch.Reason.DAMAGED)
                if (x and 0x80 != 0) return data to at
                shift = shift shl 7
                data += shift
                if (shift > (1L shl 56)) throw BpsPatch.Error(BpsPatch.Reason.DAMAGED)
            }
        }

        private fun u32(b: ByteArray, i: Int): Long =
            (b[i].toLong() and 0xFF) or ((b[i + 1].toLong() and 0xFF) shl 8) or
                ((b[i + 2].toLong() and 0xFF) shl 16) or ((b[i + 3].toLong() and 0xFF) shl 24)
    }
}

class IpsPatch private constructor(private val records: List<Record>, private val truncate: Int?) {
    private class Record(val offset: Int, val data: ByteArray?, val runLength: Int, val runValue: Byte)

    /** The furthest byte the patch writes, plus one: a base must be at least this big unless the patch grows it. */
    val extent: Int = records.maxOfOrNull { it.offset + (it.data?.size ?: it.runLength) } ?: 0

    /** [source] patched (grown where a record writes past its end, cut where the patch says). */
    fun apply(source: ByteArray): ByteArray {
        val size = truncate ?: maxOf(source.size, extent)
        if (size > BpsPatch.MAX_BYTES) throw BpsPatch.Error(BpsPatch.Reason.TOO_BIG)
        val out = source.copyOf(size)
        for (r in records) {
            val data = r.data
            if (data != null) {
                val n = minOf(data.size, size - r.offset)
                if (n > 0) data.copyInto(out, r.offset, 0, n)
            } else {
                for (i in 0 until r.runLength) if (r.offset + i < size) out[r.offset + i] = r.runValue
            }
        }
        return out
    }

    companion object {
        fun looksLikeIps(head: ByteArray) = head.size >= 5 && head.copyOfRange(0, 5).decodeToString() == "PATCH"

        /** Reads [bytes] as an IPS patch (every record in bounds, an `EOF`). Throws [BpsPatch.Error]. */
        fun parse(bytes: ByteArray): IpsPatch {
            if (!looksLikeIps(bytes)) throw BpsPatch.Error(BpsPatch.Reason.NOT_BPS)
            fun u(at: Int, n: Int): Int {
                if (at + n > bytes.size) throw BpsPatch.Error(BpsPatch.Reason.DAMAGED)
                var v = 0
                for (i in 0 until n) v = (v shl 8) or (bytes[at + i].toInt() and 0xFF)
                return v
            }
            val records = ArrayList<Record>()
            var at = 5
            while (true) {
                val offset = u(at, 3)
                at += 3
                if (offset == 0x454F46) break   // "EOF"
                val size = u(at, 2)
                at += 2
                if (size == 0) {
                    records += Record(offset, null, u(at, 2), u(at + 2, 1).toByte())   // a run cut short is damaged, not out of bounds
                    at += 3
                } else {
                    if (at + size > bytes.size) throw BpsPatch.Error(BpsPatch.Reason.DAMAGED)
                    records += Record(offset, bytes.copyOfRange(at, at + size), 0, 0)
                    at += size
                }
            }
            val truncate = if (bytes.size - at == 3) u(at, 3) else null
            return IpsPatch(records, truncate)
        }
    }
}
