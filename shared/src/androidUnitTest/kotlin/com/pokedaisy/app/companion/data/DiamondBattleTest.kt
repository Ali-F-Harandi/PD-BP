package com.pokedaisy.app.companion.data

import okio.Path.Companion.toOkioPath
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Diamond's battle and the ball throw's reads on a wild battle in OREBURGH GATE (`diamond_battle`), and the live place outdoors
 * in OREBURGH CITY (`diamond_town`): see the fixtures' READMEs (nds_dump; the reader's own bytes only, the battle overlay's
 * windows [DsCatchCode] checks among them). DIAMOND_BATTLE_RAM=<a dump's mainram.bin> and DIAMOND_BATTLE_OUT=<folder> write
 * one again.
 */
class DiamondBattleTest {
    @After fun tearDown() { diamondPearl = false; activeGame = GameKind.FIRERED }

    private fun run() { activeGame = GameKind.PLATINUM; diamondPearl = true; romLanguage = 'E'; romGameCode = "ADAE" }

    private fun read(): Telemetry { run(); return readGen4Telemetry(FixtureMemoryReader.load("diamond_battle"), GEN4_DIAMOND_US) }

    @Test
    fun `the battlers and the place`() {
        val t = read()
        assertTrue(t.inBattle)
        assertFalse(t.isDoubleBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        assertEquals(listOf(130, 30, 104, 104), listOf(me.species, me.level, me.hp, me.maxHp))
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals(listOf(74, 5), listOf(foe.species, foe.level))
        assertEquals(5, foe.statStages!![0])                 // INTIMIDATE took one Attack stage
        assertEquals(258, t.mapNum)
        assertEquals("Oreburgh Gate", t.mapSecName)
    }

    @Test
    fun `the throw - a cave, so the terrain and the time are read where Diamond keeps them`() {
        // The catch rates are on the DEX's pages: from the cart.
        val rom = File(File(RETAIL_ROM_DIR).parentFile, "nds/Pokemon - Diamond Version (USA) (Rev 5).nds")
        assumeTrue("no $rom", rom.isFile)
        val dir = kotlin.io.path.createTempDirectory("nds-art").toFile()
        try {
            assertTrue(NdsArt.extractTo(rom.toOkioPath(), dir.toOkioPath()))
            NdsArt.dir = dir.toOkioPath()
            val read = read().catchRead
            assertNotNull(read)
            assertEquals(CatchFamily.PLATINUM, read!!.family)
            assertEquals(74 to 255, read.species to read.catchRate)
            assertEquals(Gen4CatchRules.TERRAIN_CAVE, read.terrain)
            assertTrue("${read.timeOfDay}", read.timeOfDay in 0..4)
            assertEquals(0, read.turnCounter)
        } finally {
            NdsArt.dir = null
            dir.deleteRecursively()
        }
    }

    @Test
    fun `outdoors, the place is the player's block on the Town Map`() {
        run()
        val t = readGen4Telemetry(FixtureMemoryReader.load("diamond_town"), GEN4_DIAMOND_US)
        assertFalse(t.inBattle)
        assertEquals(listOf(45, 259, 749), listOf(t.mapNum, t.x, t.y))
        assertEquals("Oreburgh City", t.mapSecName)
        val map = activeRegionMap()!!
        assertEquals(259 / 32 to 749 / 32, t.regionMapTile)
        assertEquals("OREBURGH CITY", placeNamesDiamond[t.regionMapSectionId]?.uppercase())
        assertTrue(t.regionMapSectionId in map.sections)
    }

    @Test
    fun writesItsFixture() {
        val ram = System.getenv("DIAMOND_BATTLE_RAM")?.let(::File)
        val out = System.getenv("DIAMOND_BATTLE_OUT")?.let(::File)
        assumeTrue("DIAMOND_BATTLE_RAM / DIAMOND_BATTLE_OUT not set", ram?.isFile == true && out != null)
        run()
        val all = ram!!.readBytes()
        val kept = ByteArray(all.size)
        val reader = object : MemoryReader {
            override fun readCoreMemory(addr: Long, size: Int): ByteArray {
                val o = (addr - 0x02000000L).toInt()
                if (o < 0 || o + size > all.size) return ByteArray(size)
                all.copyInto(kept, o, o, o + size)
                return all.copyOfRange(o, o + size)
            }
        }
        val t = readGen4Telemetry(reader, GEN4_DIAMOND_US)
        readGen4BattleInput(reader, GEN4_DIAMOND_US.battle!!)
        println("DP battle ${t.inBattle} catch ${t.catchRead} map ${t.mapNum} ${t.mapSecName} foe ${t.battleMons.getOrNull(1)}")
        out!!.mkdirs()
        File(out, "mainram.bin").writeBytes(kept)
    }
}
