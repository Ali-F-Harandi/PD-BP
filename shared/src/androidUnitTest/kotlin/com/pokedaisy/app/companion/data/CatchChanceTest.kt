package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.pow

/**
 * Battle INFO's CATCH line ([CatchChance]): Cmd_handleballthrow's sums against numbers worked out by hand from
 * pokefirered's C (the same function in pokeemerald / pokeruby), and the gate that finds the function only where a game runs
 * retail's. The ROM cases skip a ROM that isn't here.
 */
class CatchChanceTest {
    private fun foe(
        rate: Int = 45, hp: Int = 100, maxHp: Int = 100, status1: Int = 0, level: Int = 20,
        type1: Int = 0, type2: Int = 0, turn: Int = 0, safari: Int = -1, flags: Int = 0,
    ) = CatchRead(flags, 0x8 or 0x200, 1, level, hp, maxHp, status1, type1, type2, rate, turn, safari)

    /** (b / 65536)^4: the four shake checks, each `Random() < b`. */
    private fun shakes(b: Int) = (b / 65536.0).pow(4)

    private fun assertChance(want: Double, got: Double?) = assertEquals(want, got!!, 1e-12)

    @Test
    fun pokeBallAtFullHealth() {
        // 45 * 10 / 10 = 45; 45 * (300 - 200) / 300 = 15. 16711680 / 15 = 1114112, Sqrt 1055, Sqrt 32; 1048560 / 32 = 32767.
        assertEquals(15L, CatchChance.odds(45, 10, 100, 100, 0))
        assertEquals(32767L, CatchChance.shakeOdds(15))
        assertChance(shakes(32767), CatchChance.chance(CatchRules.POKE_BALL, foe(), null, -1))
    }

    @Test
    fun ultraBallAtLowHealth() {
        // 45 * 20 / 10 = 90; 90 * (300 - 2) / 300 = 89 (89.4). 16711680 / 89 = 187771, Sqrt 433, Sqrt 20; 1048560 / 20 = 52428.
        assertEquals(89L, CatchChance.odds(45, 20, 1, 100, 0))
        assertEquals(52428L, CatchChance.shakeOdds(89))
        assertChance(shakes(52428), CatchChance.chance(CatchRules.ULTRA_BALL, foe(hp = 1), null, -1))
    }

    @Test
    fun sleepDoublesAndParalysisAddsHalf() {
        // Great Ball: 45 * 15 / 10 = 67 (67.5); 67 * 200 / 300 = 44; asleep x2 = 88.
        assertEquals(88L, CatchChance.odds(45, 15, 50, 100, 0x2))
        assertEquals(44L, CatchChance.odds(45, 15, 50, 100, 0))
        // Frozen doubles too.
        assertEquals(88L, CatchChance.odds(45, 15, 50, 100, 0x20))
        // 190 * 10 / 10 = 190; 190 * (60 - 20) / 60 = 126; paralysed: 126 * 15 / 10 = 189.
        assertEquals(189L, CatchChance.odds(190, 10, 10, 20, 0x40))
        // 16711680 / 189 = 88421, Sqrt 297, Sqrt 17; 1048560 / 17 = 61680.
        assertEquals(61680L, CatchChance.shakeOdds(189))
        assertChance(shakes(61680), CatchChance.chance(CatchRules.POKE_BALL, foe(rate = 190, hp = 10, maxHp = 20, status1 = 0x40), null, -1))
        // Poison, burn and bad poison are the same x1.5.
        for (s in intArrayOf(0x8, 0x10, 0x80)) assertEquals(189L, CatchChance.odds(190, 10, 10, 20, s))
    }

    @Test
    fun overTwoFiftyFourCatchesAtOnceAndMasterBallAlways() {
        // 255 * 20 / 10 = 510; 510 * 298 / 300 = 506 > 254.
        assertEquals(506L, CatchChance.odds(255, 20, 1, 100, 0))
        assertChance(1.0, CatchChance.chance(CatchRules.ULTRA_BALL, foe(rate = 255, hp = 1), null, -1))
        assertChance(1.0, CatchChance.chance(CatchRules.MASTER_BALL, foe(rate = 3), null, -1))
        // 254 itself still shakes: 16711680 / 254 = 65794, Sqrt 256, Sqrt 16; 1048560 / 16 = 65535.
        assertEquals(65535L, CatchChance.shakeOdds(254))
        assertTrue(CatchChance.probability(254) < 1.0)
    }

    @Test
    fun netBallOnWaterOrBug() {
        assertEquals(30, CatchChance.multiplier(CatchRules.NET_BALL, foe(type1 = 11), null, -1))
        assertEquals(30, CatchChance.multiplier(CatchRules.NET_BALL, foe(type1 = 12, type2 = 6), null, -1))
        assertEquals(10, CatchChance.multiplier(CatchRules.NET_BALL, foe(type1 = 12, type2 = 12), null, -1))
        // 45 * 30 / 10 = 135; 135 * 100 / 300 = 45. 16711680 / 45 = 371370, Sqrt 609, Sqrt 24; 1048560 / 24 = 43690.
        assertChance(shakes(43690), CatchChance.chance(CatchRules.NET_BALL, foe(type1 = 11), null, -1))
    }

    @Test
    fun diveBallUnderwaterOnly() {
        assertEquals(35, CatchChance.multiplier(CatchRules.DIVE_BALL, foe(), null, 5))
        assertEquals(10, CatchChance.multiplier(CatchRules.DIVE_BALL, foe(), null, 3))
        assertNull("no map type, no number", CatchChance.multiplier(CatchRules.DIVE_BALL, foe(), null, -1))
    }

    @Test
    fun nestBallBelowFortyNeverUnderTen() {
        assertEquals(35, CatchChance.multiplier(CatchRules.NEST_BALL, foe(level = 5), null, -1))
        assertEquals(10, CatchChance.multiplier(CatchRules.NEST_BALL, foe(level = 30), null, -1))
        assertEquals(10, CatchChance.multiplier(CatchRules.NEST_BALL, foe(level = 31), null, -1))
        assertEquals(10, CatchChance.multiplier(CatchRules.NEST_BALL, foe(level = 39), null, -1))
        assertEquals(10, CatchChance.multiplier(CatchRules.NEST_BALL, foe(level = 40), null, -1))
        assertEquals(11, CatchChance.multiplier(CatchRules.NEST_BALL, foe(level = 29), null, -1))
    }

    @Test
    fun repeatBallByThePokedex() {
        assertEquals(30, CatchChance.multiplier(CatchRules.REPEAT_BALL, foe(), true, -1))
        assertEquals(10, CatchChance.multiplier(CatchRules.REPEAT_BALL, foe(), false, -1))
        assertNull("no Pokédex read, no number", CatchChance.multiplier(CatchRules.REPEAT_BALL, foe(), null, -1))
    }

    @Test
    fun timerBallByTurnsAsAByte() {
        assertEquals(10, CatchChance.multiplier(CatchRules.TIMER_BALL, foe(turn = 0), null, -1))
        assertEquals(25, CatchChance.multiplier(CatchRules.TIMER_BALL, foe(turn = 15), null, -1))
        assertEquals(40, CatchChance.multiplier(CatchRules.TIMER_BALL, foe(turn = 30), null, -1))
        assertEquals(40, CatchChance.multiplier(CatchRules.TIMER_BALL, foe(turn = 31), null, -1))
        // battleTurnCounter + 10 lands in a u8: past 245 turns it wraps (the game's own).
        assertEquals(4, CatchChance.multiplier(CatchRules.TIMER_BALL, foe(turn = 250), null, -1))
    }

    @Test
    fun luxuryAndPremierAreAPokeBall() {
        assertEquals(10, CatchChance.multiplier(CatchRules.LUXURY_BALL, foe(), null, -1))
        assertEquals(10, CatchChance.multiplier(CatchRules.PREMIER_BALL, foe(), null, -1))
        assertNull(CatchChance.multiplier(13, foe(), null, -1))
    }

    @Test
    fun safariBallFromTheZonesFactor() {
        // A catch rate of 45 starts the factor at 45 * 100 / 1275 = 3; the throw reads 3 * 1275 / 100 = 38 (a u8).
        // Safari Ball 15: 38 * 15 / 10 = 57; 57 * 100 / 300 = 19. 16711680 / 19 = 879562, Sqrt 937, Sqrt 30; 1048560 / 30 = 34952.
        assertChance(shakes(34952), CatchChance.chance(CatchRules.SAFARI_BALL, foe(safari = 3, flags = 0x80), null, -1))
        // Two rocks thrown: 12 * 1275 / 100 = 153.
        assertEquals(CatchChance.probability(CatchChance.odds(153, 15, 100, 100, 0)),
            CatchChance.chance(CatchRules.SAFARI_BALL, foe(safari = 12, flags = 0x80), null, -1)!!, 0.0)
        assertNull("no factor read", CatchChance.chance(CatchRules.SAFARI_BALL, foe(), null, -1))
    }

    @Test
    fun percents() {
        assertEquals("100%", CatchChance.percent(1.0))
        assertEquals(">99%", CatchChance.percent(0.995))
        assertEquals("6%", CatchChance.percent(shakes(32767)))
        assertEquals("<1%", CatchChance.percent(0.004))
        assertEquals("0%", CatchChance.percent(0.0))
    }

    /** The gate: a battle the game refuses a ball in (a trainer's) or no throw read shows nothing; a wild one lists the
     * bag's balls best first. */
    @Test
    fun theLineOnlyWhereABallCanBeThrown() {
        val read = foe(hp = 1)
        val mon = MonView(1, "FOE", 20, 1, 100, "", emptyList(), null)
        val balls = listOf(
            ItemView(CatchRules.POKE_BALL, "POKé BALL", 5, null, POCKET_POKE_BALLS),
            ItemView(CatchRules.ULTRA_BALL, "ULTRA BALL", 2, null, POCKET_POKE_BALLS),
            ItemView(CatchRules.REPEAT_BALL, "REPEAT BALL", 1, null, POCKET_POKE_BALLS),
        )
        val wild = SnapshotView(connected = true, inBattle = true, battleOpponent = listOf(mon), items = balls,
            isTrainerBattle = false, catchRead = read)
        val line = CatchChance.forSnapshot(wild)
        // No Pokédex read: the Repeat Ball has no number and stays out.
        assertEquals(listOf(CatchRules.ULTRA_BALL, CatchRules.POKE_BALL), line.map { it.itemId })
        assertEquals(listOf(5, 2), listOf(line[1].count, line[0].count))
        assertTrue(CatchChance.forSnapshot(wild.copy(catchRead = null)).isEmpty())
        assertTrue("a trainer's battle", CatchChance.forSnapshot(wild.copy(isTrainerBattle = true, catchRead = read.copy(battleTypeFlags = 0x8))).isEmpty())
        assertTrue("the catching lesson", CatchChance.forSnapshot(wild.copy(catchRead = read.copy(battleTypeFlags = 0x200))).isEmpty())
        assertTrue("two foes", CatchChance.forSnapshot(wild.copy(battleOpponent = listOf(mon, mon))).isEmpty())
        val safari = CatchChance.forSnapshot(wild.copy(catchRead = read.copy(battleTypeFlags = 0x80, safariFactor = 3)))
        assertEquals(listOf(CatchRules.SAFARI_BALL), safari.map { it.itemId })
        assertNull(safari[0].count)
    }

    /** No function, no sites: a ROM without retail's throw (here, nothing but zeros and the bonus table) finds nothing. */
    @Test
    fun noRetailFunctionNoSites() {
        val rom = ByteArray(0x10000)
        rom[0x100] = 20; rom[0x101] = 15; rom[0x102] = 10; rom[0x103] = 15
        rom[0x200] = 0x00; rom[0x201] = 0x01; rom[0x202] = 0x00; rom[0x203] = 0x08
        assertNull(CatchChance.find(LittleEndianBytes(rom)))
    }

    private fun sites(name: String): CatchSites? =
        File(RETAIL_ROM_DIR + name).takeIf { it.isFile }?.let { CatchChance.find(LittleEndianBytes(it.readBytes())) }

    /** Pinned on the English carts at what the decomps' builds say, and every retail cart here finds its family. */
    @Test
    fun retailCartsFindTheirThrow() {
        sites("Pokemon - FireRed Version (USA, Europe) (Rev 1).gba")?.let {
            assertEquals(CatchSites("FIRERED", 0x18208, 0x082547F4, 0x03004F90, safariPtr = 0x02023FE8, safariOff = 0x7C), it)
        }
        sites("Pokemon - Emerald Version (USA, Europe).gba")?.let {
            assertEquals(CatchSites("EMERALD", 0x208, 0x083203CC, 0x03005D10, safariPtr = 0x0202449C, safariOff = 0x7C), it)
        }
        sites("Pokemon - Ruby Version (USA, Europe) (Rev 1).gba")?.let {
            assertEquals(CatchSites("RUBY_SAPPHIRE", 0x208, 0x081FEC30, 0x030042E0, safariStatic = 0x02016089), it)
        }
        var n = 0
        retailRomFiles().forEach { rom ->
            val code = rom.inputStream().use { it.readNBytes(0xB0) }.let { String(it, 0xAC, 3, Charsets.ISO_8859_1) }
            if (code !in setOf("BPR", "BPG", "BPE", "AXV", "AXP")) return@forEach
            assertNotNull(rom.name, CatchChance.find(LittleEndianBytes(rom.readBytes())))
            n++
        }
        System.err.println("CatchChance: $n retail carts found their throw")
        if (File(RETAIL_ROM_DIR).isDirectory) assertTrue("only $n carts", n == 0 || n >= 40)
    }

    /** CFRU's hacks run their own throw (the retail function's table entry left behind), others edited the function, and
     * the expansion's builds have none of it: nothing shown rather than a wrong number. */
    @Test
    fun otherEnginesFindNothing() {
        for (name in listOf(
            "Pokemon Radical Red (v4.1).gba", "Pokemon Unbound (v2.1.1.1).gba", "Pokemon Amethyst (v1.4.3).gba",
            "Pokemon Ash Gray (v4.5.3).gba", "Pokemon Gaia (v3.2).gba", "Pokemon Odyssey (v4.1.1).gba",
            "Pokemon Lazarus (v2.0).gba", "Pokemon Emerald Rogue (v2.2.1-EX).gba", "Pokemon SoulGold (v1.2).gba",
        )) {
            val rom = File(RETAIL_ROM_DIR + name).takeIf { it.isFile } ?: continue
            assertNull(name, CatchChance.find(LittleEndianBytes(rom.readBytes())))
        }
        // And the in-place hacks that kept it do find it.
        for (name in listOf("Pokemon Emerald Kaizo (v2.0).gba", "Pokemon RiverTeal (2026-12-07).gba", "Pokemon Ultra Violet (v1.22).gba", "Pokemon Glazed (v9.2.0).gba")) {
            val rom = File(RETAIL_ROM_DIR + name).takeIf { it.isFile } ?: continue
            assertNotNull(name, CatchChance.find(LittleEndianBytes(rom.readBytes())))
        }
    }
}
