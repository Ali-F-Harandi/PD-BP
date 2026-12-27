package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.data.EggMoves
import com.pokedaisy.app.companion.data.Gen1Charset
import com.pokedaisy.app.companion.data.Gen2Art
import com.pokedaisy.app.companion.data.TelemetrySampler
import com.pokedaisy.app.companion.data.gameText
import com.pokedaisy.app.companion.data.gen1Charset
import com.pokedaisy.app.companion.data.gen1InternalToDexYellow
import com.pokedaisy.app.companion.data.gen2TmItemsCrystal
import com.pokedaisy.app.companion.data.gen3ExperienceTables
import com.pokedaisy.app.companion.data.itemNamesCrystal
import com.pokedaisy.app.companion.data.itemNamesGoldSilver
import com.pokedaisy.app.companion.data.itemNamesYellow
import com.pokedaisy.app.companion.data.moveDataCrystal
import com.pokedaisy.app.companion.data.moveDataYellow
import com.pokedaisy.app.companion.data.speciesNamesCrystal
import com.pokedaisy.app.companion.data.speciesNamesYellow

/** The retail Game Boy carts whose saves the editor reads, by whole-file SHA-1; every other cart (a hack's) is left alone. */
enum class GbCart(
    val layout: GbLayout,
    /** The game code of its names ([gameText]): Red APA, Blue APE, Yellow APS, Gold AAU, Silver AAX, Crystal BYT + the language. */
    val code: String,
    private vararg val sha1s: String,
) {
    RED(GbLayout.GEN1, "APAE", TelemetrySampler.RED_SHA1),
    RED_DE(GbLayout.GEN1, "APAD", TelemetrySampler.RED_DE_SHA1),
    RED_FR(GbLayout.GEN1, "APAF", TelemetrySampler.RED_FR_SHA1),
    RED_IT(GbLayout.GEN1, "APAI", TelemetrySampler.RED_IT_SHA1),
    RED_ES(GbLayout.GEN1, "APAS", TelemetrySampler.RED_ES_SHA1),
    BLUE(GbLayout.GEN1, "APEE", TelemetrySampler.BLUE_SHA1),
    BLUE_DE(GbLayout.GEN1, "APED", TelemetrySampler.BLUE_DE_SHA1),
    BLUE_FR(GbLayout.GEN1, "APEF", TelemetrySampler.BLUE_FR_SHA1),
    BLUE_IT(GbLayout.GEN1, "APEI", TelemetrySampler.BLUE_IT_SHA1),
    BLUE_ES(GbLayout.GEN1, "APES", TelemetrySampler.BLUE_ES_SHA1),
    YELLOW(GbLayout.GEN1, "APSE", TelemetrySampler.YELLOW_SHA1),
    YELLOW_DE(GbLayout.GEN1, "APSD", TelemetrySampler.YELLOW_DE_SHA1),
    YELLOW_FR(GbLayout.GEN1, "APSF", TelemetrySampler.YELLOW_FR_SHA1),
    YELLOW_IT(GbLayout.GEN1, "APSI", TelemetrySampler.YELLOW_IT_SHA1),
    YELLOW_ES(GbLayout.GEN1, "APSS", TelemetrySampler.YELLOW_ES_SHA1),
    GOLD(GbLayout.GOLD_SILVER, "AAUE", TelemetrySampler.GOLD_SHA1),
    GOLD_DE(GbLayout.GOLD_SILVER, "AAUD", TelemetrySampler.GOLD_DE_SHA1),
    GOLD_FR(GbLayout.GOLD_SILVER, "AAUF", TelemetrySampler.GOLD_FR_SHA1),
    GOLD_IT(GbLayout.GOLD_SILVER, "AAUI", TelemetrySampler.GOLD_IT_SHA1),
    GOLD_ES(GbLayout.GOLD_SILVER, "AAUS", TelemetrySampler.GOLD_ES_SHA1),
    SILVER(GbLayout.GOLD_SILVER, "AAXE", TelemetrySampler.SILVER_SHA1),
    SILVER_DE(GbLayout.GOLD_SILVER, "AAXD", TelemetrySampler.SILVER_DE_SHA1),
    SILVER_FR(GbLayout.GOLD_SILVER, "AAXF", TelemetrySampler.SILVER_FR_SHA1),
    SILVER_IT(GbLayout.GOLD_SILVER, "AAXI", TelemetrySampler.SILVER_IT_SHA1),
    SILVER_ES(GbLayout.GOLD_SILVER, "AAXS", TelemetrySampler.SILVER_ES_SHA1),
    CRYSTAL(GbLayout.CRYSTAL, "BYTE", TelemetrySampler.CRYSTAL_SHA1, TelemetrySampler.CRYSTAL_REV1_SHA1, TelemetrySampler.CRYSTAL_AU_SHA1),
    CRYSTAL_DE(GbLayout.CRYSTAL, "BYTD", TelemetrySampler.CRYSTAL_DE_SHA1),
    CRYSTAL_FR(GbLayout.CRYSTAL, "BYTF", TelemetrySampler.CRYSTAL_FR_SHA1),
    CRYSTAL_IT(GbLayout.CRYSTAL, "BYTI", TelemetrySampler.CRYSTAL_IT_SHA1),
    CRYSTAL_ES(GbLayout.CRYSTAL, "BYTS", TelemetrySampler.CRYSTAL_ES_SHA1),
    ;

    val language: Char get() = code[3]
    /** Yellow: its own Pikachu walks with the player. */
    val yellow: Boolean get() = code.startsWith("APS")

    companion object {
        private val bySha1 = entries.flatMap { c -> c.sha1s.map { it to c } }.toMap()
        fun forSha1(sha1: String?): GbCart? = bySha1[sha1?.lowercase()]
    }
}

/**
 * What a Game Boy cart knows that its saves don't: base stats, growth, learnsets, machines, evolutions, move PP and (Gen 2)
 * which pocket an item goes in, read from the player's own cart. Its tables are found by their shape, not at an address, so
 * one reader serves every language; [read] gives null when one isn't there. Names are the app's own tables for the cart's
 * language. A species is its National Dex number here in both generations ([GbBoxMon] keeps Gen 1's own numbers inside).
 */
class GbGameData private constructor(
    val cart: GbCart,
    /** Per species (1..): HP, Attack, Defense, Speed, then Special (Gen 1) or Sp. Atk and Sp. Def. */
    private val base: Array<IntArray>,
    private val growth: IntArray,
    private val genders: IntArray,
    val types: Array<IntArray>,
    private val evolutions: Array<List<IntArray>>,
    private val learnsets: Array<List<IntArray>>,
    private val machineBits: Array<ByteArray>,
    /** The moves of the machines' bits, in order: 50 TMs, the HMs, then Crystal's tutor moves. */
    private val machineMoves: IntArray,
    private val pp: IntArray,
    /** Per item: its pocket (Gen 2: 1 items, 2 key items, 3 balls, 4 TMs and HMs) and whether it can be thrown away. */
    private val pockets: IntArray,
    /** Gen 2's egg moves by species - 1; null = not found (Gen 1 has none). */
    private val eggs: List<List<Int>>?,
) : SaveGameData {
    val layout: GbLayout get() = cart.layout
    val gen: Int get() = layout.gen
    val speciesCount: Int get() = if (gen == 1) 151 else 251
    /** Red, Blue and Yellow's moves end at STRUGGLE. */
    val moveCount: Int get() = if (gen == 1) 165 else 251

    override val traits: SaveTraits get() = if (gen == 1) GEN1_TRAITS else GEN2_TRAITS

    private val text = gameText(cart.code)
    private val species = text?.species ?: if (gen == 1) speciesNamesYellow else speciesNamesCrystal
    private val moves = text?.moveData ?: if (gen == 1) moveDataYellow else moveDataCrystal
    private val items = text?.items ?: when (layout) {
        GbLayout.GEN1 -> itemNamesYellow
        GbLayout.GOLD_SILVER -> itemNamesGoldSilver
        GbLayout.CRYSTAL -> itemNamesCrystal
    }
    val names = GbText.of(cart)

    override fun speciesName(species: Int): String? = if (species in 1..speciesCount) this.species[species] else null
    override fun moveName(move: Int): String? = moves[move]?.name
    override fun itemName(item: Int): String? = items[item]
    override fun abilityName(ability: Int): String = "-"
    override fun nationalDex(species: Int): Int? = species.takeIf { it in 1..speciesCount }
    override fun abilities(species: Int): List<Int> = emptyList()
    override fun genderRatio(species: Int): Int = genders.getOrElse(species) { 255 }
    override fun hasBothGenders(species: Int): Boolean = genderRatio(species) !in setOf(0, 254, 255)
    override fun baseStats(species: Int): IntArray {
        val b = base.getOrNull(species) ?: return IntArray(6)
        return if (b.size == 5) b + b[4] else b
    }
    override fun expForLevel(species: Int, level: Int): Long =
        gen3ExperienceTables.getOrNull(growth.getOrElse(species) { 0 })?.getOrNull(level)?.toLong() ?: 0
    override fun basePp(move: Int): Int = pp.getOrElse(move) { 0 }
    /** Three PP Ups add a fifth each, and never past seven a time (a move of 40 PP stops at 61: AddBonusPP). */
    override fun ppWithBonus(move: Int, ups: Int): Int = basePp(move).let { it + (it / 5).coerceAtMost(7) * ups }
    override fun isMail(item: Int): Boolean = gen == 2 && item in GEN2_MAIL
    override val unown: Int get() = if (gen == 2) 201 else -1
    override val abilityFromPersonality: Boolean get() = false
    override val wurmpleLine: IntRange get() = IntRange.EMPTY
    override val shedinja: Int get() = -1

    /** CalcStats: ((base + DV) * 2 + the square root of the stat experience, rounded up, / 4) * level / 100, + 5 (HP: + the level + 10). */
    override fun stats(species: Int, level: Int, ivs: IntArray, evs: IntArray, nature: Int): IntArray {
        val b = baseStats(species)
        return IntArray(6) { i ->
            val exp = kotlin.math.ceil(kotlin.math.sqrt(evs[i].toDouble())).toInt().coerceAtMost(255) / 4
            val core = ((b[i] + ivs[i]) * 2 + exp) * level / 100
            (if (i == 0) core + level + 10 else core + 5).coerceAtMost(999)
        }
    }

    /** What the species may know at [level]: its own and its earlier stages' level-up moves, and the machines it takes. */
    fun learnable(species: Int, level: Int): Set<Int> {
        val out = LinkedHashSet<Int>()
        var s = species
        while (s != 0) {
            learnsets.getOrNull(s)?.forEach { (at, move) -> if (at <= level) out += move }
            s = (1..speciesCount).firstOrNull { from -> evolutions[from].any { it.last() == s } } ?: 0
        }
        val bits = machineBits.getOrNull(species) ?: return out
        machineMoves.forEachIndexed { i, m -> if (bits[i / 8].toInt() shr (i % 8) and 1 != 0) out += m }
        return out
    }

    /** The moves [species] can have hatched with: its own list's and its earlier stages'. */
    fun eggMoves(species: Int): Set<Int>? {
        val lists = eggs ?: return null
        val out = LinkedHashSet<Int>()
        var s = species
        while (s != 0) {
            out += lists.getOrNull(s - 1).orEmpty()
            s = (1..speciesCount).firstOrNull { from -> evolutions[from].any { it.last() == s } } ?: 0
        }
        return out
    }

    /** The moves [species] learns at exactly [level]. */
    fun movesAt(species: Int, level: Int): List<Int> = learnsets.getOrNull(species).orEmpty().filter { it[0] == level }.map { it[1] }

    /** Whether one of [a] and [b] can have become the other. */
    fun sameLine(a: Int, b: Int): Boolean {
        fun reaches(from: Int, to: Int): Boolean = from == to || evolutions.getOrNull(from).orEmpty().any { it.last() != from && reaches(it.last(), to) }
        return reaches(a, b) || reaches(b, a)
    }

    /**
     * What [species] becomes when it's traded holding [item] (EvolvePokemon with a link on), or null. In the Time Capsule
     * only an evolution that needs no item happens. An Everstone stops it.
     */
    fun tradeEvolution(species: Int, item: Int, timeCapsule: Boolean): TradeEvolution? {
        if (gen == 2 && item == EVERSTONE) return null
        for (e in evolutions.getOrNull(species) ?: return null) {
            if (e[0] != EVOLVE_TRADE) continue
            if (gen == 1) return TradeEvolution(species, 0, e.last())
            if (e[1] == 0xFF) return TradeEvolution(species, 0, e.last())
            if (!timeCapsule && e[1] == item) return TradeEvolution(species, item, e.last())
        }
        return null
    }

    // ---- Items ----

    /** The pocket an item goes in, or null for one that doesn't exist. */
    fun pocketOf(item: Int): PocketKind? = if (gen == 1) PocketKind.ITEMS.takeIf { item in GEN1_ITEMS || item in GEN1_MACHINES } else when (pockets.getOrElse(item) { 0 }) {
        1 -> PocketKind.ITEMS
        2 -> PocketKind.KEY
        3 -> PocketKind.BALLS
        4 -> PocketKind.TMHM
        else -> null
    }.takeIf { items[item] != null && item !in junk }
    /** Handed out once and needed: key items, HMs. */
    fun fixedItem(item: Int): Boolean =
        if (gen == 1) item in GEN1_KEY || item in GEN1_HM01 until GEN1_TM01 else pocketOf(item) == PocketKind.KEY || item in GEN2_HM01..GEN2_HM07
    /** Every item the player could be given in [kind]. */
    fun addable(kind: PocketKind): List<Int> = (1..0xFF).filter { pocketOf(it) == kind && !fixedItem(it) && it !in (if (gen == 1) GEN1_NEVER else GEN2_NEVER) }
    /** The unused items all share one name. */
    private val junk: Set<Int> = if (gen == 1) emptySet() else items.filterValues { it == items[GEN2_UNUSED] }.keys

    /** A machine's place among the TMs and HMs, or null. */
    fun machine(item: Int): Int? = if (gen == 1) when (item) {
        in GEN1_TM01 until GEN1_TM01 + 50 -> item - GEN1_TM01
        in GEN1_HM01 until GEN1_TM01 -> 50 + item - GEN1_HM01
        else -> null
    } else gen2TmItemsCrystal.indexOf(item).takeIf { it >= 0 }
    fun machineMove(item: Int): Int? = machine(item)?.let { machineMoves.getOrNull(it) }

    companion object {
        const val EGG = 253
        const val EVERSTONE = 0x70
        private const val EVOLVE_TRADE = 3
        private const val GEN1_TM01 = 0xC9
        private const val GEN1_HM01 = 0xC4
        private const val GEN2_HM01 = 0xF3
        private const val GEN2_HM07 = 0xF9
        private const val GEN2_UNUSED = 0x19
        private val GEN1_ITEMS = 1..0x53
        private val GEN1_MACHINES = GEN1_HM01..0xFA
        /** data/items/key_items.asm. */
        private val GEN1_KEY = setOf(0x05, 0x06, 0x07, 0x08, 0x09, 0x1F, 0x29, 0x2A, 0x2B, 0x2C, 0x2D, 0x30, 0x3F, 0x40,
            0x45, 0x46, 0x47, 0x48, 0x49, 0x4A, 0x4C, 0x4D, 0x4E) + (0x15..0x1C)
        /** The coins' and the PP UP's unused doubles: in the list, never in a bag. */
        private val GEN1_NEVER = setOf(0x32, 0x3B)
        /** NORMAL BOX, GORGEOUS BOX (unused) and the PARK BALL (the contest's own). */
        private val GEN2_NEVER = setOf(0xA7, 0xA8, 0xB1)
        /** data/items/mail_items.asm. */
        private val GEN2_MAIL = setOf(0x9E) + (0xB5..0xBD)

        val GEN1_TRAITS = SaveTraits(
            nature = false, ability = false, gender = false, shiny = false, friendship = false, pokerus = false, heldItem = false, met = false,
            ivMax = 15, evMax = 0xFFFF, evTotal = 0, dvs = true, oneSpecial = true,
            boxSlots = GbLayout.BOX_SLOTS, packedBoxes = true, boxNames = false, fallbackSave = false,
        )
        val GEN2_TRAITS = SaveTraits(
            nature = false, ability = false, met = false, ivMax = 15, evMax = 0xFFFF, evTotal = 0, dvs = true,
            boxSlots = GbLayout.BOX_SLOTS, packedBoxes = true, fallbackSave = false,
        )

        /** Gen 1's species number for a Dex number, and back. */
        fun internalOf(dex: Int): Int = gen1InternalToDexYellow.indexOf(dex).coerceAtLeast(0)
        fun dexOf(internal: Int): Int = gen1InternalToDexYellow.getOrElse(internal) { 0 }

        private fun u8(b: ByteArray, o: Int) = b[o].toInt() and 0xFF
        private fun u16(b: ByteArray, o: Int) = u8(b, o) or (u8(b, o + 1) shl 8)

        /** The first place [rom] holds [bytes] (-1 = any byte), or -1. */
        private fun find(rom: ByteArray, vararg bytes: Int): Int {
            val first = bytes[0].toByte()
            outer@ for (o in 0..rom.size - bytes.size) {
                if (rom[o] != first) continue
                for (i in 1 until bytes.size) if (bytes[i] >= 0 && u8(rom, o + i) != bytes[i]) continue@outer
                return o
            }
            return -1
        }

        /** [cart]'s tables out of [rom] (its whole file), or null when one of them isn't found. */
        fun read(cart: GbCart, rom: ByteArray): GbGameData? {
            val gen1 = cart.layout.gen == 1
            val count = if (gen1) 151 else 251
            val moveCount = if (gen1) 165 else 251

            // BaseStats / BaseData: a record a species, its Dex number first, BULBASAUR's stats after it.
            val record = if (gen1) 28 else 32
            val baseAt = if (gen1) find(rom, 1, 45, 49, 49, 45, 65, 0x16, 0x03) else find(rom, 1, 45, 49, 49, 45, 65, 65, 0x16, 0x03)
            if (baseAt < 0) return null
            val at = IntArray(count + 1) { if (it == 0) 0 else baseAt + (it - 1) * record }
            // Red and Blue keep MEW's record apart (the last of Gen 1's 151).
            if (gen1 && u8(rom, at[151]) != 151) at[151] = find(rom, 151, 100, 100, 100, 100, 100, 0x18, 0x18).also { if (it < 0) return null }
            for (s in 1..count) if (at[s] + record > rom.size || u8(rom, at[s]) != s) return null

            // Moves: a record a move, its own number first.
            val moveSize = if (gen1) 6 else 7
            val movesAt = if (gen1) find(rom, 1, 0, 40, 0, 0xFF, 35, 2) else find(rom, 1, 0, 40, 0, 0xFF, 35, -1, 2)
            if (movesAt < 0) return null
            for (m in 1..moveCount) if (u8(rom, movesAt + (m - 1) * moveSize) != m) return null

            // The machines' moves.
            val tmAt = if (gen1) find(rom, 0x05, 0x0D, 0x0E, 0x12, 0x19, 0x5C, 0x20, 0x22) else find(rom, 0xDF, 0x1D, 0xAE, 0xCD, 0x2E, 0x5C, 0xC0, 0xF9)
            if (tmAt < 0) return null
            val machines = if (gen1) 55 else (0 until 64).takeWhile { u8(rom, tmAt + it) != 0 }.size

            // Evolutions and level-up moves: a table of pointers whose first points right behind it.
            val numbers = if (gen1) 190 else 251
            val bank = if (gen1) 0x0E else 0x10
            val bulbasaur = if (gen1) internalOf(1) else 1
            val ivysaur = if (gen1) internalOf(2) else 2
            fun target(table: Int, i: Int): Int = u16(rom, table + (i - 1) * 2).let { if (it in 0x4000..0x7FFF) bank * 0x4000 + it - 0x4000 else -1 }
            val evosAt = (bank * 0x4000 until (bank + 1) * 0x4000 - numbers * 2).firstOrNull { o ->
                u16(rom, o) == 0x4000 + (o and 0x3FFF) + numbers * 2 &&
                    target(o, bulbasaur).let { it >= 0 && u8(rom, it) == 1 && u8(rom, it + 1) == 16 && u8(rom, it + 2) == ivysaur && u8(rom, it + 3) == 0 }
            } ?: return null

            val evolutions = Array(count + 1) { emptyList<IntArray>() }
            val learnsets = Array(count + 1) { emptyList<IntArray>() }
            for (i in 1..numbers) {
                val s = if (gen1) dexOf(i) else i
                if (s !in 1..count) continue
                var o = target(evosAt, i).also { if (it < 0) return null }
                val end = (bank + 1) * 0x4000
                val evos = ArrayList<IntArray>()
                while (o < end && u8(rom, o) != 0) {
                    // Gen 1's by item has a level too, Gen 2's by stats which one is higher.
                    val n = if (u8(rom, o) == (if (gen1) 2 else 5)) 4 else 3
                    evos += IntArray(n) { u8(rom, o + it) }.also { e -> if (gen1) e[n - 1] = dexOf(e[n - 1]) }
                    o += n
                }
                o++
                val learned = ArrayList<IntArray>()
                // The moves a Gen 1 Pokémon starts with are in its base stats.
                if (gen1) for (k in 0 until 4) u8(rom, at[s] + 15 + k).let { if (it != 0) learned += intArrayOf(1, it) }
                while (o + 1 < end && u8(rom, o) != 0 && learned.size < 64) {
                    learned += intArrayOf(u8(rom, o), u8(rom, o + 1))
                    o += 2
                }
                evolutions[s] = evos
                learnsets[s] = learned
            }

            // Gen 2's ItemAttributes: price, effect, its number, what can be done with it, the pocket. MASTER BALL, then ULTRA BALL.
            val pockets = IntArray(256)
            if (!gen1) {
                val itemsAt = find(rom, 0, 0, 0, 0, -1, 3, -1, 0xB0, 0x04, 0, 0, -1, 3, -1)
                if (itemsAt < 0) return null
                for (i in 1..255) pockets[i] = u8(rom, itemsAt + (i - 1) * 7 + 5)
            }
            val stats = if (gen1) 5 else 6
            return GbGameData(
                cart,
                base = Array(count + 1) { s -> if (s == 0) IntArray(stats) else IntArray(stats) { u8(rom, at[s] + 1 + it) } },
                growth = IntArray(count + 1) { s -> if (s == 0) 0 else u8(rom, at[s] + if (gen1) 19 else 22) },
                genders = IntArray(count + 1) { s -> if (s == 0 || gen1) 255 else u8(rom, at[s] + 13) },
                types = Array(count + 1) { s -> if (s == 0) IntArray(2) else IntArray(2) { u8(rom, at[s] + (if (gen1) 6 else 7) + it) } },
                evolutions = evolutions, learnsets = learnsets,
                machineBits = Array(count + 1) { s -> if (s == 0) ByteArray(8) else rom.copyOfRange(at[s] + (if (gen1) 20 else 24), at[s] + if (gen1) 27 else 32) },
                machineMoves = IntArray(machines) { u8(rom, tmAt + it) },
                pp = IntArray(moveCount + 1) { m -> if (m == 0) 0 else u8(rom, movesAt + (m - 1) * moveSize + 5) },
                pockets = pockets,
                eggs = if (gen1) null else EggMoves.gameBoyColor(rom),
            )
        }
    }
}

/** A Game Boy cart's names as text and back: 11 bytes ended by 0x50, which the naming screen pads with too. */
class GbText private constructor(private val chars: Map<Int, String>, private val typed: String, private val typedForBox: String) {
    private val codes: Map<String, Int> = buildMap { for ((c, s) in chars) if (c >= 0x7F && s !in this) put(s, c) }

    fun decode(b: ByteArray, off: Int, length: Int = GbLayout.NAME): String = buildString {
        for (i in 0 until length) {
            val c = b[off + i].toInt() and 0xFF
            if (c == END || c == 0) break
            append(chars[c] ?: "?")
        }
    }

    /** Whether a player could type every character of [text] on the naming screen; Gen 2's for a box offers more. */
    fun canWrite(text: String, box: Boolean = false): Boolean = text.all { it in (if (box) typedForBox else typed) && codes[it.toString()] != null }

    /** [text] in the cart's characters (a species' own name may hold ones the naming screen lacks), or null. */
    fun encode(text: String, length: Int = GbLayout.NAME): ByteArray? {
        if (text.length >= length) return null
        val out = ByteArray(length) { END.toByte() }
        text.forEachIndexed { i, c -> out[i] = (codes[c.toString()] ?: return null).toByte() }
        return out
    }

    companion object {
        private const val END = 0x50
        private const val LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz "

        fun of(cart: GbCart): GbText {
            val gen1 = cart.layout.gen == 1
            // The accents each language's naming screen adds to English's.
            val accents = when (cart.language) { 'D' -> "ÄÖÜäöü"; 'F' -> "àèéùçâêîôûëïü"; 'I' -> "àèéìòù"; 'S' -> "ÁÉÍÑÓÚáéíñóúü"; else -> "" }
            if (gen1) return GbText(gen1Charset(cart.language).chars + mapOf(0xE1 to "PK", 0xE2 to "MN"), LETTERS + "×():;[]-?!♂♀/.," + accents, "")
            return GbText(gen2Chars(cart.language), LETTERS + "×():;[]-?!/.," + accents, LETTERS + "0123456789×():;[]-?!♂♀/.,&é" + accents)
        }

        /** Gen 2's: the companion's table, the space, and the marks it leaves out. */
        private fun gen2Chars(language: Char): Map<Int, String> {
            val base = when (language) { 'F' -> Gen2Art.CHARS_DF; 'I', 'S' -> Gen2Art.CHARS_IS; else -> Gen2Art.CHARS }.mapValues { it.value.toString() }
            val marks = when (language) {
                'F' -> Gen1Charset.DF.chars.filterKeys { it in 0xD4..0xDF }
                'I', 'S' -> Gen1Charset.IS.chars.filterKeys { it in 0xD8..0xDF }
                else -> listOf("'d", "'l", "'m", "'r", "'s", "'t", "'v").withIndex().associate { 0xD0 + it.index to it.value }
            }
            return marks + base + mapOf(0x7F to " ", 0xE1 to "PK", 0xE2 to "MN")
        }
    }
}
