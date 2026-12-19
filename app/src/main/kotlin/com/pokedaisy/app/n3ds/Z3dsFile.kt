package com.pokedaisy.app.n3ds

import java.io.File
import java.io.RandomAccessFile

/**
 * A compressed 3DS game (`.zcci`): Azahar's Z3DS container round a cart image, which Azahar plays as it is. The app
 * reads the cart's first bytes ([head]: its header, [N3dsCart.header]) and, through [CartBytes], the parts the companion
 * takes from a cart (names, pictures, places), decoded by zstd's decoder in libpokedaisy (pk_zstd_jni.c) - never the
 * whole game.
 *
 * The container (Azahar 2126.2's common/file_derived.h, Z3DSFileHeader): "Z3DS", the game's own magic ("NCSD" for a
 * cart), version 1, a reserved byte, the header's size (u16), the metadata's size (u32), the compressed and the
 * uncompressed sizes (u64); the metadata, then the data from header size + metadata size on, in zstd's seekable
 * format (plain frames, then the seek table in a skippable frame).
 */
object Z3dsFile {
    /** The compressed cart image's extension (Azahar's `.zcxi` / `.z3dsx` are other formats, never a cart). */
    val EXTENSIONS = setOf("zcci")

    class Header(val underlyingMagic: String, val dataAt: Long, val compressedSize: Long, val uncompressedSize: Long)

    /** The container's header, or null when [f] isn't one (pure Kotlin: works without the native library). */
    fun header(f: File): Header? = runCatching {
        RandomAccessFile(f, "r").use { raf ->
            val h = ByteArray(0x20)
            raf.readFully(h)
            header(h)?.takeIf { it.dataAt <= raf.length() }
        }
    }.getOrNull()

    /** [header] from the file's first 0x20 bytes. */
    fun header(h: ByteArray): Header? {
        if (h.size < 0x20 || String(h, 0, 4, Charsets.US_ASCII) != "Z3DS" || h[8].toInt() != 1) return null
        val headerSize = (h[0x0A].toInt() and 0xFF) or ((h[0x0B].toInt() and 0xFF) shl 8)
        val metadataSize = N3dsImage.le32(h, 0x0C).toLong() and 0xFFFFFFFFL
        if (headerSize < 0x20) return null
        return Header(String(h, 4, 4, Charsets.US_ASCII), headerSize + metadataSize, N3dsImage.le64(h, 0x10), N3dsImage.le64(h, 0x18))
    }

    /** The game's first [want] bytes, decoded; null when [f] isn't a container, its data won't decode or ends sooner. */
    fun head(f: File, want: Int): ByteArray? {
        if (want <= 0 || !loaded) return null
        val h = header(f) ?: return null
        return runCatching {
            RandomAccessFile(f, "r").use { raf ->
                val available = (raf.length() - h.dataAt).coerceAtMost(MAX_INPUT.toLong()).toInt()
                // A frame is 256 KB of the game (Azahar's default) compressed: start small, give it more until it's enough.
                var chunk = minOf(available, FIRST_INPUT)
                var out: ByteArray? = null
                while (chunk > 0) {
                    val input = ByteArray(chunk)
                    raf.seek(h.dataAt)
                    raf.readFully(input)
                    val got = nativeHead(input, chunk, want) ?: break
                    if (got.size >= want) { out = got; break }
                    if (chunk >= available) break
                    chunk = minOf(available, chunk * 4)
                }
                out
            }
        }.getOrNull()
    }

    /** One frame of the data: where it starts in the file and in the game, its sizes compressed and not. */
    internal class Frame(val at: Long, val size: Int, val gameAt: Long, val gameSize: Int)

    /**
     * The data's frames from the seek table at its end (zstd's seekable format: a skippable frame of compressed /
     * uncompressed sizes, and a checksum each when its descriptor's top bit is set, then the count, the descriptor and a
     * magic number). Null when there's none, or it doesn't cover the game.
     */
    internal fun frames(raf: RandomAccessFile, h: Header): List<Frame>? {
        val end = (h.dataAt + h.compressedSize).takeIf { h.compressedSize > 0 && it <= raf.length() } ?: raf.length()
        if (end - h.dataAt < FOOTER + 8) return null
        val footer = ByteArray(FOOTER).also { raf.seek(end - FOOTER); raf.readFully(it) }
        if (N3dsImage.le32(footer, 5) != SEEKABLE_MAGIC) return null
        val count = N3dsImage.le32(footer, 0)
        val entry = if (footer[4].toInt() and 0x80 != 0) 12 else 8
        if (count !in 1..MAX_FRAMES) return null
        val tableAt = end - FOOTER - count.toLong() * entry
        if (tableAt - 8 < h.dataAt) return null
        val table = ByteArray(8 + count * entry).also { raf.seek(tableAt - 8); raf.readFully(it) }
        if (N3dsImage.le32(table, 0) != SKIPPABLE_MAGIC) return null
        var at = h.dataAt
        var gameAt = 0L
        val out = ArrayList<Frame>(count)
        for (i in 0 until count) {
            val size = N3dsImage.le32(table, 8 + i * entry)
            val gameSize = N3dsImage.le32(table, 12 + i * entry)
            if (size !in 1..MAX_INPUT || gameSize !in 0..MAX_FRAME || at + size > tableAt - 8) return null
            if (gameSize > 0) out += Frame(at, size, gameAt, gameSize)
            at += size
            gameAt += gameSize
        }
        return out.takeIf { gameAt >= h.uncompressedSize }
    }

    /** A frame's bytes decoded ([Frame.gameSize] of them), or null. Replaced by tests (a JVM can't load the library). */
    internal var decode: (ByteArray, Int) -> ByteArray? = { input, want -> if (loaded) nativeHead(input, input.size, want) else null }

    private const val FOOTER = 9
    private const val SEEKABLE_MAGIC = 0x8F92EAB1.toInt()
    private const val SKIPPABLE_MAGIC = 0x184D2A5E
    private const val MAX_FRAMES = 1 shl 20
    /** Azahar's frames are 256 KB; one far bigger is no frame to keep several of in memory. */
    private const val MAX_FRAME = 32 * 1024 * 1024

    private const val FIRST_INPUT = 64 * 1024
    /** More compressed input than this never holds just a header. */
    private const val MAX_INPUT = 16 * 1024 * 1024

    /** libpokedaisy (MgbaCore loads it too); false where it can't load (plain JVM tests). */
    private val loaded: Boolean by lazy { runCatching { System.loadLibrary("pokedaisy") }.isSuccess }

    @JvmStatic private external fun nativeHead(input: ByteArray, len: Int, want: Int): ByteArray?
}

/**
 * A cart image read at any place, plain or compressed ([Z3dsFile]): for a `.zcci` the frames a read needs are decoded, the
 * last few kept. The companion's names, pictures and places came out of plain carts only, so a compressed game's items
 * showed as numbers (Discord, 2026-12-12).
 */
internal abstract class CartBytes : AutoCloseable {
    /** Fills [count] bytes of [into] from [at] with the cart's from [offset]; throws past its end or when it can't. */
    abstract fun read(offset: Long, into: ByteArray, at: Int = 0, count: Int = into.size - at)

    private class Plain(file: File) : CartBytes() {
        private val raf = RandomAccessFile(file, "r")
        @Synchronized override fun read(offset: Long, into: ByteArray, at: Int, count: Int) { raf.seek(offset); raf.readFully(into, at, count) }
        override fun close() = raf.close()
    }

    private class Compressed(private val raf: RandomAccessFile, private val frames: List<Z3dsFile.Frame>) : CartBytes() {
        private val kept = object : LinkedHashMap<Int, ByteArray>(KEPT * 2, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, ByteArray>?) = size > KEPT
        }

        @Synchronized override fun read(offset: Long, into: ByteArray, at: Int, count: Int) {
            var from = offset
            var to = at
            var left = count
            while (left > 0) {
                val found = frames.binarySearch { f -> if (f.gameAt + f.gameSize <= from) -1 else if (f.gameAt > from) 1 else 0 }
                if (found < 0) throw java.io.EOFException("past the compressed cart's end")
                val frame = frames[found]
                val bytes = kept[found] ?: decoded(frame).also { kept[found] = it }
                val skip = (from - frame.gameAt).toInt()
                val n = minOf(left, frame.gameSize - skip)
                System.arraycopy(bytes, skip, into, to, n)
                from += n; to += n; left -= n
            }
        }

        private fun decoded(f: Z3dsFile.Frame): ByteArray {
            val input = ByteArray(f.size).also { raf.seek(f.at); raf.readFully(it) }
            return Z3dsFile.decode(input, f.gameSize)?.takeIf { it.size == f.gameSize } ?: throw java.io.IOException("a compressed cart's part didn't decode")
        }

        override fun close() = raf.close()
    }

    companion object {
        private const val KEPT = 16

        fun open(file: File): CartBytes {
            val h = (if (N3dsCart.compressed(file)) Z3dsFile.header(file) else null) ?: return Plain(file)
            val raf = RandomAccessFile(file, "r")
            val frames = runCatching { Z3dsFile.frames(raf, h) }.getOrNull()
            if (frames == null) { raf.close(); throw java.io.IOException("a compressed cart without its seek table") }
            return Compressed(raf, frames)
        }
    }
}
