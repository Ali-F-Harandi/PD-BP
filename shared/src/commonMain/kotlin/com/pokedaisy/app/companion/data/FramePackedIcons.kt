package com.pokedaisy.app.companion.data

/**
 * Party icons packed a frame at a time, as newer builds of pokeemerald-expansion keep them (Generation 3 Evolved v1.1.6 and
 * later, Super Emerald v1.8): gSpeciesInfo's iconSprite points at one of these instead of at the 1 KB of tiles. Known by its
 * header, so a game needs nothing in its config. Worked out from v1.1.7 against v1.0.22's plain icons: all 1,576 come out the
 * same (Gen3EvolvedDecodeTest).
 *  - header: 0x0F, the frame count (2), u16 4; then u16, the second frame's place, counted from byte 2;
 *  - a frame, until its 512 bytes are full: a u16, even = that many zero bytes; odd = (its bits 9-15, plus 1) u16s as they
 *    are, then (its bits 1-7) u16s of zeros.
 */
internal object FramePackedIcons {
    /** As many bytes as a packed icon can take (the longest seen is 954). */
    const val MAX_BYTES = 1152

    fun isPacked(b: ByteArray): Boolean =
        b.size >= DATA && u8(b, 0) == 0x0F && u8(b, 1) == 2 && u16(b, 2) == 4 && u16(b, 4) in 4 until MAX_BYTES

    /** Both frames (32x64, 4bpp, vanilla's layout), or null when the blob doesn't add up. */
    fun unpack(b: ByteArray): ByteArray? = runCatching {
        if (!isPacked(b)) return null
        val out = ByteArray(2 * FRAME_BYTES)
        var at = DATA
        for (frame in 0 until 2) {
            if (frame == 1 && at != 2 + u16(b, 4)) return null
            var n = frame * FRAME_BYTES
            val end = n + FRAME_BYTES
            while (n < end) {
                val v = u16(b, at)
                at += 2
                if (v == 0) return null
                var zeros = v
                if (v and 1 != 0) {
                    val raw = ((v shr 9) + 1) * 2
                    if (n + raw > end) return null
                    b.copyInto(out, n, at, at + raw)
                    n += raw
                    at += raw
                    zeros = v and 0xFE
                }
                n += zeros
                if (n > end) return null
            }
        }
        out
    }.getOrNull()

    private fun u8(b: ByteArray, o: Int) = b[o].toInt() and 0xFF
    private fun u16(b: ByteArray, o: Int) = u8(b, o) or (u8(b, o + 1) shl 8)

    private const val DATA = 6
    private const val FRAME_BYTES = 512
}
