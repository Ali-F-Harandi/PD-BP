package com.pokedaisy.app

import java.io.InputStream
import org.tukaani.xz.XZInputStream

/**
 * xdelta3's LZMA secondary compression ([XdeltaPatch.Secondary], compressor id 2): each of the three section kinds
 * is one .xz stream running through the whole patch, flushed at every window, so a window's piece only unpacks
 * after the pieces before it. One instance per pass over a patch.
 */
class XdeltaLzma : XdeltaPatch.Secondary {
    /** Bytes handed over window by window, read by the section's one decoder. */
    private class Feed : InputStream() {
        private var chunk = ByteArray(0)
        private var at = 0
        fun give(bytes: ByteArray) {
            chunk = if (at >= chunk.size) bytes else chunk.copyOfRange(at, chunk.size) + bytes
            at = 0
        }
        override fun read(): Int = if (at < chunk.size) chunk[at++].toInt() and 0xFF else -1
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (at >= chunk.size) return -1
            val n = minOf(len, chunk.size - at)
            chunk.copyInto(b, off, at, at + n)
            at += n
            return n
        }
    }

    private val feeds = Array(3) { Feed() }
    private val streams = arrayOfNulls<XZInputStream>(3)

    override fun unpack(section: Int, input: ByteArray, size: Int): ByteArray {
        try {
            feeds[section].give(input)
            val stream = streams[section] ?: XZInputStream(feeds[section]).also { streams[section] = it }
            val out = ByteArray(size)
            var done = 0
            while (done < size) {
                val n = stream.read(out, done, size - done)
                if (n <= 0) throw XdeltaPatch.Error(XdeltaPatch.Reason.DAMAGED)
                done += n
            }
            return out
        } catch (e: java.io.IOException) {
            throw XdeltaPatch.Error(XdeltaPatch.Reason.DAMAGED)
        }
    }

    companion object {
        const val ID = XdeltaPatch.SECONDARY_LZMA

        /** The unpacker for [patch]'s secondary compression: null when it has none, an error for one nothing here reads. */
        fun forPatch(patch: XdeltaPatch): XdeltaPatch.Secondary? = when (patch.secondary) {
            0 -> null
            ID -> XdeltaLzma()
            else -> throw XdeltaPatch.Error(XdeltaPatch.Reason.UNSUPPORTED)
        }
    }
}
