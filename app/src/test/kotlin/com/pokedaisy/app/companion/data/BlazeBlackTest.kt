package com.pokedaisy.app.companion.data

import com.pokedaisy.app.companion.data.save.SaveEditorHacks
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
 * Blaze Black / Volt White v3.1 ([BlazeBlack]): Black's and White's reader on their RAM, the player's retail Black save
 * loaded in them headless (the blaze_black* and volt_white fixtures' READMEs), and their tables read from the cart (skips
 * without the ROMs: `-DromDir=`'s ../nds/).
 */
class BlazeBlackTest {
    private val nds = File(File(RETAIL_ROM_DIR).parentFile, "nds")
    private val full = File(nds, "Pokemon Blaze Black (v3.1) (Full).nds")
    private val builds = listOf(
        "Pokemon Blaze Black (v3.1) (Clean).nds" to BlazeBlack.BLAZE_BLACK_V3_1_CLEAN_SHA1,
        "Pokemon Blaze Black (v3.1) (Full).nds" to BlazeBlack.BLAZE_BLACK_V3_1_FULL_SHA1,
        "Pokemon Volt White (v3.1) (Clean).nds" to BlazeBlack.VOLT_WHITE_V3_1_CLEAN_SHA1,
        "Pokemon Volt White (v3.1) (Full).nds" to BlazeBlack.VOLT_WHITE_V3_1_FULL_SHA1,
    )

    private fun read(fixture: String, kind: GameKind = GameKind.BLACK): Telemetry {
        activeGame = kind
        blazeBlack = true
        romLanguage = 'E'
        romGameCode = ""
        return readGen5Telemetry(FixtureMemoryReader.load(fixture), gen5ConfigFor(kind)!!)
    }

    @After
    fun reset() {
        blazeBlack = false
        BlazeBlack.data = null
        NdsArt.names = null
        SaveEditorHacks.enabled = false
        activeGame = GameKind.FIRERED
    }

    @Test
    fun `Blaze Black - the retail save on its field, as Black reads it`() {
        val t = read("blaze_black")
        assertFalse(t.inBattle)
        assertEquals(listOf(381, 245, 639, 521, 612), t.party.map { it.species })
        assertEquals(listOf(100, 100, 100, 81, 82), t.party.map { it.level })
        assertEquals(listOf(406, 473, 58, 85), t.party[0].moves.toList())
        assertEquals(684_260L, t.money)
        assertEquals(68, t.mapNum)
        assertEquals("Gear Station", t.mapSecName)
        assertEquals(POKEDEX_BLACK, t.pokedex!!.tables)
    }

    @Test
    fun `Volt White - the same save on its field, White's addresses`() {
        val t = read("volt_white", GameKind.WHITE)
        assertFalse(t.inBattle)
        assertEquals(listOf(381, 245, 639, 521, 612), t.party.map { it.species })
        assertEquals(684_260L, t.money)
        assertEquals("Gear Station", t.mapSecName)
    }

    @Test
    fun `Blaze Black - a Battle Subway battle at its command menu`() {
        val t = read("blaze_black_trainer")
        assertTrue(t.inBattle)
        assertEquals(true, t.isTrainerBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals(Triple(381, 50, 156), Triple(me.species, me.level, me.hp))   // LATIOS, the subway's Lv50
        assertEquals(156, me.maxHp)
        assertEquals(9 to 50, foe.species to foe.level)                           // BLASTOISE
        assertEquals(BATTLE_INPUT_ACTION_SELECT, t.battleInputState)
    }

    @Test
    fun `the carts - detection, every build`() {
        for (retail in listOf("Pokemon - Black Version (USA, Europe) (NDSi Enhanced).nds",
                "Pokemon - White Version (USA, Europe) (NDSi Enhanced) [b].nds")) {
            val f = File(nds, retail)
            if (f.isFile) assertFalse(retail, BlazeBlack.matches(f.toOkioPath()))
        }
        var seen = 0
        for ((name, sha1) in builds) {
            val rom = File(nds, name).takeIf { it.isFile } ?: continue
            seen++
            assertTrue(name, BlazeBlack.matches(rom.toOkioPath()))
            assertEquals(name, sha1, java.security.MessageDigest.getInstance("SHA-1").digest(rom.readBytes()).joinToString("") { "%02x".format(it) })
            val data = NdsArt.readBlazeBlack(rom.toOkioPath())!!
            assertArrayEquals(name, tmMovesBlack, data.machines)              // the machines are retail's
            assertTrue(name, data.wildRates.all { it.size > 100 * 3 })
            assertTrue(name, data.typeChart.isEmpty())                        // Black's own chart stays
            // The Clean builds keep retail's species and moves.
            if ("Clean" in name) {
                assertEquals(name, emptyMap<Int, SpeciesTypes>(), data.speciesTypes.filter { (k, v) -> speciesTypesBlack[k] != v })
                assertEquals(SpeciesTypes(10, 1), data.speciesTypes[500])   // EMBOAR: Fire / Fighting
            }
        }
        assumeTrue("no Blaze Black / Volt White ROM in $nds", seen > 0)
    }

    @Test
    fun `Full - its own types and moves, in the companion's tables`() {
        assumeTrue("no Blaze Black ROM at $full", full.isFile)
        val names = NdsArt.readNames(full.toOkioPath())!!
        val data = NdsArt.readBlazeBlack(full.toOkioPath())!!
        assertEquals(18, data.speciesTypes.count { (k, v) -> speciesTypesBlack[k] != v })
        assertEquals(SpeciesTypes(10, 4), data.speciesTypes[500])            // EMBOAR: Fire / Ground (retail: Fighting)
        assertEquals(SpeciesTypes(12, 16), data.speciesTypes[497])           // SERPERIOR: Grass / Dragon
        assertEquals(SpeciesTypes(1, 2), data.speciesTypes[83])              // FARFETCH'D: Fighting / Flying
        assertEquals(46, data.moveData.count { (k, v) -> moveDataBlack[k]?.let { it.type to it.power } != (v.type to v.power) })
        assertEquals(Triple(names.moves[15], 12, 60), data.moveData.getValue(15).let { Triple(it.name, it.type, it.power) })   // Cut: Grass, 60
        assertEquals(100, data.moveData.getValue(91).power)                  // Dig
        assertEquals(559, data.moveData.keys.max())
        BlazeBlack.data = data
        NdsArt.names = names
        activeGame = GameKind.BLACK
        blazeBlack = true
        assertEquals(SpeciesTypes(10, 4), activeSpeciesTypeData[500])
        assertEquals(12 to 60, lookupMove(15).let { it.type to it.power })
        assertNull(guideId(GameKind.BLACK, null))
        assertNull(guideId(GameKind.WHITE, null))
        blazeBlack = false
        assertEquals(SpeciesTypes(10, 1), activeSpeciesTypeData[500])        // retail Black again
        assertEquals(GuideId.BLACK, guideId(GameKind.BLACK, null))
    }

    @Test
    fun `the save editor - a family of their own`() {
        assumeTrue("no Blaze Black ROM at $full", full.isFile)
        assertTrue(SaveEditorHacks.isDsHack(BlazeBlack.CODE_BLACK, full.toOkioPath()))
        SaveEditorHacks.enabled = true
        assertEquals("blaze-black", NdsArt.readGen5SaveTables(full.toOkioPath())!!.family)
    }
}
