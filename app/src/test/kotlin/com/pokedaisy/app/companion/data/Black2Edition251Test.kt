package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import okio.Path.Companion.toOkioPath

/**
 * Black 2 251 Edition v2.1 ([Black2Edition251]): Black 2's reader on its RAM, the player's retail Black 2 save loaded in it
 * headless (the black2_251* fixtures' READMEs), and the cart told apart by its wild encounter archive (skips without the ROMs:
 * `-DromDir=`'s ../nds/).
 */
class Black2Edition251Test {
    private val nds = File(File(RETAIL_ROM_DIR).parentFile, "nds")
    private val rom = File(nds, "Pokemon Black 2 251 Edition (v2.1).nds")

    private fun read(fixture: String): Telemetry {
        activeGame = GameKind.BLACK2
        black2Edition251 = true
        romLanguage = 'E'
        romGameCode = ""
        return readGen5Telemetry(FixtureMemoryReader.load(fixture), GEN5_BLACK2)
    }

    @After
    fun reset() {
        black2Edition251 = false
        Black2Edition251.data = null
        activeGame = GameKind.FIRERED
    }

    @Test
    fun `the retail save on its field, as Black 2 reads it`() {
        val t = read("black2_251")
        assertFalse(t.inBattle)
        assertEquals(listOf(500, 571, 547, 520, 55, 505), t.party.map { it.species })
        assertEquals(listOf(394, 372, 457, 535), t.party[0].moves.toList())
        assertEquals(656_841L, t.money)
        assertEquals(465, t.mapNum)
        assertEquals("Humilau City", t.mapSecName)
        assertEquals(POKEDEX_BLACK2, t.pokedex!!.tables)
    }

    @Test
    fun `a wild battle on Route 1 at its command menu`() {
        val t = read("black2_251_wild")
        assertTrue(t.inBattle)
        assertEquals(false, t.isTrainerBattle)
        assertEquals(500 to 100, t.battleMons[BATTLE_POS_PLAYER_LEFT].let { it.species to it.level })
        assertEquals(505 to 58, t.battleMons[BATTLE_POS_OPPONENT_LEFT].let { it.species to it.level })   // WATCHOG
        assertEquals(listOf(505), t.battleFoes.map { it.species })
        assertEquals(BATTLE_INPUT_ACTION_SELECT, t.battleInputState)
    }

    @Test
    fun `no GUIDE - its wild areas and trainers are its own`() {
        activeGame = GameKind.BLACK2
        black2Edition251 = true
        assertNull(guideId(GameKind.BLACK2, null))
        black2Edition251 = false
        assertEquals(GuideId.BLACK2, guideId(GameKind.BLACK2, null))
    }

    @Test
    fun `the cart - detection, its wild rates`() {
        for (other in listOf("Pokemon - Black Version 2 (USA, Europe) (NDSi Enhanced).nds",
                "Pokemon - White Version 2 (USA, Europe) (NDSi Enhanced).nds",
                "Pokemon Blaze Black 2 Redux (v1.4.1) (EVless).nds")) {
            val f = File(nds, other)
            if (f.isFile) assertFalse(other, Black2Edition251.matches(f.toOkioPath()))
        }
        assumeTrue("no Black 2 251 Edition ROM at $rom", rom.isFile)
        assertTrue(Black2Edition251.matches(rom.toOkioPath()))
        val sha1 = java.security.MessageDigest.getInstance("SHA-1").digest(rom.readBytes()).joinToString("") { "%02x".format(it) }
        assertEquals(Black2Edition251.V2_1_SHA1, sha1)
        val data = NdsArt.read251(rom.toOkioPath())!!
        assertArrayEquals(tmMovesBlack, data.machines)                       // the machines are retail's
        assertTrue(data.wildRates.all { it.size > 100 * 3 })
        assertTrue(data.typeChart.isEmpty())
        // Its species' types are retail's: only held items and evolutions changed.
        assertEquals(emptyMap<Int, SpeciesTypes>(), data.speciesTypes.filter { (k, v) -> speciesTypesBlack[k] != v })
    }
}
