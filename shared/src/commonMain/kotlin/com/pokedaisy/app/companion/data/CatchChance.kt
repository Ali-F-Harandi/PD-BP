package com.pokedaisy.app.companion.data

import androidx.compose.runtime.Immutable
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlin.concurrent.Volatile
import okio.Path

/** Retail's Cmd_handleballthrow for one family (FireRed / LeafGreen, Emerald, Ruby / Sapphire): [CatchChance.shape]'s
 * length and CRC32, and the gBattleTypeFlags bits its code refuses a ball under ([refused]). */
internal data class CatchEngine(val id: String, val length: Int, val shape: Long, val refused: Int)

/** Where a ROM's ball throw reads from: its own gBaseStats, gBattleResults and safariCatchFactor (through the gBattleStruct
 * pointer at [safariPtr] + [safariOff], or at the fixed [safariStatic] in Ruby / Sapphire). */
data class CatchSites(
    val engine: String,
    val refused: Int,
    val baseStats: Long,
    val battleResults: Long,
    val safariPtr: Long = 0,
    val safariOff: Int = 0,
    val safariStatic: Long = 0,
)

/** What a battle sample read for the throw: the battle's type, the foe battler (gBattleMons' target: the opponent on the
 * left) and the numbers the game reads beside it. */
@Immutable
data class CatchRead(
    val battleTypeFlags: Int,
    val refused: Int,
    val species: Int,
    val level: Int,
    val hp: Int,
    val maxHp: Int,
    val status1: Int,
    val type1: Int,
    val type2: Int,
    /** The species' catchRate in the game's gBaseStats. */
    val catchRate: Int,
    /** gBattleResults.battleTurnCounter (the Timer Ball's). */
    val turnCounter: Int,
    /** gBattleStruct->safariCatchFactor; -1 = not read. */
    val safariFactor: Int = -1,
    /** Whose throw this is; the fields after it are the DS games' (-1 / null = not read). */
    val family: CatchFamily = CatchFamily.GEN3,
    /** BattleSystem's terrain and time of day (the Dive and Dusk Balls'). */
    val terrain: Int = -1,
    val timeOfDay: Int = -1,
    /** BattleContext's safariCatchStage for the foe (0..12, 6 = none). */
    val safariStage: Int = -1,
    /** BattleSystem.safariBalls: the Safari Balls left. */
    val safariBalls: Int = -1,
    /** HeartGold's fishing bit (the Lure Ball's). */
    val fishing: Boolean? = null,
    /** The foe's gender (0 male, 1 female, 2 none) and the player's battler (the Level and Love Balls'). */
    val gender: Int = -1,
    val playerSpecies: Int = 0,
    val playerLevel: Int = 0,
    val playerGender: Int = -1,
    /** The foe species' base Speed and weight in hectograms (the Fast and Heavy Balls'). */
    val baseSpeed: Int = -1,
    val weightHg: Int = -1,
    /** Origin HeartGold's: the foe's battle condition slot (0 none, 1 .. 5), its ability and the badges the battle counts. */
    val statusSlot: Int = -1,
    val ability: Int = -1,
    val badges: Int = -1,
)

/** One kind of ball and its chance to catch the foe now (0.0 .. 1.0). [count] = how many the bag holds; null = the Safari
 * Zone's own balls, which the bag doesn't count. */
data class BallChance(val itemId: Int, val name: String, val iconAsset: String?, val chance: Double, val count: Int?)

/**
 * Battle INFO's CATCH line: each ball's chance to catch a wild foe, worked out the way the game's own throw does
 * (pokefirered / pokeemerald / pokeruby's Cmd_handleballthrow, its numbers in [CatchRules] from the decomp), in the games
 * that run that very function.
 *
 * Which games is the ROM's to say, never a list of titles: [find] locates the function from its sBallCatchBonuses load
 * and compares its code, literal pools and bl targets left out ([shape]), with retail's three builds ([CATCH_ENGINES]),
 * and checks a battle script command table the game's code loads has it at handleballthrow's index. Every language and
 * revision of FireRed / LeafGreen / Emerald / Ruby / Sapphire passes, and the hacks that kept the function (the randomized
 * builds, Kaizo, Glazed, Ultra Violet, Ghost Grey...); CFRU's hacks (their command table moved on) and those that edited
 * the function (Ash Gray, Gaia, Odyssey, Unbound) don't, nor any gcc build (the expansion's Gen 5+ formula): no number
 * rather than a wrong one. The addresses it reads (gBaseStats, gBattleResults, safariCatchFactor) are the function's own
 * literals.
 *
 * The odds are the game's integer sums; the chance is the shake check's: four `Random() < b` (a u16) with
 * b = 1048560 / Sqrt(Sqrt(16711680 / odds)), the BIOS's floor square root.
 */
object CatchChance {
    private const val ROM_BASE = 0x08000000L
    private const val SCRIPT_CMD_HANDLEBALLTHROW = 0xEF

    /** The running game's sites, once [load] has found them; null = none (or not looked yet). */
    @Volatile var active: CatchSites? = null
        private set

    private val lock = SynchronizedObject()
    private var generation = 0

    /** Looks for [rom]'s throw in the background ([find]); null forgets the last game's. */
    fun load(rom: Path?) {
        val current = synchronized(lock) { active = null; ++generation }
        if (rom == null) return
        background("pokedaisy-catch-chance") {
            val found = try {
                withRomFile(rom) { find(FileLittleEndian(it)) }
            } catch (t: Throwable) {
                Logs.w("CatchChance: scan failed", t)
                null
            }
            synchronized(lock) { if (generation == current) active = found }
        }
    }

    /** For tests and previews. */
    fun setActive(sites: CatchSites?) = synchronized(lock) { generation++; active = sites }

    // --- finding the function -------------------------------------------------------------------------------------

    fun find(rom: LittleEndianReader): CatchSites? {
        val bonus = CatchRules.BONUSES
        val n = rom.limit()
        var i = 0
        while (i + 4 <= n) {
            if (rom.get(i).toInt() == bonus[0] && rom.get(i + 1).toInt() == bonus[1] &&
                rom.get(i + 2).toInt() == bonus[2] && rom.get(i + 3).toInt() == bonus[3]
            ) {
                val ptr = (ROM_BASE + i).toInt()
                var j = 0
                while (j + 4 <= n) {
                    if (rom.getInt(j) == ptr) start(rom, j)?.let { s -> sites(rom, s)?.let { return it } }
                    j += 4
                }
            }
            i++
        }
        return null
    }

    /** Cmd_handleballthrow's start, from the pool word at [anchor] pointing at sBallCatchBonuses. */
    private fun start(rom: LittleEndianReader, anchor: Int): Int? {
        val table = rom.getInt(anchor).toLong() and 0xFFFFFFFFL
        var o = anchor - 2
        while (o > maxOf(0, anchor - 0x400)) {
            // ldr r1, =sBallCatchBonuses; ldrh r0, [r2]; subs r0, #2; adds r0, r0, r1; ldrb r4, [r0]
            if (literal(rom, o) == table && (half(rom, o) shr 8) and 7 == 1 &&
                half(rom, o + 2) == 0x8810 && half(rom, o + 4) == 0x3802 && half(rom, o + 6) == 0x1840 && half(rom, o + 8) == 0x7804
            ) {
                var s = o
                while (s > maxOf(0, o - 0x300)) {
                    if ((half(rom, s) == 0xB570 || half(rom, s) == 0xB5F0) && half(rom, s + 2) == 0x2400) return s
                    s -= 2
                }
                return null
            }
            o -= 2
        }
        return null
    }

    private fun sites(rom: LittleEndianReader, start: Int): CatchSites? {
        val (length, crc) = shape(rom, start) ?: return null
        val engine = CATCH_ENGINES.firstOrNull { it.length == length && it.shape == crc } ?: return null
        if (!live(rom, start)) return null
        val end = start + length
        // ldr rB, =gBaseStats ... ldrb r5, [r0, #8]: the base stats the catch rate is read from.
        val catchLoad = (start until end step 2).firstOrNull { half(rom, it) == 0x7A05 } ?: return null
        val baseStats = (catchLoad - 2 downTo catchLoad - 0x1C step 2).firstNotNullOfOrNull { p ->
            literal(rom, p)?.takeIf { it in ROM_BASE until 0x0A000000L }
        } ?: return null
        // ldr r0, =gBattleResults; ldrb r0, [r0, #19]; adds r0, #10
        val turn = (start until end step 2).firstOrNull { half(rom, it) == 0x7CC0 && half(rom, it + 2) == 0x300A } ?: return null
        val results = literal(rom, turn - 2)?.takeIf { it in 0x03000000L until 0x03008000L } ?: return null
        // After `cmp r0, #ITEM_SAFARI_BALL; bne`: gBattleStruct->safariCatchFactor (FireRed, Emerald) or a fixed byte
        // of gSharedMem (Ruby / Sapphire).
        val cmp = (start until end step 2).firstOrNull { half(rom, it) == 0x2800 + CatchRules.SAFARI_BALL } ?: return null
        val p = cmp + 4
        val first = literal(rom, p) ?: return null
        return if (half(rom, p + 2) == 0x6800 && half(rom, p + 4) and 0xFF00 == 0x3000 && half(rom, p + 6) == 0x7800) {
            CatchSites(engine.id, engine.refused, baseStats, results, safariPtr = first, safariOff = half(rom, p + 4) and 0xFF)
        } else {
            val off = literal(rom, p + 2) ?: return null
            if (half(rom, p + 4) != 0x1840 || half(rom, p + 6) != 0x7800) return null
            CatchSites(engine.id, engine.refused, baseStats, results, safariStatic = first + off)
        }
    }

    /**
     * The function's halfwords from [start] to its last `pop {r0}; bx r0` after the shake check's 0xFFFF0 load, its
     * literal pools and the switch's jump table left out (the table's entries counted from [start], at the end), each bl
     * as two fixed halfwords: (length in bytes, CRC32 of the halfwords as u32s). scripts/gen_catch_chance.py's `shape`.
     */
    fun shape(rom: LittleEndianReader, start: Int): Pair<Int, Long>? {
        val pool = HashSet<Int>()
        var o = start
        var end = -1
        var seen = false
        var table = -1
        val limit = minOf(start + 0x600, rom.limit() - 4)
        while (o < limit) {
            if (o in pool) { o += 2; continue }
            val x = half(rom, o)
            if (x and 0xF800 == 0x4800) {
                val a = ((o + 4) and 3.inv()) + ((x and 0xFF) shl 2)
                pool += a; pool += a + 2
                if (a + 4 <= rom.limit() && rom.getInt(a) == 0x000FFFF0) seen = true
            }
            if (x and 0xF800 == 0xF000) { o += 4; continue }
            if (x == 0x4687 && table < 0) {
                for (q in o - 2 downTo o - 10 step 2) {
                    val v = literal(rom, q) ?: continue
                    if (v > ROM_BASE + o && v < 0x0A000000L) { table = (v - ROM_BASE).toInt(); break }
                }
                if (table >= 0) for (k in 0 until 7) { pool += table + 4 * k; pool += table + 4 * k + 2 }
            }
            if (seen && x == 0x4700 && half(rom, o - 2) == 0xBC01) { end = o + 2; break }
            o += 2
        }
        if (end < 0) return null
        val out = ArrayList<Long>()
        o = start
        while (o < end) {
            if (o in pool) { o += 2; continue }
            val x = half(rom, o)
            if (x and 0xF800 == 0xF000) { out += 0xF000L; out += 0xF800L; o += 4; continue }
            out += x.toLong(); o += 2
        }
        if (table >= 0) for (k in 0 until 7) {
            if (table + 4 * k + 4 > rom.limit()) return null
            out += ((rom.getInt(table + 4 * k).toLong() and 0xFFFFFFFFL) - (ROM_BASE + start)) and 0xFFFFFFFFL
        }
        val bytes = ByteArray(out.size * 4)
        out.forEachIndexed { k, v -> for (b in 0 until 4) bytes[k * 4 + b] = (v shr (8 * b)).toByte() }
        return (end - start) to crc32(bytes)
    }

    /** A battle script command table the game's code loads (a pool word holds its address) has [start] at
     * handleballthrow's index: the game runs this function, not a copy a hack left behind. */
    /** Whether Cmd_handleballthrow at [start] runs: [AlwaysCatch]'s check for a function behind a hack's wrapper too. */
    internal fun live(rom: LittleEndianReader, start: Int, depth: Int = 0): Boolean {
        val fn = (ROM_BASE + start + 1).toInt()
        val n = rom.limit()
        val literals = ArrayList<Int>()
        var j = 0
        while (j + 4 <= n) {
            if (rom.getInt(j) == fn) {
                literals += j
                if (j >= SCRIPT_CMD_HANDLEBALLTHROW * 4) {
                    val t = (ROM_BASE + j - SCRIPT_CMD_HANDLEBALLTHROW * 4).toInt()
                    var k = 0
                    while (k + 4 <= n) { if (rom.getInt(k) == t) return true; k += 4 }
                }
            }
            j += 4
        }
        // A hack's wrapper in the table's place that hands the other balls on to this one (RiverTeal: its own ball first,
        // then `ldr r3, =Cmd_handleballthrow; bx r3`): the word is a literal of the wrapper, which is then the live one.
        if (depth >= 2) return false
        for (lit in literals) {
            val push = (lit - 2 downTo maxOf(0, lit - 0x200) step 2).firstOrNull { half(rom, it) and 0xFF00 == 0xB500 } ?: continue
            for (w in push downTo maxOf(0, push - 0x10) step 2) if (live(rom, w, depth + 1)) return true
        }
        return false
    }

    private fun half(rom: LittleEndianReader, at: Int) = rom.getShort(at).toInt() and 0xFFFF

    private fun literal(rom: LittleEndianReader, at: Int): Long? {
        val ins = half(rom, at)
        if (ins and 0xF800 != 0x4800) return null
        val addr = ((at + 4) and 3.inv()) + ((ins and 0xFF) shl 2)
        if (addr + 4 > rom.limit()) return null
        return rom.getInt(addr).toLong() and 0xFFFFFFFFL
    }

    // --- reading a battle -----------------------------------------------------------------------------------------

    /** What [sites]' game reads for a throw at [foe] (gBattleMons' opponent on the left), in a battle of
     * [battleTypeFlags]; null when a read fails. */
    fun read(reader: MemoryReader, sites: CatchSites, battleTypeFlags: Int, foe: BattleMon): CatchRead? {
        if (foe.species <= 0) return null
        val rec = reader.readCoreMemory(sites.baseStats + foe.species.toLong() * CatchRules.BASE_STATS_SIZE + CatchRules.CATCH_RATE_OFF, 1)
        val turn = reader.readCoreMemory(sites.battleResults + CatchRules.TURN_COUNTER_OFF, 1)[0].toInt() and 0xFF
        val safari = when {
            battleTypeFlags and CatchRules.BATTLE_TYPE_SAFARI == 0 -> -1
            sites.safariStatic != 0L -> reader.readCoreMemory(sites.safariStatic, 1)[0].toInt() and 0xFF
            else -> {
                val b = reader.readCoreMemory(sites.safariPtr, 4)
                val ptr = (b[0].toLong() and 0xFF) or ((b[1].toLong() and 0xFF) shl 8) or
                    ((b[2].toLong() and 0xFF) shl 16) or ((b[3].toLong() and 0xFF) shl 24)
                if (ptr !in 0x02000000L until 0x02040000L) -1
                else reader.readCoreMemory(ptr + sites.safariOff, 1)[0].toInt() and 0xFF
            }
        }
        return CatchRead(
            battleTypeFlags, sites.refused, foe.species, foe.level, foe.hp, foe.maxHp, foe.status1.toInt(), foe.type1,
            foe.type2, rec[0].toInt() and 0xFF, turn, safari,
        )
    }

    /** The foe's EV yield in [sites]' gBaseStats: HP, Attack, Defense, Speed, Sp. Atk, Sp. Def (0..3 each). */
    fun evYield(reader: MemoryReader, sites: CatchSites, species: Int): IntArray? {
        if (species <= 0) return null
        val b = reader.readCoreMemory(sites.baseStats + species.toLong() * CatchRules.BASE_STATS_SIZE + CatchRules.EV_YIELD_OFF, 2)
        val bits = (b[0].toInt() and 0xFF) or ((b[1].toInt() and 0xFF) shl 8)
        return IntArray(6) { (bits shr (2 * it)) and 3 }
    }

    // --- the game's sums ------------------------------------------------------------------------------------------

    /**
     * [ball]'s multiplier in tenths (Cmd_handleballthrow's ballMultiplier, a u8), or null where it needs what isn't
     * known: the Repeat Ball without the Pokédex ([caught] null), the Dive Ball without the map's type ([mapType] < 0), a
     * ball the function doesn't know.
     */
    fun multiplier(ball: Int, read: CatchRead, caught: Boolean?, mapType: Int): Int? = when (ball) {
        CatchRules.ULTRA_BALL, CatchRules.GREAT_BALL, CatchRules.POKE_BALL, CatchRules.SAFARI_BALL ->
            CatchRules.BONUSES[ball - CatchRules.ULTRA_BALL]
        CatchRules.NET_BALL -> if (read.type1 == CatchRules.NET_TYPE_A || read.type2 == CatchRules.NET_TYPE_A ||
            read.type1 == CatchRules.NET_TYPE_B || read.type2 == CatchRules.NET_TYPE_B) CatchRules.NET else CatchRules.PLAIN
        CatchRules.DIVE_BALL -> if (mapType < 0) null else if (mapType == CatchRules.DIVE_MAP_TYPE) CatchRules.DIVE else CatchRules.PLAIN
        CatchRules.NEST_BALL -> if (read.level < CatchRules.NEST_LEVEL) {
            ((CatchRules.NEST_LEVEL - read.level) and 0xFF).let { if (it < CatchRules.NEST_MIN) CatchRules.NEST_MIN else it }
        } else CatchRules.PLAIN
        CatchRules.REPEAT_BALL -> caught?.let { if (it) CatchRules.REPEAT else CatchRules.PLAIN }
        CatchRules.TIMER_BALL -> ((read.turnCounter + CatchRules.TIMER_BASE) and 0xFF).coerceAtMost(CatchRules.TIMER_MAX)
        CatchRules.LUXURY_BALL, CatchRules.PREMIER_BALL -> CatchRules.PLAIN
        else -> null
    }

    /** The odds (a u32) for a ball of [multiplier] tenths at a foe of [catchRate] (a u8) with [hp] of [maxHp] and
     * [status1]: Cmd_handleballthrow's sums, integer division and all. */
    fun odds(catchRate: Int, multiplier: Int, hp: Int, maxHp: Int, status1: Int): Long {
        if (maxHp <= 0) return 0
        var odds = (catchRate.toLong() * multiplier / 10) * (maxHp * 3L - hp * 2L) / (3L * maxHp)
        odds = odds and 0xFFFFFFFFL
        if (status1 and CatchRules.STATUS_DOUBLE != 0) odds = (odds * 2) and 0xFFFFFFFFL
        if (status1 and CatchRules.STATUS_MORE != 0) odds = (odds * CatchRules.MORE_NUM and 0xFFFFFFFFL) / CatchRules.MORE_DEN
        return odds
    }

    /** The chance the game catches at [odds]: at once over [CatchRules.CAUGHT_ABOVE], else every shake check passing. */
    fun probability(odds: Long): Double {
        if (odds > CatchRules.CAUGHT_ABOVE) return 1.0
        if (odds <= 0) return 0.0
        val b = shakeOdds(odds)
        val p = minOf(b, 65536L) / 65536.0
        var all = 1.0
        repeat(CatchRules.SHAKES) { all *= p }
        return all
    }

    /** The shake check's bar: 1048560 / Sqrt(Sqrt(16711680 / odds)), each Sqrt the BIOS's (a u16, rounded down). */
    fun shakeOdds(odds: Long): Long = CatchRules.SHAKE_B / isqrt(isqrt(CatchRules.SHAKE_A / odds))

    private fun isqrt(v: Long): Long {
        var r = kotlin.math.sqrt(v.toDouble()).toLong()
        while (r * r > v) r--
        while ((r + 1) * (r + 1) <= v) r++
        return r and 0xFFFF
    }

    /** [ball]'s chance against [read]'s foe, or null where it can't be told ([multiplier]). The Master Ball always
     * catches; the Safari Ball's catch rate is the Safari Zone's factor. */
    fun chance(
        ball: Int, read: CatchRead, caught: Boolean?, mapType: Int, caughtCount: Int? = null, charm: Boolean? = null,
    ): Double? {
        if (ball == CatchRules.MASTER_BALL) return 1.0
        if (read.family == CatchFamily.ORIGIN) return OriginCatchRules.chance(ball, read, caught, caughtCount, charm)
        if (read.family != CatchFamily.GEN3) {
            val (rate, mult) = Gen4CatchRules.rateAndMultiplier(ball, read, caught) ?: return null
            return probability(odds(rate, mult, read.hp, read.maxHp, read.status1))
        }
        val mult = multiplier(ball, read, caught, mapType) ?: return null
        val rate = if (ball == CatchRules.SAFARI_BALL) {
            if (read.safariFactor < 0) return null
            (read.safariFactor * CatchRules.SAFARI_NUM / CatchRules.SAFARI_DEN) and 0xFF
        } else read.catchRate
        return probability(odds(rate, mult, read.hp, read.maxHp, read.status1))
    }

    /**
     * The CATCH line for [snap], best first (the bag's order between equals); empty where it doesn't apply: no throw read
     * ([SnapshotView.catchRead]), a battle the game refuses a ball in, or [BattleBall.canThrow] says no (a trainer's, two
     * foes, no room). In the Safari Zone it's the Safari Ball alone, which the bag doesn't hold.
     */
    fun forSnapshot(snap: SnapshotView): List<BallChance> {
        val read = snap.catchRead ?: return emptyList()
        if (read.battleTypeFlags and read.refused != 0 || !BattleBall.canThrow(snap)) return emptyList()
        val foe = snap.battleOpponent.singleOrNull() ?: return emptyList()
        if (foe.species != read.species) return emptyList()
        val caught = snap.pokedex?.let { d -> PokedexSource.nationalOf(d.tables, read.species) in d.caught }
        val caughtCount = snap.pokedex?.let { d -> d.caught.count { it in 1..OriginCatchRules.DEX_LAST } }
        val charm = snap.items.any { it.itemId == OriginCatchRules.CATCHING_CHARM && it.quantity > 0 }
        val safari = if (read.family == CatchFamily.GEN3) CatchRules.BATTLE_TYPE_SAFARI else Gen4CatchRules.BATTLE_TYPE_SAFARI
        val balls = if (read.battleTypeFlags and safari != 0) {
            val left = read.safariBalls.takeIf { read.family != CatchFamily.GEN3 && it >= 0 }
            listOf(Triple(CatchRules.SAFARI_BALL, null as ItemView?, left))
        } else BattleBall.balls(snap.items).distinctBy { it.itemId }.map { Triple(it.itemId, it, it.quantity as Int?) }
        return balls.mapNotNull { (id, item, count) ->
            val c = chance(id, read, caught, snap.mapType, caughtCount, charm) ?: return@mapNotNull null
            BallChance(id, item?.name ?: itemName(id), item?.iconAsset ?: spriteAsset("items", id), c, count)
        }.sortedByDescending { it.chance }
    }

    /** A chance as INFO prints it: whole percents, "<1%" for a sliver, ">99%" short of certain, "100%" only when it is. */
    fun percent(chance: Double): String = when {
        chance >= 1.0 -> "100%"
        chance <= 0.0 -> "0%"
        chance < 0.01 -> "<1%"
        chance > 0.99 -> ">99%"
        else -> "${(chance * 100).roundToIntHalfUp()}%"
    }

    private fun Double.roundToIntHalfUp(): Int = kotlin.math.floor(this + 0.5).toInt()
}
