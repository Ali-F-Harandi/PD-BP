package com.pokedaisy.app

import okio.FileHandle
import okio.FileSystem
import okio.Path
import okio.SYSTEM

/**
 * An xdelta patch (VCDIFF, RFC 3284, as xdelta3 writes it: what most DS hacks ship as). The file is a run of
 * windows, each rebuilding a piece of the target from bytes of its own and copies out of the source ROM, with an
 * Adler-32 of the piece. Unlike BPS it carries no checksum of the source, so the ROM a patch is for is found by
 * trying: [verify] decodes windows against a candidate and says which don't come out right.
 *
 * Read from disk window by window (a DS patch is tens of MB, its ROMs hundreds), never whole. Pure, no Android:
 * `XdeltaPatchTest`.
 */
class XdeltaPatch private constructor(
    private val path: Path,
    val windows: List<Window>,
    /** xdelta3's application header: `<target name>//<source name>/`, each maybe with `#<hash>` (newer builds). */
    val appHeader: String,
    /** The secondary compressor's id (0 = none, 1 = DJW, 2 = LZMA, 16 = FGK). */
    val secondary: Int,
) {
    class Error(val reason: Reason) : Exception(reason.name)

    enum class Reason { NOT_XDELTA, DAMAGED, UNSUPPORTED, WRONG_SOURCE }

    class Window(
        internal val sectionsAt: Long,
        internal val copiesSource: Boolean,
        val sourceLength: Long,
        val sourcePosition: Long,
        val targetLength: Int,
        internal val deltaIndicator: Int,
        internal val dataLength: Int,
        internal val instLength: Int,
        internal val addrLength: Int,
        /** The window's Adler-32, or null when the patch was made without checksums. */
        val adler: Long?,
    )

    /**
     * Unpacks one secondary-compressed section. xdelta3 keeps one compressed stream per section kind running through
     * the whole file, so an instance lives for one pass over the windows, in order.
     */
    fun interface Secondary {
        /** [input]'s bytes unpacked to exactly [size] bytes; [section] is 0 data, 1 instructions, 2 addresses. */
        fun unpack(section: Int, input: ByteArray, size: Int): ByteArray
    }

    val targetSize: Long = windows.sumOf { it.targetLength.toLong() }

    /** How far into the source the patch reads: a source shorter than this can't be the one. */
    val sourceExtent: Long = windows.maxOfOrNull { if (it.copiesSource) it.sourcePosition + it.sourceLength else 0L } ?: 0L

    /** Every window has its checksum, so a wrong source can't pass. */
    val checked: Boolean = windows.isNotEmpty() && windows.all { it.adler != null }

    /** The source ROM's file name as the patch's maker had it, when xdelta3 wrote one. */
    val sourceName: String? = appHeader.substringAfter("//", "").trimEnd('/').substringBefore('#').trim().ifEmpty { null }

    /**
     * The numbers of the first [limit] windows that don't rebuild from [source] (empty = it fits). Windows without
     * a checksum count as fine: only [checked] patches prove anything. [onProgress] gets 0..1.
     */
    fun verify(
        source: Path?, limit: Int = windows.size, secondary: Secondary? = null, onProgress: (Float) -> Unit = {},
    ): List<Int> {
        val bad = ArrayList<Int>()
        run(source, limit, secondary, onProgress) { index, _, ok -> if (!ok) bad += index }
        return bad
    }

    /**
     * The whole target, handed to [write] piece by piece in order. Throws [Reason.WRONG_SOURCE] at the first window
     * that doesn't match its checksum (what was written before is the caller's to throw away).
     */
    fun apply(
        source: Path?, secondary: Secondary? = null, onProgress: (Float) -> Unit = {}, write: (ByteArray) -> Unit,
    ) {
        run(source, windows.size, secondary, onProgress) { _, bytes, ok ->
            if (!ok) throw Error(Reason.WRONG_SOURCE)
            write(bytes)
        }
    }

    private fun run(
        source: Path?, limit: Int, secondary: Secondary?, onProgress: (Float) -> Unit,
        each: (Int, ByteArray, Boolean) -> Unit,
    ) {
        if (this.secondary != 0 && secondary == null && windows.any { it.deltaIndicator != 0 }) throw Error(Reason.UNSUPPORTED)
        val files = FileSystem.SYSTEM
        val patch = files.openReadOnly(path)
        val rom = source?.let { files.openReadOnly(it) }
        try {
            val romSize = rom?.size() ?: 0L
            val count = minOf(limit, windows.size)
            for (i in 0 until count) {
                val w = windows[i]
                val target = ByteArray(w.targetLength)
                val ok = decode(w, patch, rom, romSize, secondary, target) &&
                    (w.adler == null || adler32(target) == w.adler)
                each(i, target, ok)
                onProgress((i + 1f) / count)
            }
        } finally {
            patch.close()
            rom?.close()
        }
    }

    /** One window into [target]; false when it reads past the source's end (a source that can't be the one). */
    private fun decode(
        w: Window, patch: FileHandle, rom: FileHandle?, romSize: Long, secondary: Secondary?, target: ByteArray,
    ): Boolean {
        var data = readFully(patch, w.sectionsAt, w.dataLength)
        var inst = readFully(patch, w.sectionsAt + w.dataLength, w.instLength)
        var addr = readFully(patch, w.sectionsAt + w.dataLength + w.instLength, w.addrLength)
        if (w.deltaIndicator != 0) {
            secondary ?: throw Error(Reason.UNSUPPORTED)
            if (w.deltaIndicator and 1 != 0) data = unpack(secondary, 0, data)
            if (w.deltaIndicator and 2 != 0) inst = unpack(secondary, 1, inst)
            if (w.deltaIndicator and 4 != 0) addr = unpack(secondary, 2, addr)
        }
        val sourceLength = if (w.copiesSource) w.sourceLength else 0L
        // A small source segment is read once; a big one (xdelta3's whole-file windows) copy by copy.
        val segment = if (sourceLength in 1..SEGMENT_IN_MEMORY) {
            if (rom == null || w.sourcePosition + sourceLength > romSize) return false
            readFully(rom, w.sourcePosition, sourceLength.toInt())
        } else null
        val near = LongArray(NEAR)
        val same = LongArray(SAME * 256)
        var nearAt = 0
        var dataAt = 0
        var instAt = 0
        val addrAt = IntArray(1)
        val instPos = IntArray(1)
        var out = 0
        while (instAt < inst.size) {
            val code = (inst[instAt++].toInt() and 0xFF) * 6
            for (half in 0..1) {
                val type = TABLE[code + half * 3]
                if (type == NOOP) continue
                var size = TABLE[code + half * 3 + 1]
                val mode = TABLE[code + half * 3 + 2]
                if (size == 0) {
                    instPos[0] = instAt
                    size = number(inst, instPos).let { if (it > Int.MAX_VALUE) throw Error(Reason.DAMAGED) else it.toInt() }
                    instAt = instPos[0]
                }
                if (size < 0 || out + size > target.size) throw Error(Reason.DAMAGED)
                when (type) {
                    RUN -> {
                        if (dataAt >= data.size) throw Error(Reason.DAMAGED)
                        target.fill(data[dataAt++], out, out + size)
                    }
                    ADD -> {
                        if (dataAt + size > data.size) throw Error(Reason.DAMAGED)
                        data.copyInto(target, out, dataAt, dataAt + size)
                        dataAt += size
                    }
                    else -> {
                        val here = sourceLength + out
                        val at = when {
                            mode == 0 -> number(addr, addrAt)
                            mode == 1 -> here - number(addr, addrAt)
                            mode < 2 + NEAR -> near[mode - 2] + number(addr, addrAt)
                            else -> {
                                if (addrAt[0] >= addr.size) throw Error(Reason.DAMAGED)
                                same[(mode - 2 - NEAR) * 256 + (addr[addrAt[0]++].toInt() and 0xFF)]
                            }
                        }
                        if (at < 0 || at >= here) throw Error(Reason.DAMAGED)
                        near[nearAt] = at
                        nearAt = (nearAt + 1) % NEAR
                        same[(at % (SAME * 256)).toInt()] = at
                        if (at < sourceLength) {
                            if (at + size > sourceLength) throw Error(Reason.DAMAGED)
                            if (segment != null) segment.copyInto(target, out, at.toInt(), at.toInt() + size)
                            else {
                                val from = w.sourcePosition + at
                                if (rom == null || from + size > romSize) return false
                                readInto(rom, from, target, out, size)
                            }
                        } else {
                            // The window's own earlier bytes: may overlap what it writes (a run), so byte by byte.
                            var from = (at - sourceLength).toInt()
                            for (k in out until out + size) target[k] = target[from++]
                        }
                    }
                }
                out += size
            }
        }
        if (out != target.size) throw Error(Reason.DAMAGED)
        return true
    }

    private fun unpack(secondary: Secondary, section: Int, packed: ByteArray): ByteArray {
        if (packed.isEmpty()) return packed
        val at = IntArray(1)
        val size = number(packed, at)
        if (size > MAX_SECTION) throw Error(Reason.DAMAGED)
        return secondary.unpack(section, packed.copyOfRange(at[0], packed.size), size.toInt())
            .also { if (it.size != size.toInt()) throw Error(Reason.DAMAGED) }
    }

    companion object {
        /** xdelta3's LZMA (.xz) secondary compressor id. */
        const val SECONDARY_LZMA = 2
        /** A window's target or section: xdelta3's are 8 MB; anything past this is a broken or hostile file. */
        private const val MAX_WINDOW = 64L shl 20
        private const val MAX_SECTION = 128L shl 20
        private const val SEGMENT_IN_MEMORY = 16L shl 20
        private const val NEAR = 4
        private const val SAME = 3
        private const val NOOP = 0
        private const val RUN = 1
        private const val ADD = 2
        private const val COPY = 3

        /** `D6 C3 C4`, "VCD" with the top bits set, then the version byte. */
        fun looksLikeXdelta(head: ByteArray): Boolean =
            head.size >= 4 && (head[0].toInt() and 0xFF) == 0xD6 && (head[1].toInt() and 0xFF) == 0xC3 &&
                (head[2].toInt() and 0xFF) == 0xC4

        /** The patch at [path], its windows listed (their bytes are read when it's applied). */
        fun open(path: Path): XdeltaPatch {
            val file = FileSystem.SYSTEM.openReadOnly(path)
            try {
                val size = file.size()
                val r = Reader(file, size)
                val magic = r.bytes(4)
                if (!looksLikeXdelta(magic)) throw Error(Reason.NOT_XDELTA)
                if (magic[3].toInt() != 0) throw Error(Reason.UNSUPPORTED)
                val indicator = r.byte()
                val secondary = if (indicator and 1 != 0) r.byte() else 0
                // A code table of the patch's own: nothing writes those.
                if (indicator and 2 != 0) throw Error(Reason.UNSUPPORTED)
                var app = ""
                if (indicator and 4 != 0) {
                    val n = r.number()
                    if (n > 4096) throw Error(Reason.DAMAGED)
                    app = r.bytes(n.toInt()).decodeToString()
                }
                val windows = ArrayList<Window>()
                while (r.at < size) {
                    val win = r.byte()
                    // A window copying from the target written so far: xdelta3 never makes one.
                    if (win and 2 != 0) throw Error(Reason.UNSUPPORTED)
                    val copies = win and 1 != 0
                    val sourceLength = if (copies) r.number() else 0L
                    val sourcePosition = if (copies) r.number() else 0L
                    val deltaLength = r.number()
                    val end = r.at + deltaLength
                    val targetLength = r.number()
                    val deltaIndicator = r.byte()
                    val dataLength = r.number()
                    val instLength = r.number()
                    val addrLength = r.number()
                    val adler = if (win and 4 != 0) r.bytes(4).let {
                        ((it[0].toLong() and 0xFF) shl 24) or ((it[1].toLong() and 0xFF) shl 16) or
                            ((it[2].toLong() and 0xFF) shl 8) or (it[3].toLong() and 0xFF)
                    } else null
                    if (targetLength > MAX_WINDOW || dataLength > MAX_SECTION || instLength > MAX_SECTION ||
                        addrLength > MAX_SECTION || end > size || r.at + dataLength + instLength + addrLength != end
                    ) throw Error(Reason.DAMAGED)
                    windows += Window(r.at, copies, sourceLength, sourcePosition, targetLength.toInt(), deltaIndicator,
                        dataLength.toInt(), instLength.toInt(), addrLength.toInt(), adler)
                    r.at = end
                }
                if (windows.isEmpty()) throw Error(Reason.DAMAGED)
                return XdeltaPatch(path, windows, app, secondary)
            } finally {
                file.close()
            }
        }

        fun adler32(bytes: ByteArray): Long {
            var a = 1L
            var b = 0L
            var i = 0
            while (i < bytes.size) {
                // 5552 bytes is the most that can be summed before the sums must be reduced (to stay under 2^32).
                val end = minOf(bytes.size, i + 5552)
                while (i < end) {
                    a += bytes[i++].toInt() and 0xFF
                    b += a
                }
                a %= 65521
                b %= 65521
            }
            return (b shl 16) or a
        }

        /** RFC 3284's default code table, six numbers a code: type, size, mode of each of its two instructions. */
        private val TABLE: IntArray = IntArray(256 * 6).also { t ->
            var i = 0
            fun put(t1: Int, s1: Int, m1: Int, t2: Int = NOOP, s2: Int = 0, m2: Int = 0) {
                t[i++] = t1; t[i++] = s1; t[i++] = m1; t[i++] = t2; t[i++] = s2; t[i++] = m2
            }
            put(RUN, 0, 0)
            for (size in 0..17) put(ADD, size, 0)
            for (mode in 0..8) {
                put(COPY, 0, mode)
                for (size in 4..18) put(COPY, size, mode)
            }
            for (mode in 0..5) for (add in 1..4) for (copy in 4..6) put(ADD, add, 0, COPY, copy, mode)
            for (mode in 6..8) for (add in 1..4) put(ADD, add, 0, COPY, 4, mode)
            for (mode in 0..8) put(COPY, 4, mode, ADD, 1, 0)
        }

        private fun number(bytes: ByteArray, at: IntArray): Long {
            var value = 0L
            while (true) {
                if (at[0] >= bytes.size) throw Error(Reason.DAMAGED)
                val x = bytes[at[0]++].toInt() and 0xFF
                if (value > (Long.MAX_VALUE shr 7)) throw Error(Reason.DAMAGED)
                value = (value shl 7) or (x and 0x7F).toLong()
                if (x and 0x80 == 0) return value
            }
        }

        private fun readFully(file: FileHandle, at: Long, count: Int): ByteArray =
            ByteArray(count).also { readInto(file, at, it, 0, count) }

        private fun readInto(file: FileHandle, at: Long, into: ByteArray, offset: Int, count: Int) {
            var done = 0
            while (done < count) {
                val n = file.read(at + done, into, offset + done, count - done)
                if (n <= 0) throw Error(Reason.DAMAGED)
                done += n
            }
        }
    }

    private class Reader(private val file: FileHandle, private val size: Long) {
        var at = 0L
        private val one = ByteArray(1)

        fun byte(): Int {
            if (at >= size || file.read(at, one, 0, 1) != 1) throw Error(Reason.DAMAGED)
            at++
            return one[0].toInt() and 0xFF
        }

        fun bytes(count: Int): ByteArray {
            if (count < 0 || at + count > size) throw Error(Reason.DAMAGED)
            return readFully(file, at, count).also { at += count }
        }

        fun number(): Long {
            var value = 0L
            while (true) {
                val x = byte()
                if (value > (Long.MAX_VALUE shr 7)) throw Error(Reason.DAMAGED)
                value = (value shl 7) or (x and 0x7F).toLong()
                if (x and 0x80 == 0) return value
            }
        }
    }
}
