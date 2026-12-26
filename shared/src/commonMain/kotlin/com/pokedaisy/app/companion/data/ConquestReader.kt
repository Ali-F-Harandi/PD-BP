package com.pokedaisy.app.companion.data

import kotlin.concurrent.Volatile

/*
 * Pokemon Conquest (DS; Japan's Pokemon + Nobunaga no Yabou). Not a party-and-badges game: armies of Warriors, each with
 * up to eight linked Pokemon, hold 17 kingdoms, and battles are fought on a grid. So the companion reads it into a state
 * of its own ([ConquestState] on [Telemetry.conquest]), drawn by ConquestScreens.kt.
 *
 * Where everything is: the game keeps one table of pointers to its data (its .dat tables as loaded and the running
 * story's blocks) at a fixed address ([ConquestLayout.pointers]). US rev 0, US rev 1 and Europe share every address;
 * Japan's table is 0x40 later and a few records are shorter (names). All names come from the running game, so a cart in any
 * language shows its own words and nothing of the game is bundled. Worked out on headless captures of the player's own
 * saves (the `conquest*` fixtures), each value checked against the game's screens; the record layouts' field names follow
 * the fan documentation (RanseiLink's and conquest-memory-editing's notes: facts, no code of theirs).
 */

/** Where one build keeps what the companion reads. */
class ConquestLayout(
    /** The pointer table (see [P_SPECIES] and the rest). */
    val pointers: Long,
    val kingdomSize: Int,
    /** The kingdoms' neighbours: a bit stream of 5-bit kingdom ids from this bit on (an unused bit field sits after some). */
    val kingdomLinkBits: IntArray,
    val kingdomSwarmBit: Int,
    val kingdomBattleBit: Int,
    val kingdomNameLen: Int,
    val buildingSize: Int,
    val buildingNameLen: Int,
    val buildingKingdomBit: Int,
    val buildingFunctionBit: Int,
    val skillSize: Int,
    val skillNameLen: Int,
    val skillDurationBit: Int,
    val skillTargetBit: Int,
    /** The byte a kingdom's building records run on to their running state ([Conquest.SITES] x 12 bytes). */
    val buildingStateOff: Int,
) {
    companion object {
        /** USA (rev 0 and 1) and Europe: the same addresses. */
        val WEST = ConquestLayout(
            pointers = 0x020C4D48L, kingdomSize = 0x18, kingdomLinkBits = intArrayOf(91, 96, 101, 106, 128, 133, 138, 143, 148, 153, 160, 165, 170), kingdomSwarmBit = 182, kingdomBattleBit = 175, kingdomNameLen = 10,
            buildingSize = 0x24, buildingNameLen = 18, buildingKingdomBit = 6 * 32 + 24, buildingFunctionBit = 8 * 32 + 28,
            skillSize = 0x1C, skillNameLen = 18, skillDurationBit = 5 * 32 + 29, skillTargetBit = 6 * 32 + 8, buildingStateOff = 119 * 0x24,
        )
        /** Japan: the table 0x40 later, records cut to its shorter names. */
        val JAPAN = ConquestLayout(
            pointers = 0x020C4D88L, kingdomSize = 0x14, kingdomLinkBits = intArrayOf(75, 80, 85, 90, 96, 101, 106, 111, 116, 121, 128, 133, 138), kingdomSwarmBit = 150, kingdomBattleBit = 143, kingdomNameLen = 8,
            buildingSize = 0x20, buildingNameLen = 16, buildingKingdomBit = 6 * 32 + 8, buildingFunctionBit = 7 * 32 + 28,
            skillSize = 0x18, skillNameLen = 14, skillDurationBit = 4 * 32 + 29, skillTargetBit = 5 * 32 + 8, buildingStateOff = 119 * 0x20,
        )

        // The pointer table's entries.
        const val P_SPECIES = 0
        const val P_MONS = 1
        const val P_WARRIORS = 3
        const val P_STORY_WARRIORS = 4
        const val P_PLAYER_NAME = 5
        const val P_BATTLE = 7
        const val P_KINGDOMS = 8
        const val P_ARMIES = 9
        const val P_BUILDINGS = 11
        const val P_EPISODES = 13
        const val P_SESSION = 15
        const val P_ITEMS = 16
        const val P_BATTLE_MAPS = 19
        const val P_MOVES = 20
        const val P_SKILLS = 21
        const val P_ABILITIES = 22
        const val P_MAX_LINKS = 30
        const val POINTERS = 31
    }
}

object Conquest {
    /** USA (rev 0 and 1), Europe, Japan. */
    const val US_CODE = "VPYT"
    const val EU_CODE = "VPYP"
    const val JP_CODE = "VPYJ"
    val CODES = setOf(US_CODE, EU_CODE, JP_CODE)

    const val US_REV0_SHA1 = "cb52f4f8131d790d4d4e805f975e6bd47492ef6d"
    const val US_REV1_SHA1 = "308e1609929dd78dbbff4f531a2cd17f873a3778"
    const val EU_SHA1 = "9a0aea32cd21580e012df5b1cdfc56339a1be6c9"
    /** A European dump whose padding at the end differs (the scene's "[b]"): the game itself is byte for byte the same. */
    const val EU_PADDED_SHA1 = "f4fd6201f83a415d12ec235b9721f9ccc832fc7d"
    const val JP_SHA1 = "4ff157f38fce367f9644dcea21ab492680c861c2"

    const val SPECIES = 200
    const val MONS = 1100
    const val WARRIORS = 252
    const val STORY_WARRIORS = 210
    const val KINGDOMS = 17
    const val SITES = 119
    const val SITES_A_KINGDOM = 7
    const val ITEMS = 134
    const val MOVES = 143
    const val SKILLS = 73
    const val ABILITIES = 128
    const val EPISODES = 38
    /** Two sides of six, then the game's spare slots (no battle seen used them). */
    const val UNITS = 12
    const val UNIT_SIZE = 0x7C
    /** [ConquestCondition.GENDER]'s value for a woman. */
    const val WOMAN = 1

    fun layout(code: String?): ConquestLayout = if (code == JP_CODE) ConquestLayout.JAPAN else ConquestLayout.WEST

    /** The running game's own tables, read once it has loaded them ([readConquestTables]); null before. */
    @Volatile
    var tables: ConquestTables? = null

    /** The running cart's code (one of [CODES]); set by the Poller with the game. */
    @Volatile
    var code: String = US_CODE
        set(v) { if (field != v) { field = v; tables = null } }

    /**
     * Every Warrior's most link with every species ([ConquestWarriorBase.id] * [SPECIES] + species, in percent): from the cart
     * (ConquestArt), else from memory. Not in [tables]: a battle takes that memory for its own things, so what's there is only
     * read when it can be nothing else ([looksLikeLinks]).
     */
    @Volatile
    var maxLinks: ByteArray? = null

    internal fun looksLikeLinks(b: ByteArray): Boolean = b.size == WARRIORS * SPECIES && b.all { it in 0..100 } && b.count { it > 0 } > b.size / 2

    /** Every map the companion's shared pieces look a name up in: the game's id + 1, since 0 means "none" to them and is a
     * real Pokemon (and move, and item) here. */
    val speciesNames: Map<Int, String> get() = tables?.speciesNames.orEmpty()
    val speciesTypes: Map<Int, SpeciesTypes> get() = tables?.speciesTypes.orEmpty()
    val moves: Map<Int, MoveInfo> get() = tables?.moveData.orEmpty()
    val itemNames: Map<Int, String> get() = tables?.itemNames.orEmpty()

    /** The game's type order as the companion's type ids (Gen 3's, whose chart this game uses: checked in ConquestTest). */
    internal val TYPES = intArrayOf(0, 10, 11, 13, 12, 15, 1, 3, 4, 2, 14, 6, 5, 7, 16, 17, 8)
    internal fun type(id: Int): Int = TYPES.getOrElse(id) { TYPE_NONE }

    /** What each entry of a species' evolution range evolves into (Pokemon.dat's own list, the same in every cart). */
    internal val EVOLVED = intArrayOf(
        1, 2, 3, 4, 5, 6, 7, 9, 10, 11, 13, 15, 16, 18, 20, 21, 23, 24, 26, 27, 29, 31, 32, 34, 35, 37, 38, 40, 41, 43, 45, 46, 48, 50, 52, 54, 56, 58,
        60, 61, 63, 64, 66, 67, 69, 70, 72, 74, 76, 77, 79, 80, 82, 83, 85, 86, 88, 90, 91, 93, 94, 96, 98, 99, 101, 102, 104, 106, 107, 109, 110, 112,
        113, 115, 116, 118, 119, 121, 122, 124, 125, 127, 128, 130, 131, 133, 134, 136, 138, 140, 142, 144, 145, 147, 149, 150, 152, 154, 156, 158,
        160, 161, 163, 165, 167, 169, 171, 173, 175, 178, 181, 183, 188,
    )

    /** A move's reach (WazaRange.dat): the tiles it hits, as bits of [RANGE_GRID]. */
    internal val RANGES = intArrayOf(
        0x1, 0x2, 0x202, 0x2000202, 0xAA, 0x1FE, 0x106, 0x104, 0x304, 0x3000602, 0x100048A, 0x200, 0x2000000, 0x3000402, 0x27000506, 0x1000600,
        0x27000600, 0x2000200, 0x24000304, 0x300068A, 0x1000602, 0x1000706,
    )

    /** Which of a range's bits each tile of a 5 x 6 grid is, top row first; the attacker stands on bit 0 (row 3, column 2), facing up. */
    val RANGE_GRID = intArrayOf(28, 29, 25, 26, 27, 23, 24, 9, 10, 11, 22, 8, 1, 2, 12, 21, 7, 0, 3, 13, 20, 6, 5, 4, 14, 19, 18, 17, 16, 15)

    /** The link a Pokemon has from its experience: the most L with (2L^3 + 9L^2 + 15013L) / 300 in it. */
    fun link(exp: Int): Int {
        var l = 0
        while (l < 100) {
            val n = l + 1L
            if ((2 * n * n * n + 9 * n * n + 15013 * n) / 300 > exp) break
            l++
        }
        return l
    }

    /** How far towards the next link point, in hundredths (the game's "17.40"). */
    fun linkHundredths(exp: Int): Int {
        val l = link(exp)
        if (l >= 100) return 0
        fun e(n: Long) = (2 * n * n * n + 9 * n * n + 15013 * n) / 300
        val from = e(l.toLong())
        return (((exp - from) * 100) / (e(l + 1L) - from).coerceAtLeast(1)).toInt().coerceIn(0, 99)
    }
}

/** What an evolution or a Warrior's rise asks for; [value]'s meaning goes with it. */
enum class ConquestCondition {
    /** A stat of at least [ConquestNeed.value]. */
    HP, ATTACK, DEFENSE, SPEED,
    LINK,
    /** In battle in kingdom [ConquestNeed.value]. */
    KINGDOM,
    /** Linked with a man (1) / woman (2). */
    GENDER,
    /** Its Warrior holds item [ConquestNeed.value]. */
    ITEM,
    /** It wins a Warrior over (a defeated one offers to join). */
    JOIN_OFFER,
    /** Episode [ConquestNeed.value] done / being played. */
    AFTER_EPISODE, DURING_EPISODE,
    /** Warrior [ConquestNeed.value] (a story index) in the army but in another kingdom / in the same kingdom. */
    WARRIOR_AWAY, WARRIOR_HERE,
    /** [ConquestNeed.value] women who are Warlords in the same kingdom. */
    WOMEN_HERE,
    /** [ConquestNeed.value] Pokemon / Warriors in the gallery; every Pokemon of type [ConquestNeed.value]. */
    GALLERY_POKEMON, GALLERY_TYPE, GALLERY_WARRIORS,
}

data class ConquestNeed(val kind: ConquestCondition, val value: Int)

data class ConquestEvolution(val into: Int, val needs: List<ConquestNeed>)

data class ConquestSpecies(
    val id: Int, val name: String, val hp: Int, val attack: Int, val defense: Int, val speed: Int, val type1: Int, val type2: Int,
    val move: Int, val abilities: List<Int>, val steps: Int, val catchRate: Int, val legendary: Boolean, val dex: Int,
    val evolutions: List<ConquestEvolution>, private val habitat: Long,
) {
    /** It can appear in kingdom [k]'s wild sites; [needsLevel2] = only at one built up to level 2 or more. */
    fun appearsIn(k: Int): Boolean = habitat shr (k * 3) and 1L != 0L
    fun needsLevel2(k: Int): Boolean = habitat shr (k * 3 + 1) and 1L != 0L
}

data class ConquestMove(val id: Int, val name: String, val type: Int, val power: Int, val accuracy: Int, val range: Int)

/** A Warrior's own record: one per rank (a Warlord's second rank is another id, [rankUpTo]). */
data class ConquestWarriorBase(
    val id: Int, val name: String, val sprite: Int, val woman: Boolean, val specialties: List<Int>, val weaknesses: List<Int>, val skill: Int,
    val power: Int, val wisdom: Int, val charisma: Int, val capacity: Int,
    /** The id it becomes; -1 = no further rank. */
    val rankUpTo: Int, val rankUpLink: Int,
    /** Linked with either of these at [rankUpLink]. */
    val rankUpSpecies: List<Int>, val rankUpNeeds: List<ConquestNeed>,
)

data class ConquestKingdom(val id: Int, val name: String, val neighbours: List<Int>, val swarm: Int, val turns: Int, val banners: Boolean)

/** One of a kingdom's seven places (a shop, a mine, a field with wild Pokemon). */
data class ConquestSite(val id: Int, val name: String, val kingdom: Int, val function: Int) {
    /** A place with wild Pokemon. */
    val wild: Boolean get() = function == 9
}

data class ConquestSkill(val name: String, val turns: Int, val target: Int)

data class ConquestEpisode(val id: Int, val warrior: Int, val difficulty: Int, val goal: Int)

data class ConquestItem(val id: Int, val name: String, val category: Int)

/** The game's own data, as it keeps it in memory. */
class ConquestTables(
    val species: List<ConquestSpecies>, val moves: List<ConquestMove>, val warriors: List<ConquestWarriorBase>, val kingdoms: List<ConquestKingdom>,
    val sites: List<ConquestSite>, val items: List<ConquestItem>, val skills: List<ConquestSkill>, val abilities: List<String>,
    val episodes: List<ConquestEpisode>,
) {
    /** The most link Warrior [warrior] (a [ConquestWarriorBase.id]) can reach with [species], in percent. */
    fun maxLink(warrior: Int, species: Int): Int =
        Conquest.maxLinks?.getOrNull(warrior * Conquest.SPECIES + species)?.toInt() ?: 0

    /** Each species a Warrior can link with fully, in the game's order. */
    fun perfectSpecies(warrior: Int): List<Int> = species.indices.filter { maxLink(warrior, it) >= 100 }

    internal val speciesNames: Map<Int, String> = species.associate { it.id + 1 to it.name }
    internal val speciesTypes: Map<Int, SpeciesTypes> =
        species.associate { it.id + 1 to SpeciesTypes(it.type1, if (it.type2 == TYPE_NONE) it.type1 else it.type2) }
    internal val moveData: Map<Int, MoveInfo> = moves.filter { it.name.isNotBlank() }.associate { it.id + 1 to MoveInfo(it.name, it.type, it.power) }
    internal val itemNames: Map<Int, String> = items.filter { it.name.isNotBlank() }.associate { it.id + 1 to it.name }
}

/** A linked Pokemon. [link] is the game's "Link"; its four stats come from its species, its own values and the link. */
data class ConquestMon(
    val index: Int, val species: Int, val exp: Int, val link: Int, val ability: Int, val energy: Int,
    val hp: Int, val attack: Int, val defense: Int, val speed: Int, val strength: Int,
) {
    companion object {
        const val ENERGY_NORMAL = 2
    }
}

/** What a Warrior is to the story right now. */
enum class ConquestRole { LEADER, MEMBER, FREE }

data class ConquestWarrior(
    /** Its place in the story's list: what battles, sites and rank-ups name it by. */
    val index: Int,
    /** Its [ConquestWarriorBase]. */
    val id: Int,
    val role: ConquestRole,
    val kingdom: Int,
    /** -1 = no army. */
    val army: Int,
    /** -1 = none. */
    val item: Int,
    val mons: List<ConquestMon>,
    /** Which of [mons] it takes into battle. */
    val active: Int,
    /** It has done something this month already. */
    val acted: Boolean,
) {
    val lead: ConquestMon? get() = mons.getOrNull(active) ?: mons.firstOrNull()
}

data class ConquestArmy(val id: Int, val leader: Int, val gold: Int, val items: List<Pair<Int, Int>>)

/** A kingdom's place as it is now. */
data class ConquestSiteNow(val id: Int, val open: Boolean, val level: Int, val warriors: List<Int>, val wild: List<Int>)

data class ConquestKingdomNow(val id: Int, /** -1 = nobody's. */ val army: Int, val inPlay: Boolean, val sites: List<ConquestSiteNow>)

/** One Pokemon on the battlefield. */
data class ConquestUnit(
    val slot: Int, val mon: ConquestMon, /** -1 = a wild one. */ val warrior: Int, val hp: Int, val maxHp: Int, val tile: Int, val mine: Boolean,
)

data class ConquestBattle(val kingdom: Int, val turn: Int, val turns: Int, val banners: Boolean, val wild: Boolean, val units: List<ConquestUnit>) {
    val turnsLeft: Int get() = (turns - turn).coerceAtLeast(0)
    val mine: List<ConquestUnit> get() = units.filter { it.mine }
    val foes: List<ConquestUnit> get() = units.filter { !it.mine }
}

/** What Pokemon Conquest adds to the companion's [Telemetry]. */
data class ConquestState(
    val playerName: String,
    val army: Int,
    /** Months since the story began (0 = January, Year 1). */
    val month: Int,
    val warriors: List<ConquestWarrior>,
    val armies: List<ConquestArmy>,
    val kingdoms: List<ConquestKingdomNow>,
    val battle: ConquestBattle?,
    /** By species / Warrior id: seen, linked with once / in the gallery. */
    val seen: Set<Int>,
    val linked: Set<Int>,
    val gallery: Set<Int>,
    /** The story being played ([ConquestEpisode.id]; -1 = not known) and the ones done. */
    val episode: Int,
    val episodesDone: Set<Int>,
    /** Nothing's loaded yet: the title and its menus. */
    val inStory: Boolean,
) {
    val year: Int get() = month / 12 + 1
    val mine: List<ConquestWarrior> get() = warriors.filter { it.army == army && it.role != ConquestRole.FREE }
    val myArmy: ConquestArmy? get() = armies.firstOrNull { it.id == army }
    val leader: ConquestWarrior? get() = warriors.firstOrNull { it.index == myArmy?.leader }
    fun warrior(index: Int): ConquestWarrior? = warriors.firstOrNull { it.index == index }
}

// ---- Reading ----

private fun ByteArray.u8(o: Int) = this[o].toInt() and 0xFF
private fun ByteArray.u16(o: Int) = u8(o) or (u8(o + 1) shl 8)
private fun ByteArray.u32(o: Int): Long = u16(o).toLong() or (u16(o + 2).toLong() shl 16)

/** [n] bits from bit [bit] of the record at [at] (little endian, the game's bit fields). */
private fun ByteArray.bits(at: Int, bit: Int, n: Int): Int {
    var v = 0L
    val from = at + bit / 8
    for (i in 0 until 4) if (from + i < size) v = v or (u8(from + i).toLong() shl (8 * i))
    return ((v shr (bit % 8)) and ((1L shl n) - 1)).toInt()
}

/**
 * The game's text: Shift-JIS, ended by a 0. The western carts put their accented letters on the half-width kana and on a
 * few other characters (its font's own places); Japan's names are kana, digits and the player's "主人公".
 */
internal fun conquestText(b: ByteArray, at: Int, len: Int, japanese: Boolean): String = buildString {
    var i = at
    while (i < at + len && i < b.size) {
        val c = b.u8(i)
        if (c == 0) break
        if (c < 0x80) { append(c.toChar()); i++; continue }
        if (c in 0xA1..0xDF) {
            append(if (japanese) (0xFF61 + c - 0xA1).toChar() else HALF_WIDTH.getOrElse(c - 0xA1) { '?' })
            i++
            continue
        }
        val d = if (i + 1 < b.size) b.u8(i + 1) else 0
        i += 2
        append(
            when (c) {
                0x81 -> when (d) {
                    0x40 -> ' '; 0x41 -> '、'; 0x42 -> '。'; 0x45 -> '・'; 0x48 -> '？'; 0x49 -> '！'; 0x5B -> 'ー'; 0x60 -> '～'; 0x63 -> '…'
                    0x75 -> '「'; 0x76 -> '」'; 0x69 -> '（'; 0x6A -> '）'; else -> '?'
                }
                0x82 -> when (d) {
                    in 0x4F..0x58 -> '0' + (d - 0x4F)
                    in 0x60..0x79 -> 'A' + (d - 0x60)
                    in 0x81..0x9A -> 'a' + (d - 0x81)
                    in 0x9F..0xF1 -> (0x3041 + d - 0x9F).toChar()
                    else -> '?'
                }
                0x83 -> if (d in 0x40..0x96) (0x30A1 + d - 0x40 - (if (d > 0x7F) 1 else 0)).toChar() else '?'
                0x84 -> when (d) {
                    // The long vowels' bars are left out: the pixel fonts have no such letters, and one drawn by the device's
                    // font stands out of every name.
                    0x44 -> 'A'; 0x47 -> 'I'; 0x50 -> 'U'; 0x5E -> 'E'; 0x5F -> 'O'
                    0x74 -> 'a'; 0x77 -> 'i'; 0x81 -> 'u'; 0x8F -> 'e'; 0x90 -> 'o'; else -> '?'
                }
                0x8E -> if (d == 0xE5) '主' else '?'
                0x90 -> if (d == 0x6C) '人' else '?'
                0x8C -> if (d == 0xF6) '公' else '?'
                else -> '?'
            }
        )
    }
}.trim()

private const val HALF_WIDTH = "ÀÁÂÃÄÅÆÇÈÉÊËÌÍÎ?ÐÑÒÓÔÕÖŒØÙÚÛÜÝ¡ßàáâãäåæçèéêëìíîïðñòóôõöœøùúûüý?"

private class ConquestRam(val r: MemoryReader, val l: ConquestLayout) {
    private val table = r.readCoreMemory(l.pointers, ConquestLayout.POINTERS * 4)
    val japanese = l === ConquestLayout.JAPAN
    fun ptr(i: Int): Long = table.u32(i * 4)
    /** The game has loaded its tables and laid its blocks out. */
    val ready: Boolean get() = (0 until ConquestLayout.POINTERS).all { ptr(it) in 0x02000000L until 0x02400000L }
    fun block(i: Int, size: Int, off: Int = 0): ByteArray = r.readCoreMemory(ptr(i) + off, size)
}

private const val NO_CONDITION_VALUE = 511

private fun evolutionNeed(kind: Int, value: Int): ConquestNeed? = when (kind) {
    0 -> ConquestCondition.HP; 1 -> ConquestCondition.ATTACK; 2 -> ConquestCondition.DEFENSE; 3 -> ConquestCondition.SPEED
    4 -> ConquestCondition.LINK; 5 -> ConquestCondition.KINGDOM; 6 -> ConquestCondition.GENDER; 7 -> ConquestCondition.ITEM
    8 -> ConquestCondition.JOIN_OFFER; else -> null
}?.let { ConquestNeed(it, value) }

private fun rankNeed(kind: Int, value: Int): ConquestNeed? = when (kind) {
    1 -> ConquestCondition.AFTER_EPISODE; 2 -> ConquestCondition.DURING_EPISODE
    4 -> ConquestCondition.WARRIOR_AWAY; 5 -> ConquestCondition.WARRIOR_HERE; 6 -> ConquestCondition.WOMEN_HERE
    8 -> ConquestCondition.GALLERY_POKEMON; 9 -> ConquestCondition.GALLERY_TYPE; 10 -> ConquestCondition.GALLERY_WARRIORS
    else -> null
}?.let { ConquestNeed(it, if (it == ConquestCondition.GALLERY_TYPE) Conquest.type(value) else value) }

/** Reads the game's tables once they're in memory; null while the game is still starting. */
fun readConquestTables(r: MemoryReader, layout: ConquestLayout = Conquest.layout(Conquest.code)): ConquestTables? {
    val ram = ConquestRam(r, layout)
    if (!ram.ready) return null
    val jp = ram.japanese
    val sp = ram.block(ConquestLayout.P_SPECIES, Conquest.SPECIES * 0x30)
    if (sp.u8(0) == 0) return null   // the first species' name: not loaded yet

    fun needsOf(id: Int): List<ConquestNeed> {
        val o = id * 0x30
        return listOfNotNull(
            evolutionNeed(sp.bits(o, 3 * 32 + 10, 4), sp.bits(o, 7 * 32, 9)),
            evolutionNeed(sp.bits(o, 3 * 32 + 14, 4), sp.bits(o, 7 * 32 + 18, 9)),
        )
    }
    val species = List(Conquest.SPECIES) { id ->
        val o = id * 0x30
        val from = sp.bits(o, 8 * 32, 11)
        val to = sp.bits(o, 8 * 32 + 11, 11)
        val t1 = Conquest.type(sp.bits(o, 5 * 32, 5))
        val t2 = Conquest.type(sp.bits(o, 5 * 32 + 5, 5))
        ConquestSpecies(
            id = id, name = conquestText(sp, o, 10, jp),
            hp = sp.bits(o, 3 * 32, 10), attack = sp.bits(o, 4 * 32, 10), defense = sp.bits(o, 4 * 32 + 10, 10), speed = sp.bits(o, 4 * 32 + 20, 10),
            type1 = t1, type2 = if (t2 == t1) TYPE_NONE else t2,
            move = sp.bits(o, 5 * 32 + 10, 9),
            abilities = listOf(0, 9, 18).map { sp.bits(o, 6 * 32 + it, 9) }.filter { it < Conquest.ABILITIES }.distinct(),
            steps = sp.bits(o, 7 * 32 + 27, 4), catchRate = sp.bits(o, 2 * 32 + 24, 8), legendary = sp.bits(o, 4 * 32 + 30, 1) != 0,
            dex = sp.bits(o, 8 * 32 + 22, 10),
            evolutions = if (from > to || to >= Conquest.EVOLVED.size) emptyList()
                else (from..to).map { Conquest.EVOLVED[it] }.map { ConquestEvolution(it, needsOf(it)) },
            habitat = sp.u32(o + 0x24) or (sp.u32(o + 0x28) shl 32),
        )
    }
    val mv = ram.block(ConquestLayout.P_MOVES, Conquest.MOVES * 0x24)
    val moves = List(Conquest.MOVES) { id ->
        val o = id * 0x24
        ConquestMove(
            id, conquestText(mv, o, 14, jp), Conquest.type(mv.bits(o, 4 * 32, 5)), mv.bits(o, 4 * 32 + 5, 8), mv.bits(o, 7 * 32 + 19, 7),
            Conquest.RANGES.getOrElse(mv.bits(o, 4 * 32 + 27, 5)) { 0 },
        )
    }
    // Warriors: 252 records, their galleries (4 bytes each), then 210 names of 12 bytes.
    val wa = ram.block(ConquestLayout.P_WARRIORS, 0x17A0 + 210 * 12)
    val warriors = List(Conquest.WARRIORS) { id ->
        val o = id * 0x14
        val up = wa.bits(o, 2 * 32 + 15, 9)
        val c1 = wa.bits(o, 2 * 32 + 24, 4)
        val c2 = wa.bits(o, 2 * 32 + 28, 4)
        ConquestWarriorBase(
            id = id, name = conquestText(wa, 0x17A0 + 12 * wa.bits(o, 17, 8).coerceAtMost(209), 12, jp), sprite = wa.bits(o, 0, 8), woman = wa.bits(o, 16, 1) != 0,
            specialties = listOf(wa.bits(o, 32, 5), wa.bits(o, 37, 5)).map(Conquest::type).filter { it != TYPE_NONE }.distinct(),
            weaknesses = listOf(wa.bits(o, 42, 5), wa.bits(o, 47, 5)).map(Conquest::type).filter { it != TYPE_NONE }.distinct(),
            skill = wa.bits(o, 2 * 32, 7),
            power = wa.bits(o, 3 * 32, 7), wisdom = wa.bits(o, 3 * 32 + 7, 7), charisma = wa.bits(o, 3 * 32 + 14, 7), capacity = wa.bits(o, 3 * 32 + 21, 4),
            rankUpTo = if (up < Conquest.WARRIORS && c1 == 0) up else -1, rankUpLink = wa.bits(o, 25, 7),
            rankUpSpecies = if (c1 == 0) listOf(wa.bits(o, 32 + 20, 9), wa.bits(o, 4 * 32, 9)).filter { it < Conquest.SPECIES } else emptyList(),
            rankUpNeeds = listOfNotNull(rankNeed(c2, wa.bits(o, 4 * 32 + 9, 9))) +
                // A second value of the same kind (Tadakatsu's two companions).
                listOfNotNull(wa.bits(o, 4 * 32 + 18, 9).takeIf { it != NO_CONDITION_VALUE }?.let { rankNeed(c2, it) }),
        )
    }
    val maps = ram.block(ConquestLayout.P_BATTLE_MAPS, 47 * 0x18)
    val kd = ram.block(ConquestLayout.P_KINGDOMS, Conquest.KINGDOMS * layout.kingdomSize)
    val kingdoms = List(Conquest.KINGDOMS) { id ->
        val o = id * layout.kingdomSize
        val map = kd.bits(o, layout.kingdomBattleBit, 7).coerceAtMost(46) * 0x18
        ConquestKingdom(
            id, conquestText(kd, o, layout.kingdomNameLen, jp),
            layout.kingdomLinkBits.map { kd.bits(o, it, 5) }.filter { it < Conquest.KINGDOMS }.distinct().sorted(),
            kd.bits(o, layout.kingdomSwarmBit, 8), maps.bits(map, 2 * 32 + 24, 5), maps.bits(map, 2 * 32 + 3, 5) != 0,
        )
    }
    val bd = ram.block(ConquestLayout.P_BUILDINGS, Conquest.SITES * layout.buildingSize)
    val sites = List(Conquest.SITES) { id ->
        val o = id * layout.buildingSize
        ConquestSite(id, conquestText(bd, o, layout.buildingNameLen, jp), bd.bits(o, layout.buildingKingdomBit, 5), bd.bits(o, layout.buildingFunctionBit, 4))
    }
    val it0 = ram.block(ConquestLayout.P_ITEMS, Conquest.ITEMS * 0x24)
    val items = List(Conquest.ITEMS) { ConquestItem(it, conquestText(it0, it * 0x24, 20, jp), it0.bits(it * 0x24, 5 * 32 + 19, 2)) }
    val sk = ram.block(ConquestLayout.P_SKILLS, Conquest.SKILLS * layout.skillSize)
    val skills = List(Conquest.SKILLS) {
        val o = it * layout.skillSize
        ConquestSkill(conquestText(sk, o, layout.skillNameLen, jp), sk.bits(o, layout.skillDurationBit, 3), sk.bits(o, layout.skillTargetBit, 3))
    }
    val ab = ram.block(ConquestLayout.P_ABILITIES, Conquest.ABILITIES * 0x14)
    val ep = ram.block(ConquestLayout.P_EPISODES, Conquest.EPISODES * 8)
    return ConquestTables(
        species, moves, warriors, kingdoms, sites, items, skills,
        abilities = List(Conquest.ABILITIES) { conquestText(ab, it * 0x14, 14, jp) },
        episodes = List(Conquest.EPISODES) { ConquestEpisode(it, ep.bits(it * 8, 0, 9), ep.bits(it * 8, 32 + 6, 3), ep.bits(it * 8, 32 + 26, 3)) },
    )
}

/** The Pokemon at [index] of the story's pool ([pool]); null = an empty place. */
private fun conquestMon(pool: ByteArray, index: Int, t: ConquestTables): ConquestMon? {
    if (index !in 0 until Conquest.MONS) return null
    val o = index * 8
    val species = t.species.getOrNull(pool.u8(o)) ?: return null
    val exp = pool.bits(o, 17, 15)
    val link = Conquest.link(exp)
    fun stat(base: Int, bit: Int) = (base + pool.bits(o, 32 + bit, 5)) * link / 100
    val hp = stat(species.hp, 0)
    val attack = stat(species.attack, 5)
    val defense = stat(species.defense, 10)
    val speed = stat(species.speed, 15)
    return ConquestMon(
        index, species.id, exp, link, pool.bits(o, 32 + 20, 9), pool.bits(o, 32 + 29, 3), hp, attack, defense, speed,
        // The number beside each Warrior (checked on every Warrior of two stories' screens).
        strength = hp + (attack + defense + speed) * 3 / 5,
    )
}

/** Pokemon Conquest as it is now. [Conquest.tables] is read here the first time it can be. */
fun readConquest(r: MemoryReader): ConquestState? {
    val layout = Conquest.layout(Conquest.code)
    val t = Conquest.tables ?: readConquestTables(r, layout)?.also { Conquest.tables = it } ?: return null
    val ram = ConquestRam(r, layout)
    if (!ram.ready) return null
    val session = ram.block(ConquestLayout.P_SESSION, 8)
    if (Conquest.maxLinks == null) ram.block(ConquestLayout.P_MAX_LINKS, Conquest.WARRIORS * Conquest.SPECIES).takeIf(Conquest::looksLikeLinks)?.let { Conquest.maxLinks = it }
    val scene = session.bits(0, 8, 4)
    val army = session.bits(0, 25, 5)
    val pool = ram.block(ConquestLayout.P_MONS, Conquest.MONS * 8)
    val sw = ram.block(ConquestLayout.P_STORY_WARRIORS, Conquest.STORY_WARRIORS * 0x20)
    val warriors = (0 until Conquest.STORY_WARRIORS).mapNotNull { i ->
        val o = i * 0x20
        val role = when (sw.bits(o, 9, 3)) {
            0 -> ConquestRole.LEADER; 1 -> ConquestRole.MEMBER; 2, 3, 4 -> ConquestRole.FREE; else -> return@mapNotNull null
        }
        val kingdom = sw.bits(o, 12, 5)
        if (kingdom >= Conquest.KINGDOMS) return@mapNotNull null
        ConquestWarrior(
            index = i, id = sw.bits(o, 0, 9), role = role, kingdom = kingdom,
            army = sw.bits(o, 17, 5).takeIf { it < Conquest.KINGDOMS } ?: -1,
            item = sw.bits(o, 2 * 32 + 2, 9).takeIf { it < Conquest.ITEMS } ?: -1,
            mons = (0 until 8).mapNotNull { conquestMon(pool, sw.u16(o + 0x0E + 2 * it), t) },
            active = sw.bits(o, 32 + 17, 3), acted = sw.bits(o, 2 * 32, 1) != 0,
        )
    }
    val ar = ram.block(ConquestLayout.P_ARMIES, Conquest.KINGDOMS * 0xA0)
    val armies = (0 until Conquest.KINGDOMS).mapNotNull { i ->
        val o = i * 0xA0
        val leader = ar.bits(o, 4 * 32 + 23, 9)
        if (warriors.none { it.index == leader && it.army == i && it.role == ConquestRole.LEADER }) return@mapNotNull null
        ConquestArmy(
            i, leader, ar.u32(o + 0x14).toInt(),
            (0 until Conquest.ITEMS).mapNotNull { k -> ar.u8(o + 0x18 + k).takeIf { it > 0 }?.let { k to it } },
        )
    }
    // After the kingdoms' records: 14 bytes each, the army that holds it (and bit 6: part of this story), then six items.
    val held = ram.block(ConquestLayout.P_KINGDOMS, Conquest.KINGDOMS * 14, off = Conquest.KINGDOMS * layout.kingdomSize)
    val state = ram.block(ConquestLayout.P_BUILDINGS, Conquest.SITES * 12, off = layout.buildingStateOff)
    val kingdoms = List(Conquest.KINGDOMS) { k ->
        val v = held.u16(k * 14)
        ConquestKingdomNow(
            k, army = (v and 0x1F).takeIf { a -> armies.any { it.id == a } } ?: -1, inPlay = v and 0x40 != 0,
            sites = (0 until Conquest.SITES_A_KINGDOM).map { s ->
                val o = (k * Conquest.SITES_A_KINGDOM + s) * 12
                ConquestSiteNow(
                    id = k * Conquest.SITES_A_KINGDOM + s, open = state.bits(o, 27, 1) != 0, level = state.u8(o + 4) / 100 + 1,
                    warriors = listOf(0, 9, 18).map { state.bits(o, it, 9) }.filter { it < Conquest.STORY_WARRIORS },
                    wild = (5..10).map { state.u8(o + it) }.filter { it < Conquest.SPECIES }.distinct(),
                )
            },
        )
    }
    val gallerySpecies = r.readCoreMemory(ram.ptr(ConquestLayout.P_SPECIES) + 0x2580, Conquest.SPECIES)
    val galleryWarriors = ram.block(ConquestLayout.P_WARRIORS, Conquest.WARRIORS * 4, off = Conquest.WARRIORS * 0x14)
    val episodes = ram.block(ConquestLayout.P_EPISODES, Conquest.EPISODES, off = 0x130)
    val done = (0 until Conquest.EPISODES).filter { episodes.u8(it) == EPISODE_DONE }.toSet()
    val leader = armies.firstOrNull { it.id == army }?.leader ?: -1
    val inStory = warriors.isNotEmpty() && leader >= 0 && scene >= SCENE_MAP
    return ConquestState(
        playerName = conquestText(ram.block(ConquestLayout.P_PLAYER_NAME, 16), 0, 16, ram.japanese),
        army = army, month = session.u32(4).toInt().coerceIn(0, 12 * 200), warriors = warriors, armies = armies, kingdoms = kingdoms,
        battle = if (inStory && scene == SCENE_BATTLE) conquestBattle(ram, pool, t, warriors, army, turn = session.bits(0, 14, 6)) else null,
        seen = (0 until Conquest.SPECIES).filter { gallerySpecies.u8(it) and 1 != 0 }.toSet(),
        linked = (0 until Conquest.SPECIES).filter { gallerySpecies.u8(it) and 2 != 0 }.toSet(),
        gallery = (0 until Conquest.WARRIORS).filter { galleryWarriors.u8(it * 4) and 1 != 0 }.toSet(),
        // Every story has its own leading Warrior, but the player's: the first one, and the last once that's done.
        episode = t.episodes.filter { it.warrior == leader }.let { e -> (if (e.size > 1 && e[0].id in done) e.last() else e.firstOrNull())?.id ?: -1 },
        episodesDone = done, inStory = inStory,
    )
}

/** Session scenes: 2 the menus, 3 the map and the kingdoms, 4 a battle, 5 / 6 a story's end. */
private const val SCENE_MAP = 3
private const val SCENE_BATTLE = 4
private const val EPISODE_DONE = 0x0B
/** A wild site's battle (every one of the game's maps for them). */
private const val WILD_TURNS = 10

private fun conquestBattle(ram: ConquestRam, pool: ByteArray, t: ConquestTables, warriors: List<ConquestWarrior>, army: Int, turn: Int): ConquestBattle? {
    val b = ram.block(ConquestLayout.P_BATTLE, Conquest.UNITS * Conquest.UNIT_SIZE)
    class Read(val slot: Int, val mon: ConquestMon, val warrior: ConquestWarrior?, val hp: Int, val maxHp: Int, val tile: Int)
    val read = (0 until Conquest.UNITS).mapNotNull { k ->
        val o = k * Conquest.UNIT_SIZE
        val maxHp = b.bits(o, 32, 10)
        if (maxHp == 0) return@mapNotNull null
        val mon = conquestMon(pool, b.bits(o, 2 * 32 + 16, 11), t) ?: return@mapNotNull null
        Read(k, mon, warriors.firstOrNull { it.index == b.bits(o, 0, 9) }, b.bits(o, 42, 10), maxHp, b.bits(o, 52, 9))
    }
    if (read.isEmpty()) return null
    // The attackers are the first six, the defenders the next: the player's is the side with their army's Warriors.
    val mineFirst = read.any { it.slot < 6 && it.warrior?.army == army }
    val defenders = read.filter { it.slot >= 6 }
    // A kingdom under attack has an army's Warriors defending it; anything else is one of its wild sites.
    val owner = defenders.firstNotNullOfOrNull { u -> u.warrior?.takeIf { it.role != ConquestRole.FREE } }
    val kingdom = (owner ?: read.firstNotNullOfOrNull { it.warrior })?.kingdom ?: -1
    val place = t.kingdoms.getOrNull(kingdom).takeIf { owner != null }
    return ConquestBattle(
        kingdom, turn, turns = place?.turns ?: WILD_TURNS, banners = place?.banners == true, wild = read.any { it.warrior == null },
        units = read.map { ConquestUnit(it.slot, it.mon, it.warrior?.index ?: -1, it.hp, it.maxHp, it.tile, mine = (it.slot < 6) == mineFirst) },
    )
}

/**
 * About how much [attacker]'s move does to [target], the way the game's own preview works it out (headless: 26 shown for a
 * worked-out 26, 3 taken for 3) before height, side, terrain, ability and stat changes; with the move's effectiveness in
 * quarters of a hundred (100 = normal). Null = a move that does no damage.
 */
fun conquestDamage(s: ConquestState, t: ConquestTables, attacker: ConquestUnit, target: ConquestUnit): Pair<Int, Int>? {
    val from = t.species.getOrNull(attacker.mon.species) ?: return null
    val to = t.species.getOrNull(target.mon.species) ?: return null
    val move = t.moves.getOrNull(from.move)?.takeIf { it.power > 0 } ?: return null
    val pct = conquestEffect(move.type, to)
    if (pct == 0) return 0 to 0
    fun base(unit: ConquestUnit) = s.warrior(unit.warrior)?.let { t.warriors.getOrNull(it.id) }
    val link = attacker.mon.link
    val raw = (link / 10 + 2) * move.power * attacker.mon.attack / target.mon.defense.coerceAtLeast(1) / 18 + 2
    val dealt = raw * pct / 100.0 * (1 + 0.1 * (link / 20)) * ((base(attacker)?.power ?: 0) + 200.0) / ((base(target)?.wisdom ?: 0) + 200.0)
    return dealt.toInt().coerceIn(1, 999) to pct
}

/** Move type [type] against [to], in percent (50 / 100 / 200 ...): Gen 3's chart, the one the game has. */
fun conquestEffect(type: Int, to: ConquestSpecies): Int = listOf(to.type1, to.type2).filter { it != TYPE_NONE }.fold(100) { p, d -> p * (typeEffectiveness[type * 100 + d] ?: 100) / 100 }

private val NO_BATTLER = BattleMon(0, 0, 0, 0, 0, 0, 0, IntArray(4), IntArray(4))

/** Conquest in the companion's shared shape, for what every game's companion shows: HOME's party, the status bar's gold
 * and place, the ITEMS tab. Its own tabs read [Telemetry.conquest]. */
fun readConquestTelemetry(r: MemoryReader): Telemetry {
    val s = readConquest(r) ?: throw TelemetryDecodeException("the game is still starting")
    val t = Conquest.tables
    val battle = s.battle
    fun mon(m: ConquestMon, hp: Int = m.hp, maxHp: Int = m.hp) = Mon(
        species = m.species + 1, level = m.link, hp = hp, maxHp = maxHp, status = 0,
        moves = intArrayOf((t?.species?.getOrNull(m.species)?.move ?: -1) + 1, 0, 0, 0), pp = IntArray(4),
    )
    val home = battle?.kingdom?.takeIf { it >= 0 } ?: s.leader?.kingdom ?: -1
    val party = when {
        !s.inStory -> emptyList()
        battle != null -> battle.mine.map { mon(it.mon, it.hp, it.maxHp) }
        // The leader's kingdom first, the strongest first: the ones a battle would be fought with.
        else -> s.mine.sortedWith(compareBy<ConquestWarrior> { it.kingdom != home }.thenByDescending { it.lead?.strength ?: 0 })
            .mapNotNull { it.lead }.take(6).map { mon(it) }
    }
    val items = s.myArmy?.takeIf { s.inStory }?.items.orEmpty().map { (id, n) -> Item(id + 1, n, CONQUEST_BAG_POCKET_ORDER[(t?.items?.getOrNull(id)?.category ?: 3) and 3]) }
    return Telemetry(
        frameCounter = s.month * 64L + (battle?.turn ?: 0),
        inBattle = battle != null,
        isDoubleBattle = false,
        mapGroup = 0, mapNum = home.coerceAtLeast(0), regionMapSectionId = 0, x = 0, y = 0, facingDirection = 0,
        partyCount = party.size, party = party,
        battleMons = List(4) { NO_BATTLER },
        itemCount = items.size, items = items,
        money = s.myArmy?.takeIf { s.inStory }?.gold?.toLong(),
        mapSecName = t?.kingdoms?.getOrNull(home)?.name ?: "",
        conquest = s,
    )
}
