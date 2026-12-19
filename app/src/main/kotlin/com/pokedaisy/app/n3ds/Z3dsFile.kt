package com.pokedaisy.app.n3ds

import java.io.File
import java.io.RandomAccessFile

/**
 * A compressed 3DS game (`.zcci`): Azahar's Z3DS container round a cart image, which Azahar plays as it is. The app
 * only needs the cart's first bytes (its header, [N3dsCart.header]), decoded by zstd's decoder in libpokedaisy
 * (pk_zstd_jni.c) - never the whole game.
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

    private const val FIRST_INPUT = 64 * 1024
    /** More compressed input than this never holds just a header. */
    private const val MAX_INPUT = 16 * 1024 * 1024

    /** libpokedaisy (MgbaCore loads it too); false where it can't load (plain JVM tests). */
    private val loaded: Boolean by lazy { runCatching { System.loadLibrary("pokedaisy") }.isSuccess }

    @JvmStatic private external fun nativeHead(input: ByteArray, len: Int, want: Int): ByteArray?
}
