package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Pokémon Light Platinum without the "+" patch (NATIVE_LIGHT_PLATINUM_ORIGINAL): the same retail Ruby rev 0 edited in place,
 * its moves retail's, its text in capitals, its own places, region map and wild table. Its fixtures are the later "+" build's
 * own save, which loads in it on the same layout (`light_platinum_original`), and a scripted wild battle there
 * (`light_platinum_original_battle`).
 */
class LightPlatinumOriginalDecodeTest {
    @After fun leaveIt() { emeraldHack = null }

    private fun playing() {
        activeGame = GameKind.EMERALD
        emeraldHack = emeraldHackFor(NATIVE_LIGHT_PLATINUM_ORIGINAL)
    }

    private fun read(b: ByteArray) = { addr: Long, len: Int ->
        b.copyOfRange((addr - 0x08000000).toInt(), (addr - 0x08000000).toInt() + len)
    }

    private fun romBytes() = java.io.File(RETAIL_ROM_DIR + ROM).takeIf { it.isFile }?.readBytes()

    @Test
    fun `party, bag and money decode on retail's layout, under its own names`() {
        playing()
        val (t, rom) = decodeRetail("light_platinum_original", NATIVE_LIGHT_PLATINUM_ORIGINAL, ROM)
        assertEquals(listOf(18, 25, 4, 7, 35), t.party.map { it.species })
        // Slot 18 is retail's own bird everywhere else: this game reuses it.
        assertEquals(listOf("STARAPTOR", "PIKACHU", "CHARMANDER", "SQUIRTLE"), t.party.take(4).map { gameCase(speciesName(it.species)) })
        assertEquals(listOf(30, 14, 12, 12), t.party.take(4).map { it.level })
        assertTrue(t.party[4].isEgg)
        assertEquals(3000L, t.money)
        assertEquals("Yellow City", activeMapSecData[t.regionMapSectionId]?.name)
        assumeTrue("no Light Platinum ROM on this machine", rom != null)
        val bag = t.items.associate { it.itemId to it.quantity }
        assertEquals("$bag", 5, bag[13])
        assertEquals(10, bag[4])
        assertFalse(t.inBattle)
    }

    @Test
    fun `the battle fixture reads its battlers`() {
        playing()
        val t = decodeNative("light_platinum_original_battle", NATIVE_LIGHT_PLATINUM_ORIGINAL)
        assertTrue(t.inBattle)
        assertEquals(18, t.battleMons[BATTLE_POS_PLAYER_LEFT].species)
        assertEquals(25, t.battleMons[BATTLE_POS_OPPONENT_LEFT].species)
        assertEquals(5, t.battleMons[BATTLE_POS_OPPONENT_LEFT].level)
    }

    @Test
    fun `it is found by its hash, with its own places and map`() {
        val sha = TelemetrySampler.LIGHT_PLATINUM_UNVERSIONED_SHA1
        assertSame(NATIVE_LIGHT_PLATINUM_ORIGINAL, TelemetrySampler.rubySapphireHackConfig(sha))
        assertTrue(sha in TelemetrySampler.SUPPORTED_HACK_SHA1S)
        assertEquals("Pokémon Light Platinum", com.pokedaisy.app.GameTitleCatalog.BY_SHA1[sha])
        assertEquals(0xf0815ee7.toInt(), TelemetrySampler.retailTablesCrc(0x3dc1f0a8))
        // Its guide is HERE alone, as the first "+" build's.
        assertEquals(GuideId.LIGHT_PLATINUM, guideId(GameKind.EMERALD, NATIVE_LIGHT_PLATINUM_ORIGINAL.guideTables))
        playing()
        assertFalse(runningLightPlatinum)
        assertTrue(runningLightPlatinumOriginal)
        assertSame(mapSecDataLightPlatinumOriginal, activeMapSecData)
        assertEquals("Route 401", activeMapSecData[16]?.name)
        // The moves are retail's: none of the later games' that the "+" patch added.
        assertTrue(hackTextLightPlatinumOriginal.moves.isEmpty())
    }

    @Test
    fun `the guide, dex and wild tables check out against the ROM`() {
        val rom = RomFileReader.load(RETAIL_ROM_DIR + ROM) ?: return assumeTrue("no Light Platinum ROM", false)
        playing()
        PokedexSource.reader = rom
        val t = NATIVE_LIGHT_PLATINUM_ORIGINAL.guideTables!!
        assertEquals(0x089B8D2CL, t.wildHeaders)
        assertTrue(guideTablesMatchRom(rom, t))
        assertTrue(pokedexMatchesRom(rom, NATIVE_LIGHT_PLATINUM_ORIGINAL.pokedex!!))
        assertTrue(GuideRomSource.encounters(t, 0, 16)?.grass?.isNotEmpty() == true)
        // WILD PIN: vanilla's 20-byte headers with 12 grass slots.
        assertTrue(WildPin.offered(t))
        // Route 401's 5% slot in all 12 (played headless: the first encounter of a pinned walk was it).
        val pin = WildPin.pin(286, 0, 16, 0, GuideRomSource.pinSlotSets(t, WildPin.Method.LAND, 0, 16))!!
        assertEquals(48, pin.block.size)
        assertEquals(listOf(0x086B8020), pin.blocks.map { it.addr })
    }

    @Test
    fun `the field features find retail Ruby rev 0's code, FLY its own map type`() {
        val b = romBytes()
        assumeTrue("no Light Platinum ROM on this machine", b != null)
        val read = read(b!!)
        playing()
        val before = activeNativeConfig to activeUnmarkedNativeConfig
        activeNativeConfig = NATIVE_LIGHT_PLATINUM_ORIGINAL
        activeUnmarkedNativeConfig = NATIVE_LIGHT_PLATINUM_ORIGINAL
        val own = try {
            assertEquals(RUBY_SAPPHIRE_DAYCARE_STEP_COUNTER, runningQuickHatchCounterOff(GameKind.EMERALD, "AXVE"))
            fieldItemsForGame(GameKind.EMERALD, "AXVE", 0)!!
        } finally {
            activeNativeConfig = before.first
            activeUnmarkedNativeConfig = before.second
        }
        assertTrue(fieldItemCodeMatches(own, read))
        assertTrue(pcCodeMatches(own.pc!!, read))
        assertSame(FLY_LIGHT_PLATINUM_ORIGINAL, own.fly)
        assertTrue(flyCodeMatches(own.fly!!, read))
        assertTrue(flightCodeMatches(own.flight!!, read))
        assertTrue(flightSurfMatches(own.flight!!, read))
        assertTrue(flightAllowed(GameKind.EMERALD, retail = false, own.flight))
        assertSame(BOX_SWAP_PORTS["AXVE0"], boxSwapFor(own, NATIVE_LIGHT_PLATINUM_ORIGINAL))
        assertTrue(tmCandidatesFor(GameKind.EMERALD, "AXVE", 0, rebuild = true).single().let { tmCodeMatches(it, read) })
        assertTrue(flashCandidatesFor(GameKind.EMERALD, "AXVE", 0, rebuild = true).single().let { flashCodeMatches(it, read) })
    }

    private companion object {
        const val ROM = "Pokemon Light Platinum (Original).gba"
    }
}
