package com.pokedaisy.app.companion.data

import okio.FileHandle
import okio.Path

/**
 * EXP SHARE on a DS cart nobody here has had in hand (German Platinum): its battle EXP routine (BtlCmd_CalcExpGain) should be
 * where pk_nds_field.cpp's EXP_GEN4_CARTS says, worked out from the French and Spanish carts, and is taken only if the player's
 * own cart holds the routine there: the same code as every other Platinum's (USA rev 0 and 1, Europe, France, Spain), the
 * calls out of it left open since they reach other addresses.
 */
internal object DsExpRoutine {
    /** [address] of the routine in ARM9 overlay [overlay]. */
    class Place(val overlay: Int, val address: Long)

    val UNSEEN_CARTS = mapOf(("CPUD" to 0) to Place(16, 0x02241FDCL))

    private const val LENGTH = 0x168
    /** [masked]'s CRC32 of Platinum's routine. */
    const val PLATINUM = 0x660DB118L

    fun at(rom: Path, place: Place): Boolean = runCatching { withRomFile(rom) { at(it, place) } }.getOrDefault(false)

    fun at(f: FileHandle, place: Place): Boolean {
        val (ram, code) = DsRetailCode.overlay(f, f.readFully(0, 0x200), place.overlay) ?: return false
        val o = (place.address - ram).toInt()
        if (place.address < ram || o + LENGTH > code.size) return false
        val routine = masked(code.copyOfRange(o, o + LENGTH))
        return crc32(routine, 0, LENGTH) == PLATINUM
    }

    /** Thumb [code] with each `bl` / `blx` pair as 0000 FFFF. */
    fun masked(code: ByteArray): ByteArray {
        val out = code.copyOf()
        fun top5(o: Int) = (out[o + 1].toInt() and 0xFF) shr 3
        var i = 0
        while (i + 4 <= out.size) {
            if (top5(i) == 0x1E && (top5(i + 2) == 0x1F || top5(i + 2) == 0x1D)) {
                out[i] = 0; out[i + 1] = 0; out[i + 2] = -1; out[i + 3] = -1
                i += 4
            } else i += 2
        }
        return out
    }
}
