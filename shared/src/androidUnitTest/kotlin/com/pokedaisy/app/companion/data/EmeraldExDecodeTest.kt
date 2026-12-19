package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Pokémon Emerald Ex v1.0.5: pokeemerald-expansion 1.8.2, its own config and names (gen_expansion_tables.py emerald_ex).
 * A new game played headless (host_roms.conf's emerald_ex says how). */
class EmeraldExDecodeTest {
    @After fun tearDown() {
        activeGame = GameKind.FIRERED
        PokedexSource.reader = InProcessReader
    }

    @Test
    fun `the save - party, bag, money, place`() {
        activeGame = GameKind.EMERALD_EX
        val t = decodeNative("emerald_ex", NATIVE_EMERALD_EX)
        // Given by the game's own givemon.
        assertEquals(
            listOf("Torchic" to 12, "Mudkip" to 10, "Zigzagoon" to 6, "Pikachu" to 15, "Ralts" to 8, "Lucario" to 30),
            t.party.map { speciesName(it.species) to it.level },
        )
        t.party.forEach { assertEquals(it.maxHp, it.hp) }
        assertEquals(520, t.party[0].heldItem)
        assertEquals(28, t.party[3].heldItem)
        // Ralts is PSYCHIC / FAIRY (vanilla's type ids and expansion's FAIRY 18).
        assertEquals(14 to 18, activeSpeciesTypeData.getValue(280).let { it.type1 to it.type2 })
        assertTrue(t.items.map { it.itemId to it.quantity }.containsAll(
            listOf(28 to 5, 29 to 2, 43 to 3, 1 to 10, 582 to 1, 520 to 3, 707 to 1)))
        assertEquals("Potion", itemName(28))
        assertEquals("Mach Bike", itemName(707))
        assertEquals(15345L, t.money)
        assertEquals("Littleroot Town", activeMapSecData[t.regionMapSectionId]?.name)
        assertFalse(t.inBattle)
        assertPocketsInRange(t)
    }

    @Test
    fun `DEX - the save's flags`() {
        // Its save screen said POKeDEX 6: the six given.
        val dex = readPokedexState(FixtureMemoryReader.load("emerald_ex"), NATIVE_EMERALD_EX, POKEDEX_EMERALD_EX)!!
        assertEquals(setOf(255, 258, 263, 25, 280, 448), dex.caught)
        assertFalse(dex.national)
    }

    @Test
    fun `GUIDE - its trainers and wild tables, read from the ROM`() {
        activeGame = GameKind.EMERALD_EX
        val rom = RomFileReader.load(RETAIL_ROM_DIR + "Pokemon Emerald Ex (v1.0.5).gba")
        assumeTrue("no Emerald Ex ROM on this machine", rom != null)
        PokedexSource.reader = rom!!
        val t = NATIVE_EMERALD_EX.guideTables!!
        assertTrue(guideTablesMatchRom(rom, t))
        assertEquals(GuideId.EMERALD_EX, guideId(GameKind.EMERALD_EX, t))
        // Its first wild header, its first route's grass at Lv2 (the battle fixture's POOCHYENA among them).
        val route = GuideRomSource.encounters(t, 0, 18)!!
        assertEquals(setOf("Caterpie", "Poochyena", "Rattata", "Taillow", "Wurmple", "Zigzagoon"), route.grass.map { speciesName(it.species) }.toSet())
        // ROXANNE's two.
        assertEquals(listOf(74 to 15, 299 to 18), GuideRomSource.party(t, 265)!!.map { it.species to it.level })
    }

    @Test
    fun `a wild battle`() {
        activeGame = GameKind.EMERALD_EX
        val ram = FixtureMemoryReader.load("emerald_ex_battle")
        val t = decodeNative("emerald_ex_battle", NATIVE_EMERALD_EX)
        assertTrue(t.inBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals("Torchic" to 12, speciesName(me.species) to me.level)
        assertEquals(listOf(10, 45, 52, 28), me.moves.toList()) // Scratch, Growl, Ember, Sand Attack
        assertEquals("Poochyena" to 5, speciesName(foe.species) to foe.level)
        assertEquals(0 to BATTLE_INPUT_ACTION_SELECT, readNativeBattleInputFast(ram, NATIVE_EMERALD_EX))
    }

    /** PC anywhere and FLY: every function's first 32 bytes as found in the release (both opened headless: the PC's menu
     * from the field, a heal-location flight landing outside Petalburg's Pokemon Center with the controls free). */
    @Test
    fun `PC and FLY find their code`() {
        val f = java.io.File(RETAIL_ROM_DIR + "Pokemon Emerald Ex (v1.0.5).gba")
        assumeTrue("no Emerald Ex ROM on this machine", f.isFile)
        val b = f.readBytes()
        val read = { addr: Long, len: Int -> b.copyOfRange((addr - 0x08000000).toInt(), (addr - 0x08000000).toInt() + len) }
        val fns = fieldItemsForGame(GameKind.EMERALD_EX, "BPEE", 0)!!
        assertTrue(fieldItemCodeMatches(fns, read))
        assertTrue(pcCodeMatches(fns.pc!!, read))
        assertTrue(flyCodeMatches(fns.fly!!, read))
    }
}
