package com.pokedaisy.app.companion.data

import okio.EOFException
import okio.FileHandle
import okio.FileSystem
import okio.Path
import okio.SYSTEM
import okio.use

/*
 * Reading ROM files with okio (Kotlin Multiplatform) instead of java.io.RandomAccessFile / InputStream and a mapped
 * java.nio buffer, which the iPad build doesn't have.
 */

/** [block] with [rom] open for reading. */
internal inline fun <T> withRomFile(rom: Path, block: (FileHandle) -> T): T = FileSystem.SYSTEM.openReadOnly(rom).use(block)

/** [len] bytes from [off]; throws EOFException where the file is shorter, as RandomAccessFile.readFully did. */
internal fun FileHandle.readFully(off: Long, len: Int): ByteArray {
    val b = ByteArray(len)
    var got = 0
    while (got < len) {
        val n = read(off + got, b, got, len - got)
        if (n < 0) throw EOFException("${len - got} bytes short at ${off + got}")
        got += n
    }
    return b
}

/** Up to [len] bytes from [off]: fewer where the file ends first. */
internal fun FileHandle.readUpTo(off: Long, len: Int): ByteArray {
    val b = ByteArray(len)
    var got = 0
    while (got < len) {
        val n = read(off + got, b, got, len - got)
        if (n <= 0) break
        got += n
    }
    return if (got == len) b else b.copyOf(got)
}

/** The `(offset, length) -> bytes` reader the cart checks take: null where the file is too short. */
internal fun FileHandle.cartReader(): (Long, Int) -> ByteArray? {
    val size = size()
    return { off, len -> if (off < 0 || off + len > size) null else readFully(off, len) }
}

/**
 * A ROM file read little-endian a page at a time, for scans that run through a whole 32 MB file (the old code mapped it;
 * this keeps it off the heap too). The pages read last are kept, 4 MB at most: the scanners follow pointers and calls
 * all over the ROM and come back, and one window that moved with every jump was filled again each time - a game's start
 * read some ROMs' 32 MB hundreds of times over (11 GB in a minute on a phone, bug reports on 1.7.1), the garbage
 * collector never idle.
 */
internal class FileLittleEndian(private val f: FileHandle) : LittleEndianReader {
    private val size = f.size().coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    private val pages = arrayOfNulls<ByteArray>(SLOTS)
    private val numbers = IntArray(SLOTS) { -1 }
    // The page in use: the file's [base, end).
    private var page = ByteArray(0)
    private var base = 0
    private var end = 0

    override fun limit(): Int = size

    /** The page holding the byte at [i] in use. */
    private fun turnTo(i: Int) {
        val number = i ushr PAGE_BITS
        val slot = number and (SLOTS - 1)
        val bytes = pages[slot] ?: ByteArray(1 shl PAGE_BITS).also { pages[slot] = it }
        val from = number shl PAGE_BITS
        val len = minOf(bytes.size, size - from)
        if (numbers[slot] != number) {
            numbers[slot] = -1
            var got = 0
            while (got < len) {
                val n = f.read(from.toLong() + got, bytes, got, len - got)
                if (n <= 0) throw IndexOutOfBoundsException("byte at $i: the file ended at ${from + got}")
                got += n
            }
            numbers[slot] = number
        }
        page = bytes
        base = from
        end = from + len
    }

    /** Where [n] bytes at [i] are in [page], or -1 when they lie across two pages. */
    private fun at(i: Int, n: Int): Int {
        if (i < base || i >= end) {
            if (i < 0 || i > size - n) throw IndexOutOfBoundsException("$n bytes at $i, limit $size")
            turnTo(i)
        }
        if (i > end - n) {
            if (i > size - n) throw IndexOutOfBoundsException("$n bytes at $i, limit $size")
            return -1
        }
        return i - base
    }

    override fun get(i: Int): Byte { val p = at(i, 1); return page[p] }
    override fun getShort(i: Int): Short {
        val p = at(i, 2)
        return if (p < 0) super.getShort(i) else ((page[p].toInt() and 0xFF) or (page[p + 1].toInt() shl 8)).toShort()
    }
    override fun getInt(i: Int): Int { val p = at(i, 4); return if (p < 0) super.getInt(i) else s32le(page, p) }
    override fun getLong(i: Int): Long {
        val p = at(i, 8)
        return if (p < 0) super.getLong(i) else (s32le(page, p).toLong() and 0xFFFFFFFFL) or (s32le(page, p + 4).toLong() shl 32)
    }

    private companion object {
        const val PAGE_BITS = 14
        const val SLOTS = 256
    }
}

/** A key that changes when [file] does (its path, size and time), for per-file caches. */
internal fun fileKey(file: Path): String {
    val m = runCatching { FileSystem.SYSTEM.metadataOrNull(file) }.getOrNull()
    return "$file:${m?.size ?: 0}:${m?.lastModifiedAtMillis ?: 0}"
}

/** The whole of [rom], 1 MiB per read: on Android one 32 MiB read holds a JNI critical lock (stalling GC) for ~20 ms. */
internal fun readRomFile(rom: Path): ByteArray = withRomFile(rom) { f ->
    val size = f.size()
    require(size <= Int.MAX_VALUE) { "$rom is $size bytes" }
    val out = ByteArray(size.toInt())
    var o = 0
    while (o < out.size) {
        val n = f.read(o.toLong(), out, o, minOf(1 shl 20, out.size - o))
        if (n <= 0) break
        o += n
    }
    out
}
