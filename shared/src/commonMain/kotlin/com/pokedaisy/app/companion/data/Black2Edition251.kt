package com.pokedaisy.app.companion.data

import kotlin.concurrent.Volatile
import okio.Path

/**
 * Pokémon Black 2 251 Edition (v2.1): US / Europe Black 2 (IREO rev 0) with its data files edited, the 251 species of the
 * first two generations in its wild areas and trainers' teams. Its ARM9, ARM7 and every overlay are retail's byte for byte
 * (so its RAM, save, field and battle code are Black 2's: it runs as [GameKind.BLACK2] on [GEN5_BLACK2]), and so are its
 * species' types, stats and moves; it changed 8 files: the wild encounters (`/a/1/2/7`, two zones' rates too), trainers
 * (`/a/0/9/1`, `/a/0/9/2`), evolutions (`/a/0/1/9`), held items (`/a/0/1/6`) and a little text.
 *
 * Told apart by its header's ARM9 overlay table offset ([SIG_OFFSET], [SIG]: the files moved when it was rebuilt) and its
 * wild encounter archive's CRC32 ([ENCOUNTERS_CRC]: nothing in its code marks it). While [black2Edition251],
 * WILD ENCOUNTERS puts back its own rates from the cart ([NdsArt.read251]) and there's no GUIDE (its wild Pokémon and trainers
 * are its own, so HERE, NEXT BOSS and the DEX's AREA would be Black 2's). Another build reads as plain Black 2.
 */
object Black2Edition251 {
    const val CODE = "IREO"
    const val REV = 0
    const val V2_1_SHA1 = "808056d26a7c873ab44811dbb5de0f84d6efbabe"

    /** The header's ARM9 overlay table offset: 0x776A4 in v2.1 (retail's 0x77800). */
    const val SIG_OFFSET = 0x50L
    const val SIG = 0x000776A4L

    /** `/a/1/2/7`, the zones' wild encounter sets: its CRC32 in v2.1 (retail's is 0x7EAF56BE), and where v2.1 keeps it
     * (what the website checks, without a file system to walk). */
    const val ENCOUNTERS = "/a/1/2/7"
    const val ENCOUNTERS_CRC = 0x023AFAC2L
    const val ENCOUNTERS_AT = 0x0C874A00L
    const val ENCOUNTERS_SIZE = 41500

    /** Whether [read] (cart offset, length) is this build: Black 2's header, its own encounter archive. */
    fun matches(read: (Long, Int) -> ByteArray?): Boolean {
        val header = read(0, 0x200)?.takeIf { it.size == 0x200 } ?: return false
        if (asciiString(header, 0x0C, 4) != CODE || (header[0x1E].toInt() and 0xFF) != REV) return false
        if (u32le(header, SIG_OFFSET.toInt()) != SIG) return false
        val file = NdsArt.file(read, header, ENCOUNTERS) ?: return false
        return crc32(file) == ENCOUNTERS_CRC
    }

    /** [matches] on a plain ROM file. */
    fun matches(rom: Path): Boolean = runCatching { withRomFile(rom) { matches(it.cartReader()) } }.getOrDefault(false)

    /** Its tables from the cart ([NdsArt.read251]: the zones' wild rates); null until read, or for another game. */
    @Volatile var data: Black2Redux.Data? = null
}
