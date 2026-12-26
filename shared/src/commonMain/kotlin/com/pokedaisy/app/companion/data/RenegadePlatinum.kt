package com.pokedaisy.app.companion.data

import kotlin.concurrent.Volatile
import okio.Path

/**
 * Pokémon Renegade Platinum (v1.3.0): Drayano's hack, retail Platinum (USA rev 1) edited in place. Its header is the
 * retail cart's (CPUE rev 1) and so are its ARM9 (but the shiny check's one word), its field overlays and its RAM: the
 * save, party, bag, field and battle structs read as Platinum's ([GEN4_PLATINUM_US]'s addresses, checked headless on a
 * new game). It's told apart by its code: overlay 16 (the battle's) points its type-matchup lookups at a chart of its own
 * in overlay 21 ([SIG_OFFSET] holds [SIG]; retail's is 0x0226ECD5), the overlays uncompressed at fixed cart offsets, so
 * another build fails the check and reads as plain Platinum.
 *
 * It runs as [GameKind.PLATINUM] on Platinum's reader with [GEN4_RENEGADE_PLATINUM] and, while [renegadePlatinum], its own tables,
 * all read from the player's cart by [NdsArt.readRenegade] ([data]): its species' types (Fairy as type 9, "???"'s slot),
 * its moves' types, powers and categories, Gen 6's type chart, its machines (five TMs teach other moves), its icon palettes
 * and its maps' wild encounter rates. Its "Classic" patch shares every one of these places (only its species' types and
 * stats differ), so it matches too and reads its own; so do the shiny rate and Speed Up patches (a few bytes of code each).
 */
object RenegadePlatinum {
    const val CODE = "CPUE"
    const val REV = 1
    /** The build mapped. */
    const val V1_3_0_SHA1 = "d4ee068b7e0a19a848436369f145e3154afe13ca"
    /** v1.3.0 with its "Classic" patch: only the species' data differs (pl_personal.narc). */
    const val V1_3_0_CLASSIC_SHA1 = "8b9d933ed88dd5bffed1e96e229db568b5dad237"
    /** v1.3.0 with its "ShinyRate_1_4096" patch: one byte of the shiny check (cart 0x79E50). */
    const val V1_3_0_SHINY_4096_SHA1 = "f4011800c9513892d862e71c93a08eaf7056acec"
    /** v1.3.0 with its "ShinyRate_1_8192" patch: the same byte. */
    const val V1_3_0_SHINY_8192_SHA1 = "51bff1a74f5759ed799a9698c3df21ab07269507"
    /** v1.3.0 with its "SpeedUpPatch" (instant text, quick HP / EXP bars, no 30 fps cap): 21 bytes of the ARM9 and
     * battle overlay 16, none of them a place this app reads or calls, so [matches] and every table below still hold. */
    const val V1_3_0_SPEED_UP_SHA1 = "b26f7412bbd3309a1638c571864ea0b6cb71d20e"
    /** Every v1.3.0 build named above (the add-on patches stack, so other combinations match [matches] without a title). */
    val V1_3_0_PATCH_SHA1S = listOf(V1_3_0_CLASSIC_SHA1, V1_3_0_SHINY_4096_SHA1, V1_3_0_SHINY_8192_SHA1, V1_3_0_SPEED_UP_SHA1)
    /** v1.2.0: v1.3.0's ARM9 and every place below byte for byte, one data byte apart in overlay 16 and 12 data files
     * (species, moves, trainers, encounters...) of its own, which [NdsArt.readRenegade] reads through the file system. */
    const val V1_2_0_SHA1 = "381f9eef44564602a5f6469ee8c390fbb8ebac3a"

    /**
     * Following Renegade Platinum v1.2.0 (chensquared's merge of v1.2.0 with Mikelan98 and AdAstra's Following Platinum; its
     * official xdelta over US rev 1, which players also call "v2.0"): v1.2.0's data files and ARM9 tables, but its header
     * says rev 0, its files moved and its battle overlay keeps retail's chart pointer. v1.2.0's chart, byte for byte, sits in
     * a file of its own at [FOLLOWING_TYPE_CHART_OFFSET], which no other cart has there: that's how it's told apart.
     */
    const val FOLLOWING_V1_2_0_SHA1 = "9fe37a855782265c8567d5d19aebe6a8ebae9bd6"
    const val FOLLOWING_REV = 0
    const val FOLLOWING_TYPE_CHART_OFFSET = 0xC1D23CL
    /** The chart's second word (its first triples: NORMAL on ROCK x0.5, NORMAL on STEEL ...), the website's check too. */
    const val FOLLOWING_SIG_OFFSET = FOLLOWING_TYPE_CHART_OFFSET + 4
    const val FOLLOWING_SIG = 0x02000A01L
    /**
     * Following Platinum v1.1.2's Fairy Type build: Following Platinum (retail's world, species and moves) with Gen 6's types,
     * its species' types and its moves in its own data files and Gen 6's chart in a shape of its own where retail keeps its
     * chart in battle overlay 16 ([FAIRY_CHART_OFFSET]): the type pairs, two bytes each (FE FE before the ones Foresight
     * skips, FF FF at the end), then a nibble a pair, high first, the multiplier x2 ([packedChart]). Following Renegade's
     * overlay holds the same packed chart (equal to its chart file), so it's checked first. Read on Renegade's path, but its
     * world is Platinum's: the GUIDE stays ([platinumWorld]).
     */
    const val FOLLOWING_FAIRY_V1_1_2_SHA1 = "0ae2e5d4ef2ce847ed614d0dd67530a267556ee9"
    const val FAIRY_CHART_OFFSET = 0x210194L
    /** Its first two pairs (NORMAL on ROCK, NORMAL on STEEL), where retail's first triple and a half sit: the website's check too. */
    const val FAIRY_SIG = 0x08000500L

    /**
     * Platinum Redux v4.0 (its standard, HC and TC6 builds): US Platinum rev 0 with its data files rewritten (219 species
     * retyped, 358 moves changed, its own machines, trainers and wild Pokémon) and the type chart kept in retail's format and
     * place in battle overlay 16 ([REDUX_CHART_OFFSET], 13 matchups of its own; TC6 Gen 6's without Fairy; HC every immunity
     * a resistance). No Fairy type. Its ARM9 is retail's layout, uncompressed at 0x4000, so every table below is where
     * Renegade's is. Told apart by its machines: TM01 and TM02 ([REDUX_SIG], at [TM_MOVES_OFFSET]) are its own in all three.
     */
    const val PLATINUM_REDUX_V4_0_SHA1 = "0f073925b258e071b4ed2e5451f908a33e3df04b"
    const val PLATINUM_REDUX_V4_0_HC_SHA1 = "aca028376ebec8952c57522564ef37e49b40c6f1"
    const val PLATINUM_REDUX_V4_0_TC6_SHA1 = "f9d832a5b1c477229f6fc617a5de62ce8aa1b3b7"
    val PLATINUM_REDUX_SHA1S = listOf(PLATINUM_REDUX_V4_0_SHA1, PLATINUM_REDUX_V4_0_HC_SHA1, PLATINUM_REDUX_V4_0_TC6_SHA1)
    /** Overlay 16 (cart 0x209400 in all three builds) + 0x33B94: retail's { attacker, defender, x10 } triples. */
    const val REDUX_CHART_OFFSET = 0x23CF94L
    /** TM01 and TM02's moves (34 and 416; retail's 264 and 337), the website's check too. */
    const val REDUX_SIG = 0x01A00022L

    /**
     * Platinum Kaizo (its Nightmare build): US Platinum rev 1 edited in place under a game code of its own, [KAIZO_CODE], which
     * every reader of a DS cart's code turns into Platinum's ([dsCartCode]; pk_nds_field.cpp's `pk_nds_cart_code`). Its ARM9
     * is retail's layout (468 words apart, none at a table's place), its field, party and battle structs where Platinum has
     * them, 344 moves changed, its own machines, trainers and wild Pokémon, no species retyped and no Fairy type. Battle overlay
     * 16 grew by 0x20 bytes, so retail's chart, byte for byte, sits 0x1C further on: [KAIZO_CHART_OFFSET]. melonDS lists no
     * such code and gave it an 8 KB save chip, where Platinum's save can't fit (melonds-pokedaisy-mmap.patch).
     */
    const val KAIZO_CODE = "JAK7"
    const val KAIZO_NIGHTMARE_SHA1 = "e8d13c6504406324a4a9ea9daf8d6bd409f8a644"
    /** Overlay 16 (cart 0x1DC600) + 0x33BB0: { attacker, defender, x10 } triples. */
    const val KAIZO_CHART_OFFSET = 0x2101B0L
    /** The chart's first word (NORMAL on ROCK x0.5, NORMAL on STEEL ...), the website's check too. */
    const val KAIZO_SIG = 0x00050500L

    /** Whether [read] is Platinum Redux's cart. */
    fun platinumRedux(read: (Long, Int) -> ByteArray?): Boolean = typeChartOffset(read) == REDUX_CHART_OFFSET

    /** The packed chart [FAIRY_CHART_OFFSET] holds, as [Data.typeChart] keys it (atk * 100 + def -> percent, 1x left out), or
     * null if [c] isn't one. */
    fun packedChart(c: ByteArray): Map<Int, Int>? {
        fun at(i: Int) = c.getOrNull(i)?.toInt()?.and(0xFF) ?: -1
        val pairs = ArrayList<Pair<Int, Int>>()
        var i = 0
        while (!(at(i) == 0xFF && at(i + 1) == 0xFF)) {
            if (at(i) < 0) return null
            pairs += at(i) to at(i + 1)
            i += 2
        }
        i += 2
        while (at(i) == 0) i++
        if (at(i) != 0xFF || at(i + 1) != 0xFF) return null
        i += 2
        val out = HashMap<Int, Int>()
        for ((n, p) in pairs.withIndex()) {
            val b = at(i + n / 2).takeIf { it >= 0 } ?: return null
            val nibble = if (n % 2 == 0) b shr 4 else b and 0x0F
            if (p.first == 0xFE) continue
            val pct = nibble * 50
            if (pct != 100) out[p.first * 100 + p.second] = pct
        }
        return out
    }

    /** The Fairy Type build is running: Renegade's reading over Platinum's world (set with [renegadePlatinum]). */
    @Volatile var platinumWorld = false

    /** Whether [read] is the Fairy Type build's cart. */
    fun fairyType(read: (Long, Int) -> ByteArray?): Boolean = typeChartOffset(read) == FAIRY_CHART_OFFSET

    /** The chart's first 12 bytes in every build. */
    private val CHART_HEAD = byteArrayOf(0, 0, 0x0A, 0, 1, 0x0A, 0, 2, 0x0A, 0, 3, 0x0A)

    /** Overlay 16 (cart 0x207200, RAM 0x0223B140) at RAM 0x02254FA0: the first of its type chart's pointers, Thumb-tagged. */
    const val SIG_OFFSET = 0x221060L
    const val SIG = 0x021E9F81L

    /** Cart offsets of what [NdsArt.readRenegade] reads past the file system (the build is pinned by [matches]). */
    /** Its type chart in overlay 21 (cart 0x296A00, RAM 0x021D0D80) at RAM 0x021E9F80: { attacker, defender, x10 } triples,
     * all 18 x 18 of them, the foresight pair after 0xFE, 0xFF at the end. */
    const val TYPE_CHART_OFFSET = 0x2AFC00L
    /** The ARM9 (uncompressed at 0x4000): sPokemonIconPaletteIndex (0x020F0780), by species / form id. */
    const val ICON_PALETTES_OFFSET = 0x4000L + 0xF0780
    const val ICON_PALETTES_SIZE = 0x21C
    /** sTMHMMoves (0x020F0BFC): TM01 .. TM92, then HM01 .. HM08. */
    const val TM_MOVES_OFFSET = 0x4000L + 0xF0BFC
    /** sMapHeaders (0x020E601C): 593 of 24 bytes, the wild encounter set a u16 at +0x0E (0xFFFF none). */
    const val MAP_HEADERS_OFFSET = 0x4000L + 0xE601C
    const val MAP_HEADER_COUNT = 593

    /** Whether [read] (cart offset, length) is this build's cart. */
    fun matches(read: (Long, Int) -> ByteArray?): Boolean = typeChartOffset(read) != null

    /** Where this build's type chart sits on the cart ([TYPE_CHART_OFFSET], Following Renegade's [FOLLOWING_TYPE_CHART_OFFSET],
     * the Fairy Type build's packed one at [FAIRY_CHART_OFFSET], Platinum Redux's at [REDUX_CHART_OFFSET],
     * Platinum Kaizo's at [KAIZO_CHART_OFFSET]), or null for any other cart. */
    fun typeChartOffset(read: (Long, Int) -> ByteArray?): Long? {
        val code = read(0x0C, 4)?.takeIf { it.size == 4 } ?: return null
        if (asciiString(code) == KAIZO_CODE && read(0x1E, 1)?.firstOrNull()?.toInt() == REV)
            return KAIZO_CHART_OFFSET.takeIf { read(KAIZO_CHART_OFFSET, 4)?.takeIf { it.size == 4 }?.let { u32le(it, 0) } == KAIZO_SIG }
        if (asciiString(code) != CODE) return null
        return when (read(0x1E, 1)?.firstOrNull()?.toInt()) {
            REV -> TYPE_CHART_OFFSET.takeIf { read(SIG_OFFSET, 4)?.takeIf { it.size == 4 }?.let { u32le(it, 0) } == SIG }
            FOLLOWING_REV -> FOLLOWING_TYPE_CHART_OFFSET.takeIf { read(FOLLOWING_TYPE_CHART_OFFSET, 12)?.contentEquals(CHART_HEAD) == true }
                ?: FAIRY_CHART_OFFSET.takeIf { read(FAIRY_CHART_OFFSET, 4)?.takeIf { it.size == 4 }?.let { u32le(it, 0) } == FAIRY_SIG }
                ?: REDUX_CHART_OFFSET.takeIf { read(TM_MOVES_OFFSET, 4)?.takeIf { it.size == 4 }?.let { u32le(it, 0) } == REDUX_SIG }
            else -> null
        }
    }

    /** [matches] on a plain ROM file. */
    fun matches(rom: Path): Boolean = runCatching { withRomFile(rom) { matches(it.cartReader()) } }.getOrDefault(false)

    /** Its tables from the player's cart ([NdsArt.readRenegade]); null until read, or for another game. */
    class Data(
        /** By species id (its personal records: Fairy is 9). */
        val speciesTypes: Map<Int, SpeciesTypes>,
        /** By move id: the cart's names, types and powers. */
        val moveData: Map<Int, MoveInfo>,
        /** By move id: 0 physical, 1 special, 2 status (the move's own, as Gen 4 keeps it). */
        val moveCategories: Map<Int, Int>,
        /** atkType * 100 + defType -> percent (the app's charts' key), pairs at 100 left out. */
        val typeChart: Map<Int, Int>,
        /** TM01 .. TM92, HM01 .. HM08: each machine's move. */
        val machines: IntArray,
        /** Each species / form id's icon palette (sPokemonIconPaletteIndex). */
        val iconPalettes: ByteArray,
        /** WILD ENCOUNTERS' cart rates: map header, walking rate, surfing rate, ... (MgbaCore.pkNdsWildRates). */
        val wildRates: IntArray,
    ) {
        /** Whether a species has type 9 as Fairy; where none does (Platinum Redux, Platinum Kaizo) 9 is still retail's "???". */
        val fairy = speciesTypes.values.any { it.type1 == FAIRY || it.type2 == FAIRY }
    }

    private const val FAIRY = 9

    @Volatile var data: Data? = null

    /** English type names by the hack's ids: Gen 4's, Fairy in "???"'s place (its own text calls 9 Fairy) unless its cart has
     * no Fairy species ([Data.fairy]). */
    val typeNames: Map<Int, String>
        get() = if (data?.fairy == false) com.pokedaisy.app.companion.data.typeNames else typeNamesGlazed
}
