package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Pokémon Light Platinum+ (NATIVE_LIGHT_PLATINUM): retail Ruby rev 0 edited in place at retail's 16 MB, so it reads on
 * Ruby rev 0's config with its own names laid over (ActiveTables' emeraldHack) and its moved gWildMonHeaders on
 * GUIDE_TABLES_LIGHT_PLATINUM. No save of its own was on hand: the fixtures are retail Ruby rev 1's save booted in it
 * (`light_platinum`, on one of its own maps, since a map id means another place there) and a scripted wild battle in it
 * (`light_platinum_battle`, through rev 0's ScriptContext_SetupScript, 0x080655B8).
 */
class LightPlatinumDecodeTest {
    @After fun leaveIt() { emeraldHack = null }

    private fun playing() {
        activeGame = GameKind.EMERALD
        emeraldHack = emeraldHackFor(NATIVE_LIGHT_PLATINUM)
    }

    @Test
    fun `party and money decode from the save on retail's layout`() {
        playing()
        val t = decodeNative("light_platinum", NATIVE_LIGHT_PLATINUM)
        assertEquals(listOf(406, 405, 145, 282, 6, 144), t.party.map { it.species })
        assertEquals(listOf(100, 56, 68, 100, 100, 68), t.party.map { it.level })
        // Ruby's species ids, the hack's names for them.
        assertEquals(listOf("Rayquaza", "Groudon", "Zapdos", "Blaziken", "Charizard", "Articuno"),
            t.party.map { emeraldHack!!.species[it.species] })
        assertEquals(listOf("Fly", "Waterfall", "Dive", "Surf"), t.party[0].moves.map { lookupMove(it).name.lowercase().replaceFirstChar(Char::uppercase) })
        // Ruby / Sapphire keep no encryption key, so the money is plain at SaveBlock1 + 0x490.
        assertEquals(4961L, t.money)
        assertFalse(t.inBattle)
    }

    @Test
    fun `the battle fixture reads its battlers`() {
        playing()
        val t = decodeNative("light_platinum_battle", NATIVE_LIGHT_PLATINUM)
        assertTrue(t.inBattle)
        // RAYQUAZA (the save's lead) against the scripted wild Pikachu Lv5.
        assertEquals(406, t.battleMons[BATTLE_POS_PLAYER_LEFT].species)
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals(25, foe.species)
        assertEquals("Pikachu", speciesName(foe.species))
        assertEquals(5, foe.level)
    }

    @Test
    fun `its own names, moves and places lie over Ruby's`() {
        playing()
        val hack = emeraldHack!!
        assertTrue(hack.ownCase)
        // Every species slot, mixed case: slots kept and slots reused for the later games' Pokémon.
        assertEquals(411, hack.species.size)
        assertEquals("Bulbasaur", hack.species[1])
        assertEquals("Venipede", hack.species[13])
        assertEquals("Deino", hack.species[273])
        assertEquals(SpeciesTypes(17, 16), hack.types[273])   // Dark / Dragon
        // Its moves run to 511: retail's ids, then the later games'.
        assertEquals("Pound", hack.moves[1]?.name)
        assertEquals("Roost", hack.moves[355]?.name)
        assertEquals(MoveInfo("Flash Cannon", 8, 80), hack.moves[410])
        assertEquals("Psystruction", hack.moves[511]?.name)
        assertNull(hack.moves[512])
        assertEquals(512, hack.moveStats?.size)
        // Its places at Ruby's section ids, and its items in Ruby's slots.
        assertEquals("Yellow Town", hack.mapSecs[0])
        assertEquals("Zhery League", hack.mapSecs[15])
        assertEquals("Master Ball", hack.items[1])
        // The type chart and type names are retail's, so nothing carries them.
        assertNull(hack.typeChart)
        assertTrue(hack.typeNames.isEmpty())
    }

    @Test
    fun `it is found by its hash, at retail's size`() {
        assertEquals(NATIVE_LIGHT_PLATINUM, TelemetrySampler.rubySapphireHackConfig(TelemetrySampler.LIGHT_PLATINUM_PLUS_UNVERSIONED_SHA1))
        assertTrue(TelemetrySampler.LIGHT_PLATINUM_PLUS_UNVERSIONED_SHA1 in TelemetrySampler.SUPPORTED_HACK_SHA1S)
        assertEquals(GuideId.LIGHT_PLATINUM, guideId(GameKind.EMERALD, NATIVE_LIGHT_PLATINUM.guideTables))
        assertEquals(8, NATIVE_LIGHT_PLATINUM.shinyBelow)
    }

    @Test
    fun `the wild table moved, and the guide and dex tables check out against the ROM`() {
        val rom = RomFileReader.load(RETAIL_ROM_DIR + ROM) ?: return assumeTrue("no Light Platinum ROM", false)
        playing()
        PokedexSource.reader = rom
        val t = NATIVE_LIGHT_PLATINUM.guideTables!!
        assertEquals(0x08ACED20L, t.wildHeaders)
        assertTrue(guideTablesMatchRom(rom, t))
        assertTrue(pokedexMatchesRom(rom, NATIVE_LIGHT_PLATINUM.pokedex!!))
        // Its first town's grass: group 0 / num 0 (Yellow Town's map in Ruby's numbering is the hack's own).
        val counts = (0..33).flatMap { g -> (0..90).mapNotNull { n -> GuideRomSource.encounters(t, g, n)?.let { (g to n) to it } } }
        assertTrue("no map has wild Pokémon", counts.any { it.second.grass.isNotEmpty() })
    }

    @Test
    fun `the field features find retail Ruby rev 0's code where retail has it`() {
        val b = java.io.File(RETAIL_ROM_DIR + ROM).takeIf { it.isFile }?.readBytes()
        assumeTrue("no Light Platinum ROM on this machine", b != null)
        val read = { addr: Long, len: Int ->
            b!!.copyOfRange((addr - 0x08000000).toInt(), (addr - 0x08000000).toInt() + len)
        }
        playing()
        // Field items, PC anywhere and FLY come from AXVE rev 0's tables (the port's), each gated on its functions' code
        // CRCs - the hack edited retail in place, so they all still match.
        val fns = fieldItemsFor("AXVE", 0)!!
        assertTrue(fieldItemCodeMatches(fns, read))
        assertTrue(pcCodeMatches(fns.pc!!, read))
        assertTrue(flyCodeMatches(fns.fly!!, read))
        // The TM screen and FLASH: a hack with its own text takes the rebuild branch, which offers retail R / S's
        // tables for an AXVE header and lets the CRCs decide.
        assertTrue(tmCandidatesFor(GameKind.EMERALD, "AXVE", 0, rebuild = true).single().let { tmCodeMatches(it, read) })
        assertTrue(flashCandidatesFor(GameKind.EMERALD, "AXVE", 0, rebuild = true).single().let { flashCodeMatches(it, read) })
    }

    private companion object {
        const val ROM = "Pokemon Light Platinum (Light Platinum+).gba"
    }
}
