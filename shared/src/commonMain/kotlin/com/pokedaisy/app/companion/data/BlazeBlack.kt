package com.pokedaisy.app.companion.data

import kotlin.concurrent.Volatile
import okio.Path

/**
 * Pokémon Blaze Black / Volt White v3.1: Drayano's hacks, US / Europe Black and White (IRBO / IRAO rev 0) edited in place,
 * each in a Clean build (wild Pokémon, trainers, evolutions, items) and a Full one (also the species' stats and types, their
 * learnsets and some moves). Every overlay is retail's, byte for byte, and so are the ARM7, the RAM and the save: the
 * player's own Black save loads in them headless and reads as Black's, so they run as [GameKind.BLACK] / [GameKind.WHITE]
 * on Black's reader ([GEN5_BLACK] / [GEN5_WHITE]). The ARM9 differs (the machines' table is the cart's own: [Data.machines]).
 *
 * Told apart by their header's maker code: the patches' tool wrote "KX" at 0x10 where retail has "01" ([SIG_OFFSET], [SIG]),
 * the same in all four builds. While [blazeBlack], their own tables come from the player's cart ([NdsArt.readBlazeBlack]):
 * the species' types, the moves' types, powers and categories, the machines and the zones' wild encounter rates. The type
 * chart, the type names and the icons stay Black's (none of them changed); the DEX's pages, learnsets and evolutions were
 * read from the cart already. No GUIDE: their wild Pokémon and trainers are their own.
 */
object BlazeBlack {
    const val CODE_BLACK = "IRBO"
    const val CODE_WHITE = "IRAO"
    const val REV = 0

    const val BLAZE_BLACK_V3_1_CLEAN_SHA1 = "ddffca4a57246cc8bd8890766665a83a49da5b57"
    const val BLAZE_BLACK_V3_1_FULL_SHA1 = "d903e365247cc4b2b225e6faf7b31156f55c9645"
    const val VOLT_WHITE_V3_1_CLEAN_SHA1 = "cfc5bd6320986920794a009ea6faa00b353e9798"
    const val VOLT_WHITE_V3_1_FULL_SHA1 = "2dec01f0d319b914ea76ec8a26bebc4f544e152b"

    val BLAZE_BLACK_SHA1S = listOf(BLAZE_BLACK_V3_1_CLEAN_SHA1, BLAZE_BLACK_V3_1_FULL_SHA1)
    val VOLT_WHITE_SHA1S = listOf(VOLT_WHITE_V3_1_CLEAN_SHA1, VOLT_WHITE_V3_1_FULL_SHA1)

    /** The header's maker code and unit code word: "KX", 2, 0 in these builds ("01" in retail's 0x00023130). */
    const val SIG_OFFSET = 0x10L
    const val SIG = 0x0002584BL

    /** Whether [read] (cart offset, length) is one of these builds. */
    fun matches(read: (Long, Int) -> ByteArray?): Boolean = which(read) != null

    /** Which of the two [read] is: [CODE_BLACK] / [CODE_WHITE], or null for anything else. */
    fun which(read: (Long, Int) -> ByteArray?): String? {
        val code = read(0x0C, 4)?.takeIf { it.size == 4 }?.let { asciiString(it) } ?: return null
        if (code != CODE_BLACK && code != CODE_WHITE) return null
        if (read(0x1E, 1)?.firstOrNull()?.toInt() != REV) return null
        val w = read(SIG_OFFSET, 4)?.takeIf { it.size == 4 } ?: return null
        return code.takeIf { u32le(w, 0) == SIG }
    }

    /** [matches] on a plain ROM file. */
    fun matches(rom: Path): Boolean = runCatching { withRomFile(rom) { matches(it.cartReader()) } }.getOrDefault(false)

    /**
     * A game kit names this cart a hack of Black / White edited in place (`[cart] ownTables`, GameKit.ownTables): read like
     * these builds, with its own tables from the cart, whatever its header's maker code. Set by the activity before the game
     * starts (with the kit's DS cart), false otherwise.
     */
    @Volatile var kitCart = false

    /** These builds, or a cart a kit names ([kitCart]) with Black's / White's header: read with its own tables. */
    fun ownTables(read: (Long, Int) -> ByteArray?): Boolean = which(read) != null || (kitCart && retailHeader(read) != null)

    /** [ownTables] on a plain ROM file. */
    fun ownTables(rom: Path): Boolean = runCatching { withRomFile(rom) { ownTables(it.cartReader()) } }.getOrDefault(false)

    /** [CODE_BLACK] / [CODE_WHITE] for a cart with that code at revision [REV], whatever else its header says. */
    fun retailHeader(read: (Long, Int) -> ByteArray?): String? {
        val code = read(0x0C, 4)?.takeIf { it.size == 4 }?.let { asciiString(it) } ?: return null
        if (code != CODE_BLACK && code != CODE_WHITE) return null
        return code.takeIf { read(0x1E, 1)?.firstOrNull()?.toInt() == REV }
    }

    /** Their tables from the player's cart ([NdsArt.readBlazeBlack]) in the Redux hacks' shape (no chart, icons or item
     * icons: those are Black's); null until read, or for another game. */
    @Volatile var data: Black2Redux.Data? = null
}
