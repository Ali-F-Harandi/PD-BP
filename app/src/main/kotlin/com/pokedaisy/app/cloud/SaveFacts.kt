package com.pokedaisy.app.cloud

import com.pokedaisy.app.companion.data.Gen3Text
import com.pokedaisy.app.companion.data.save.Gen3SaveFile
import com.pokedaisy.app.companion.data.save.Gen3SaveFormat
import java.security.MessageDigest

/**
 * What a save file says, for the sync rule ([SyncPlanner]): its identity, whether it holds anything, and for a Gen 3
 * game how far it is.
 *
 * [sha1] is of the save's data only: mGBA and RetroArch write the cartridge clock's 16 bytes after it, and they change
 * every time the file is flushed, so hashing them would make every play look like progress (and every device a conflict).
 */
class SaveFacts(
    val sha1: String,
    val size: Int,
    /** All 0xFF or all 0x00: what a cartridge holds before its first save. Never "progress". */
    val blank: Boolean,
    /** A Gen 3 save neither of whose slots is intact (the game would call it corrupted). Never uploaded over a cloud save. */
    val unreadable: Boolean,
    val summary: SaveSummary?,
) {
    companion object {
        /** The data part of a save: anything past the last whole 512 bytes is the clock footer. */
        fun dataLength(size: Int) = if (size > 512 && size % 512 != 0) size - size % 512 else size

        fun sha1Of(bytes: ByteArray): String {
            val md = MessageDigest.getInstance("SHA-1")
            md.update(bytes, 0, dataLength(bytes.size))
            return md.digest().joinToString("") { "%02x".format(it) }
        }

        fun isBlank(bytes: ByteArray): Boolean {
            val n = dataLength(bytes.size)
            if (n == 0) return true
            val first = bytes[0]
            if (first != 0xFF.toByte() && first != 0.toByte()) return false
            for (i in 0 until n) if (bytes[i] != first) return false
            return true
        }

        /**
         * [gameCode]: the ROM header's (BPRE, BPEE, AXVE...), which picks the Gen 3 layout; [retail] = a retail cart (or
         * one edited in place), where the badge flags and the Pokédex sit where the decomp says.
         */
        fun read(bytes: ByteArray, gameCode: String?, retail: Boolean): SaveFacts {
            val blank = isBlank(bytes)
            val format = Gen3SaveFormat.forGameCode(gameCode)
            var unreadable = false
            var summary: SaveSummary? = null
            if (format != null && !blank && bytes.size >= Gen3SaveFile.MIN_SIZE) {
                when (val p = Gen3SaveFile.parse(bytes, format)) {
                    is Gen3SaveFile.Parsed.Ok -> summary = gen3Summary(p.save, retail)
                    is Gen3SaveFile.Parsed.Failed -> unreadable = true
                }
            }
            return SaveFacts(sha1Of(bytes), bytes.size, blank, unreadable, summary)
        }

        private fun gen3Summary(s: Gen3SaveFile, retail: Boolean): SaveSummary {
            val sb2 = s.saveBlock2
            fun u8(b: ByteArray, o: Int) = b[o].toInt() and 0xFF
            fun u16(b: ByteArray, o: Int) = u8(b, o) or (u8(b, o + 1) shl 8)
            fun u32(b: ByteArray, o: Int) = (u16(b, o).toLong() or (u16(b, o + 2).toLong() shl 16))
            fun bits(b: ByteArray, o: Int, n: Int) = (0 until n).count { (u8(b, o + it / 8) shr (it % 8)) and 1 == 1 }
            val badgeFlag = when (s.format) {
                Gen3SaveFormat.FIRERED_LEAFGREEN -> 0x820
                Gen3SaveFormat.EMERALD -> 0x867
                Gen3SaveFormat.RUBY_SAPPHIRE -> 0x807
                // The hacks' own layouts (Legacy, Recharged...): their badge flags aren't mapped here.
                else -> null
            }
            val badges = if (!retail || badgeFlag == null) null else (0 until 8).count { i ->
                val f = badgeFlag + i
                val at = s.format.flagsOff + f / 8
                at < s.saveBlock1.size && (u8(s.saveBlock1, at) shr (f % 8)) and 1 == 1
            }
            return SaveSummary(
                trainer = Gen3Text.decode(sb2, 0, 7).trim().takeIf { it.isNotEmpty() },
                trainerId = u32(sb2, 0x0A),
                playMinutes = u16(sb2, 0x0E) * 60 + u8(sb2, 0x10),
                badges = badges,
                // SaveBlock2.pokedex (+0x18): owned[52] at +0x10, seen[52] at +0x44; 386 species.
                dexCaught = if (retail) bits(sb2, 0x28, 386) else null,
                dexSeen = if (retail) bits(sb2, 0x5C, 386) else null,
                saveCounter = s.counter,
            )
        }
    }
}
