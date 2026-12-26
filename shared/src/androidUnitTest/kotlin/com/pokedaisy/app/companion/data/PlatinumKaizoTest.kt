package com.pokedaisy.app.companion.data

import com.pokedaisy.app.GameTitleCatalog
import okio.Path.Companion.toOkioPath
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Platinum Kaizo ([RenegadePlatinum]'s KAIZO_*): US Platinum rev 1 edited in place under the game code JAK7, read as Platinum with
 * Renegade Platinum's way of taking a hack's tables from the cart. Platinum's save loads in it (the platinum_kaizo fixtures' READMEs).
 */
class PlatinumKaizoTest {
    private val nds = File(System.getProperty("user.home"), "Downloads/Game ROMs & Emulation/nds")
    private val rom = File(nds, "Pokemon Platinum Kaizo (Nightmare).nds")

    private fun read(fixture: String): Telemetry {
        activeGame = GameKind.PLATINUM
        renegadePlatinum = true
        romLanguage = 'E'
        romGameCode = RenegadePlatinum.CODE
        return readGen4Telemetry(FixtureMemoryReader.load(fixture), GEN4_RENEGADE_PLATINUM)
    }

    @After
    fun reset() {
        renegadePlatinum = false
        RenegadePlatinum.data = null
        NdsArt.names = null
        romGameCode = ""
    }

    @Test
    fun `Platinum's save on its field`() {
        val t = read("platinum_kaizo")
        assertFalse(t.inBattle)
        assertEquals(listOf(429 to 30, 35 to 12, 387 to 5), t.party.map { it.species to it.level })
        t.party.forEach { assertEquals(it.maxHp, it.hp) }
        assertEquals(77, t.party[0].maxHp)
        assertEquals("Twinleaf Town", t.mapSecName)
        assertNull(guideId(GameKind.PLATINUM, null))                                   // its trainers and wild Pokémon are its own
    }

    @Test
    fun `a wild battle`() {
        val t = read("platinum_kaizo_battle")
        assertTrue(t.inBattle)
        val me = t.battleMons[BATTLE_POS_PLAYER_LEFT]
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals(429 to 30, me.species to me.level)
        assertEquals(77 to 77, me.hp to me.maxHp)
        assertEquals(listOf(247, 345, 100, 381), me.moves.toList())              // as its FIGHT screen listed them
        assertEquals(listOf(15, 15, 20, 30), me.pp.toList())
        assertEquals(22 to 5, foe.species to foe.level)
        assertEquals(0 to 2, foe.type1 to foe.type2)                                  // Normal / Flying, as retail's
        assertEquals(BATTLE_INPUT_ACTION_SELECT, t.battleInputState)
    }

    @Test
    fun `the cart - its code, its check and its tables`() {
        assumeTrue("no Platinum Kaizo ROM at $rom", rom.isFile)
        val path = rom.toOkioPath()
        val id = RomIdentityReader.forPath(path)
        // Read as US Platinum wherever a cart's code is asked for.
        assertEquals("CPUE" to 1, id.header(nds = true))
        assertEquals("CPUE", id.ndsGameCode())
        assertTrue(TelemetrySampler.ndsSupported(id.ndsGameCode(), id.ndsRevision()))
        assertEquals("Pokémon Platinum Kaizo", GameTitleCatalog.BY_SHA1[RenegadePlatinum.KAIZO_NIGHTMARE_SHA1])
        assertTrue(RenegadePlatinum.matches(path))
        assertFalse(withRomFile(path) { f -> RenegadePlatinum.platinumRedux { off, len -> f.readFully(off, len) } })
        val names = NdsArt.readNames(path)!!
        val data = NdsArt.readRenegade(path)!!
        assertEquals(speciesTypesPlatinum[429], data.speciesTypes[429])               // no species retyped
        assertFalse(data.fairy)
        assertEquals(typeEffectivenessPlatinumChart(), data.typeChart)
        assertEquals(180, data.moveData.getValue(63).power)                           // Hyper Beam: 150 in retail
        // Its own machines: TM07, TM08, TM12, TM15, TM17 and TM92.
        assertEquals(listOf(62, 233, 185, 173, 33, 357), listOf(7, 8, 12, 15, 17, 92).map { data.machines[it - 1] })
        assertEquals(94, data.machines.indices.count { data.machines[it] == tmMovesPlatinum[it] })
        assertTrue(data.wildRates.size > 100 * 3)
        activeGame = GameKind.PLATINUM
        renegadePlatinum = true
        RenegadePlatinum.data = data
        NdsArt.names = names
        assertEquals("???", typeName(9))                                              // Curse's type; Renegade's 9 is Fairy
        // All but the bag's: it patched the map check they call (0x0203A138).
        assertEquals(DsHelper.entries.toSet() - DsHelper.BAG, DsRetailCode.proven(path, id.ndsGameCode()!!, id.ndsRevision()))
    }

    /** Retail Platinum's own chart, read from its overlay 16 (the hack's is the same bytes 0x1C further on). */
    private fun typeEffectivenessPlatinumChart(): Map<Int, Int> {
        activeGame = GameKind.PLATINUM
        renegadePlatinum = false
        return activeTypeEffectiveness.filterValues { it != 100 }
    }
}
