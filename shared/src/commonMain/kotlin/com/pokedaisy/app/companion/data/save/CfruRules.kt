package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.EggMoves
import com.pokedaisy.app.companion.data.Gen3Text

/**
 * A CFRU game's tables (Unbound, Radical Red): where FireRed rev 0's code points for each (CFRU repoints them and keeps
 * the code), plus what no FireRed pointer leads to - gTMHMMoves (found by its HM moves: Cut, Fly,
 * Surf, Strength in a row after the TMs) and gExperienceTables (256 levels a row) - and the counts its Pokédex config
 * gives.
 */
data class CfruTables(
    val family: String,
    val speciesInfo: Long,
    val speciesNames: Long,
    val moveNames: Long,
    val battleMoves: Long,
    val items: Long,
    val abilityNames: Long,
    val learnsets: Long,
    val tmhmLearnsets: Long,
    val evolutions: Long,
    val speciesToNational: Long,
    val tmMoves: Long,
    val expTables: Long,
    val speciesCount: Int,
    val nationalCount: Int,
    /** The regional dex as species ids ([regionalCount] of them); 0 = none, every species counts. */
    val regionalSpecies: Long = 0,
    val regionalCount: Int = 0,
    val tms: Int = 120,
    /** The last move the names table really names (a translation's runs into other text past it: Spanish Unbound's 922;
     * French stops at 893, Max Moves after). */
    val lastNamedMove: Int = 2047,
    /** A regional dex by number: the dex numbers 1..[regionalByNumber] (Amethyst's 390); 0 = none. */
    val regionalByNumber: Int = 0,
    /** Bytes per ability name: CFRU's 17, Sword and Shield's vanilla 13. */
    val abilityNameLength: Int = 17,
)

/**
 * A CFRU game's [Gen3Rules]: gBaseStats (28 bytes: the hidden ability at +0x1A), level-up moves ({u16 move, u8 level}
 * to level 0xFF), TM / HM compatibility (128 bits a species, the TM's number from its item name), 16 evolutions a
 * species, gItems with FireRed's pocket numbers. Its records keep the hidden ability as the IV word's top bit and are
 * stored unencrypted, the substructs in one order, the checksum 0 (the party's as the game's RAM shows them).
 */
class CfruGen3Rules(private val rom: RomBytes, private val t: CfruTables) : Gen3Rules {
    constructor(rom: ByteArray, t: CfruTables) : this(RomBytes(rom), t)
    private fun off(addr: Long): Int = (addr - 0x08000000L).toInt()
    private fun inRom(addr: Long, n: Int = 1): Boolean = addr >= 0x08000000L && addr + n <= 0x08000000L + rom.size
    private fun u8(addr: Long): Int = rom.u8(off(addr))
    private fun u16a(addr: Long): Int = rom.u16(off(addr))
    private fun u32a(addr: Long): Long = rom.u32(off(addr))
    private fun text(addr: Long, n: Int): String = if (inRom(addr, n)) Gen3Text.decode(rom.copy(off(addr), n), 0, n).trim() else ""
    private fun isSpecies(s: Int) = s in 1 until t.speciesCount
    private fun info(s: Int): Long = t.speciesInfo + s * 28L
    override val typeNames: Map<Int, String>? = Gen3TypeNames.find(rom.whole)
    override fun types(species: Int): IntArray? = if (isSpecies(species)) intArrayOf(u8(info(species) + 6), u8(info(species) + 7)) else null
    override fun moveType(move: Int): Int? = if (move in 1..lastMove) u8(t.battleMoves + move * 12L + 2) else null

    override val eggSpecies: Int get() = t.speciesCount
    override val family: String get() = t.family
    override val nationalCount: Int get() = t.nationalCount
    override val hiddenAbilityBit: Boolean get() = true
    override val plainRecords: Boolean get() = true

    override fun speciesName(species: Int): String? =
        if (isSpecies(species)) text(t.speciesNames + species * 11L, 11).ifEmpty { null }?.takeIf { !it.all { c -> c == '?' } } else null

    override val lastMove: Int by lazy {
        var last = 0
        for (m in 1..minOf(1023, t.lastNamedMove)) {
            val name = text(t.moveNames + m * 13L, 13)
            if (name.isEmpty() || name.all { it == '?' } || u8(t.battleMoves + m * 12L + 4) == 0) break
            last = m
        }
        last
    }
    override fun moveName(move: Int): String? = if (move in 1..lastMove) text(t.moveNames + move * 13L, 13).ifEmpty { null } else null
    override fun basePp(move: Int): Int = if (move in 1..lastMove) u8(t.battleMoves + move * 12L + 4) else 0

    private class Item(val name: String, val pocket: BagPocket?)
    private val itemTable: List<Item?> by lazy {
        val out = ArrayList<Item?>()
        for (i in 0 until 2048) {
            val base = t.items + i * 44L
            // By slot: CFRU's itemId field is often another item's (or junk); the table ends in 0xFF fill.
            if (!inRom(base, 44) || u8(base + 0x1A) > 5) break
            out += Item(text(base, 14), ItemLayout.FIRERED.pockets[u8(base + 0x1A)])
        }
        while (out.isNotEmpty() && out.last() == null) out.removeAt(out.size - 1)
        out
    }
    private fun item(i: Int): Item? = itemTable.getOrNull(i)?.takeIf { i > 0 && it.name.isNotEmpty() && !it.name.all { c -> c == '?' } }
    override fun itemName(item: Int): String? = item(item)?.name
    override fun isMail(item: Int): Boolean = item(item)?.name?.endsWith("Mail") == true
    override fun bagItems(pocket: BagPocket): List<Int> =
        if (pocket == BagPocket.KEY) emptyList() else itemTable.indices.filter { item(it)?.pocket == pocket && it != ITEM_ENIGMA_BERRY }
    override fun pocketOf(item: Int): BagPocket? = item(item)?.pocket?.takeIf { it != BagPocket.KEY }

    /** A TM / HM item's place in gTMHMMoves and the TM bits: TMnn is nn - 1, HMnn the TMs' count + nn - 1. */
    private fun machine(item: Int): Int? {
        val i = item(item)?.takeIf { it.pocket == BagPocket.TMHM } ?: return null
        val n = i.name.drop(2).toIntOrNull() ?: return null
        return when {
            i.name.startsWith("TM") -> (n - 1).takeIf { it in 0 until t.tms }
            i.name.startsWith("HM") -> (t.tms + n - 1).takeIf { n in 1..8 }
            else -> null
        }
    }
    override fun tmHmMove(item: Int): Int? = machine(item)?.let { u16a(t.tmMoves + it * 2L) }?.takeIf { it in 1..lastMove }
    override fun isHm(item: Int): Boolean = item(item)?.let { it.pocket == BagPocket.TMHM && it.name.startsWith("HM") } == true

    override fun abilityName(ability: Int): String = text(t.abilityNames + ability.toLong() * t.abilityNameLength, t.abilityNameLength)
    override fun nationalDex(species: Int): Int? =
        if (isSpecies(species)) u16a(t.speciesToNational + (species - 1) * 2L).takeIf { it in 1..t.nationalCount } else null
    /** The two abilities, then the hidden one where the species has one (an [abilityNum] of 2). */
    override fun abilities(species: Int): List<Int> {
        if (!isSpecies(species)) return listOf(0)
        val a = u8(info(species) + 22)
        val b = u8(info(species) + 23).takeIf { it != 0 } ?: a
        val h = u8(info(species) + 0x1A)
        return if (h != 0) listOf(a, b, h) else if (b == a) listOf(a) else listOf(a, b)
    }
    override fun genderRatio(species: Int): Int = if (isSpecies(species)) u8(info(species) + 16) else 255
    override fun baseStats(species: Int): IntArray = if (isSpecies(species)) IntArray(6) { u8(info(species) + it) } else IntArray(6)
    /** gExperienceTables: a row of 256 levels per growth rate. */
    override fun expForLevel(species: Int, level: Int): Long {
        if (!isSpecies(species) || level !in 0..100) return 0
        val rate = u8(info(species) + 19)
        return if (rate > 5) 0 else u32a(t.expTables + (rate * 256L + level) * 4)
    }
    override val unown: Int get() = 201
    override val wurmpleLine: IntRange get() = 265..269
    override val shedinja: Int get() = 303

    private class Evo(val method: Int, val param: Int, val target: Int)
    private val evolutions: Array<List<Evo>> by lazy {
        Array(t.speciesCount) { s ->
            if (s == 0) emptyList() else (0 until 16).mapNotNull { i ->
                val r = t.evolutions + (s * 16L + i) * 8
                if (!inRom(r, 8)) null else Evo(u16a(r), u16a(r + 2), u16a(r + 4)).takeIf { it.method != 0 && isSpecies(it.target) }
            }
        }
    }
    private val preEvolution: IntArray by lazy {
        IntArray(t.speciesCount).also { pre -> evolutions.forEachIndexed { s, l -> l.forEach { if (pre[it.target] == 0) pre[it.target] = s } } }
    }
    /** EVO_TRADE (5) and EVO_TRADE_ITEM (6), CFRU's as FireRed's. */
    override val tradeEvolutions: List<TradeEvolution> by lazy {
        evolutions.withIndex().flatMap { (s, l) ->
            l.filter { it.method == 5 || it.method == 6 }.map { TradeEvolution(s, if (it.method == 6) it.param else 0, it.target) }
        }
    }

    /** Its level-up moves up to [level], the TMs / HMs its bits allow, and its pre-evolutions'. */
    override fun learnable(species: Int, level: Int): Set<Int> {
        val out = HashSet<Int>()
        var s = species
        var guard = 0
        while (isSpecies(s) && guard++ < 4) {
            val p = u32a(t.learnsets + s * 4L)
            if (inRom(p)) for (i in 0 until 128) {
                val e = p + i * 3L
                if (!inRom(e, 3)) break
                val lv = u8(e + 2)
                if (lv == 0xFF) break
                if (lv <= level) u16a(e).takeIf { it in 1..lastMove }?.let { out += it }
            }
            val bits = t.tmhmLearnsets + s * 16L
            if (inRom(bits, 16)) for (b in 0 until t.tms + 8) {
                if ((u8(bits + b / 8) shr (b % 8)) and 1 == 1) u16a(t.tmMoves + b * 2L).takeIf { it in 1..lastMove }?.let { out += it }
            }
            s = preEvolution[s]
        }
        return out
    }

    private val eggs: Map<Int, List<Int>>? by lazy { EggMoves.gba(read = rom::at) }
    override fun eggMoves(species: Int): Set<Int>? = eggs?.let { e -> familyEggMoves(species, preEvolution) { e[it].orEmpty() } }

    private val regional: Set<Int>? by lazy {
        if (t.regionalSpecies == 0L) null else (0 until t.regionalCount).map { u16a(t.regionalSpecies + it * 2L) }.toSet()
    }
    override fun inRegionalDex(species: Int): Boolean = when {
        regional != null -> species in regional!!
        t.regionalByNumber > 0 -> nationalDex(species)?.let { it <= t.regionalByNumber } == true
        else -> nationalDex(species) != null
    }

    private companion object { const val ITEM_ENIGMA_BERRY = 175 }
}

/** Unbound v2.1.1.1 (English): its tables, each found where FireRed rev 0's code points in the ROM (CFRU repoints
 * them), its Pokédex's counts and Borrius list (POKEDEX_UNBOUND). */
val CFRU_UNBOUND = CfruTables(
    family = "unbound", speciesInfo = 0x099E0C9CL, speciesNames = 0x0966A98CL, moveNames = 0x08A40A10L,
    battleMoves = 0x08A769AFL, items = 0x08876200L, abilityNames = 0x08A36398L, learnsets = 0x09A2457CL,
    tmhmLearnsets = 0x09650484L, evolutions = 0x099F3A7AL, speciesToNational = 0x09A41FECL,
    tmMoves = 0x09A42B2AL, expTables = 0x08A79560L, speciesCount = 1294, nationalCount = 905,
    regionalSpecies = 0x09A3F398L, regionalCount = 498,
)

/** Unbound's French translation: English's tables with the text replaced in place, but its move names moved (each
 * literal pool that loads English's 0x08A40A10 holds this), named to 893 (the Max Moves past it have none). The Italian
 * and Spanish ("No ZA") ones are English's tables; Spanish's move names run into other text past 922. */
val CFRU_UNBOUND_FR = CFRU_UNBOUND.copy(moveNames = 0x081B2980L)
val CFRU_UNBOUND_ES = CFRU_UNBOUND.copy(lastNamedMove = 922)

/** Radical Red v4.1: the same way (POKEDEX_RADICAL_RED); one Pokédex, every species counts. */
val CFRU_RADICAL_RED = CfruTables(
    family = "radical-red", speciesInfo = 0x097B98ECL, speciesNames = 0x094042CCL, moveNames = 0x090F3188L,
    battleMoves = 0x091521D0L, items = 0x093C0000L, abilityNames = 0x090E32C0L, learnsets = 0x0980175CL,
    tmhmLearnsets = 0x093E6DB4L, evolutions = 0x097CD9B0L, speciesToNational = 0x098218F0L,
    tmMoves = 0x098224B8L, expTables = 0x0915514CL, speciesCount = 1376, nationalCount = 1025,
)

/** Amethyst v1.3.0: 100 TMs, then HM01-HM06 (Cut, Fly, Surf, Strength, Rock Smash, Rock Climb); its own dex numbers to
 * 690, the first 390 its regional dex. */
val CFRU_AMETHYST_V1_3_0 = CfruTables(
    family = "amethyst", speciesInfo = 0x09BC257CL, speciesNames = 0x0986315CL, moveNames = 0x08931964L,
    battleMoves = 0x089B6358L, items = 0x0872DB0CL, abilityNames = 0x089272F8L, learnsets = 0x09C04590L,
    tmhmLearnsets = 0x0984D5C8L, evolutions = 0x09BD4F3CL, speciesToNational = 0x09C1E4B8L,
    tmMoves = 0x09C1EF1EL, expTables = 0x089C419CL, speciesCount = 1268, nationalCount = 690, tms = 100, regionalByNumber = 390,
)

/** Amethyst v1.4.1 / v1.4.3: v1.3.0's game with its tables moved (26 more species); v1.4.3 moved the names and moves again. */
val CFRU_AMETHYST_V1_4_1 = CFRU_AMETHYST_V1_3_0.copy(
    speciesInfo = 0x09A98390L, speciesNames = 0x09864F38L, moveNames = 0x08958398L, battleMoves = 0x089FFCA8L,
    abilityNames = 0x0894DD1CL, learnsets = 0x09ADB8D0L, tmhmLearnsets = 0x0984D5ECL, evolutions = 0x09AAB2FCL,
    speciesToNational = 0x09AF5F14L, tmMoves = 0x09AF69EEL, expTables = 0x08A0DAECL, speciesCount = 1294,
)
val CFRU_AMETHYST_V1_4_3 = CFRU_AMETHYST_V1_4_1.copy(
    moveNames = 0x08959A8CL, battleMoves = 0x08A01AB8L, abilityNames = 0x0894F410L, expTables = 0x08A0F8FCL,
)

/** GS Chronicles v2.7.6: 120 TMs (no HM items), its own numbers to 910, the Johto list of 501 species ids. */
val CFRU_GS_CHRONICLES = CfruTables(
    family = "gs-chronicles", speciesInfo = 0x09798E18L, speciesNames = 0x0941995CL, moveNames = 0x09CF5268L,
    battleMoves = 0x09D10BE3L, items = 0x08F70000L, abilityNames = 0x09CEA7C8L, learnsets = 0x097DD63CL,
    tmhmLearnsets = 0x09400484L, evolutions = 0x097AC008L, speciesToNational = 0x097FB248L,
    tmMoves = 0x097FBD88L, expTables = 0x09D13854L, speciesCount = 1313, nationalCount = 910,
    regionalSpecies = 0x097F8556L, regionalCount = 501,
)

/** Sword and Shield Ultimate Plus v1.2.1.2 (its Casual / Performance patches share every table): one dex of 898. */
val CFRU_SWORD_SHIELD = CfruTables(
    family = "sword-shield", speciesInfo = 0x099AFBECL, speciesNames = 0x096184B8L, moveNames = 0x094B277CL,
    battleMoves = 0x094BFA7CL, items = 0x093C0000L, abilityNames = 0x094A9324L, learnsets = 0x099F4D98L,
    tmhmLearnsets = 0x096002B4L, evolutions = 0x099C2C06L, speciesToNational = 0x09A11274L,
    tmMoves = 0x09A11DDCL, expTables = 0x094C24E8L, speciesCount = 1268, nationalCount = 898, abilityNameLength = 13,
)
