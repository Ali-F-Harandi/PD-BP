package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import okio.Path.Companion.toOkioPath

/**
 * The second Pokémon Light Platinum+ build (NATIVE_LIGHT_PLATINUM_B): the first build's code, RAM and ROM tables at the same
 * addresses, with its own places (its routes renumbered) and map boxes, 20 gender ratios and one move's accuracy. Its
 * fixtures are a new game played headless and saved in game in Yellow Town (`light_platinum_b`) and a scripted wild battle
 * there (`light_platinum_b_battle`, through rev 0's ScriptContext_SetupScript, 0x080655B8).
 */
class LightPlatinumBDecodeTest {
    @After fun leaveIt() { emeraldHack = null }

    private fun playing() {
        activeGame = GameKind.EMERALD
        emeraldHack = emeraldHackFor(NATIVE_LIGHT_PLATINUM_B)
    }

    @Test
    fun `party, bag and money decode from its own save on retail's layout`() {
        playing()
        // Ruby keeps its bag pockets' table in the ROM, so the bag reads with the ROM file at hand.
        val (t, rom) = decodeRetail("light_platinum_b", NATIVE_LIGHT_PLATINUM_B, ROM)
        assertEquals(listOf(18, 25, 4, 7, 35), t.party.map { it.species })
        assertEquals(listOf(30, 14, 12, 12), t.party.take(4).map { it.level })
        assertEquals(listOf("Pidgeot", "Pikachu", "Charmander", "Squirtle"), t.party.take(4).map { speciesName(it.species) })
        assertTrue(t.party[4].isEgg)
        assertEquals(89, t.party[0].hp)
        assertEquals(3000L, t.money)
        assertEquals(0, t.regionMapSectionId)
        assertEquals("Yellow Town", t.mapSecName ?: activeMapSecData[t.regionMapSectionId]?.name)
        assumeTrue("no Light Platinum ROM on this machine", rom != null)
        val bag = t.items.associate { it.itemId to it.quantity }
        assertEquals("$bag", 5, bag[13])   // Potion
        assertEquals(10, bag[4])   // Poké Ball
        assertEquals(3, bag[86])   // Repel
        assertFalse(t.inBattle)
    }

    @Test
    fun `the battle fixture reads its battlers`() {
        playing()
        val t = decodeNative("light_platinum_b_battle", NATIVE_LIGHT_PLATINUM_B)
        assertTrue(t.inBattle)
        assertEquals(18, t.battleMons[BATTLE_POS_PLAYER_LEFT].species)
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals("Pikachu", speciesName(foe.species))
        assertEquals(5, foe.level)
    }

    @Test
    fun `its places and gender ratios are its own, the rest the first build's`() {
        playing()
        val a = hackTextLightPlatinum
        val b = hackTextLightPlatinumB
        assertNotSame(a, b)
        assertSame(a.species, b.species)
        assertSame(a.moves, b.moves)
        assertSame(a.items, b.items)
        assertEquals("Route 1", a.mapSecs[16])
        assertEquals("Route 401", b.mapSecs[16])
        assertEquals("Kosaka City", b.mapSecs[27])
        assertEquals(MapSecInfo("Kosaka City", 0, 25, 8, 1, 2), mapSecDataLightPlatinumB[27])
        assertEquals(20, (0 until 412).count { a.genderRatios!![it] != b.genderRatios!![it] })
        assertEquals(1, a.moveStats!!.indices.count { a.moveStats!![it] != b.moveStats!![it] })
        assertTrue(runningLightPlatinum)
        assertTrue(runningLightPlatinumB)
        assertSame(mapSecDataLightPlatinumB, activeMapSecData)
    }

    @Test
    fun `it is found by its hash, at retail's size`() {
        assertSame(NATIVE_LIGHT_PLATINUM_B, TelemetrySampler.rubySapphireHackConfig(TelemetrySampler.LIGHT_PLATINUM_PLUS_B_UNVERSIONED_SHA1))
        assertTrue(TelemetrySampler.LIGHT_PLATINUM_PLUS_B_UNVERSIONED_SHA1 in TelemetrySampler.SUPPORTED_HACK_SHA1S)
        assertEquals(GuideId.LIGHT_PLATINUM_B, guideId(GameKind.EMERALD, NATIVE_LIGHT_PLATINUM_B.guideTables))
        // The first build's guide stays its own (HERE only).
        assertEquals(GuideId.LIGHT_PLATINUM, guideId(GameKind.EMERALD, NATIVE_LIGHT_PLATINUM.guideTables))
        assertEquals(0xf0815ee7.toInt(), TelemetrySampler.retailTablesCrc(0x4499ae2f))
        assertEquals("Pokémon Light Platinum", com.pokedaisy.app.GameTitleCatalog.BY_SHA1[TelemetrySampler.LIGHT_PLATINUM_PLUS_B_UNVERSIONED_SHA1])
    }

    @Test
    fun `the guide and dex tables check out against the ROM`() {
        val rom = RomFileReader.load(RETAIL_ROM_DIR + ROM) ?: return assumeTrue("no Light Platinum ROM", false)
        playing()
        PokedexSource.reader = rom
        val t = NATIVE_LIGHT_PLATINUM_B.guideTables!!
        assertEquals(0x08ACED20L, t.wildHeaders)
        assertTrue(guideTablesMatchRom(rom, t))
        assertTrue(pokedexMatchesRom(rom, NATIVE_LIGHT_PLATINUM_B.pokedex!!))
        // Route 401 (group 0 / num 16, the save's next map north) has grass.
        assertTrue(GuideRomSource.encounters(t, 0, 16)?.grass?.isNotEmpty() == true)
    }

    @Test
    fun `the field features find retail Ruby rev 0's code where retail has it`() {
        val b = java.io.File(RETAIL_ROM_DIR + ROM).takeIf { it.isFile }?.readBytes()
        assumeTrue("no Light Platinum ROM on this machine", b != null)
        val read = { addr: Long, len: Int ->
            b!!.copyOfRange((addr - 0x08000000).toInt(), (addr - 0x08000000).toInt() + len)
        }
        playing()
        val fns = fieldItemsFor("AXVE", 0)!!
        assertTrue(fieldItemCodeMatches(fns, read))
        assertTrue(pcCodeMatches(fns.pc!!, read))
        // Retail Ruby rev 0's FLY but its rewritten GetMapsecType: its own table (FLY_LIGHT_PLATINUM_B) in its place.
        assertFalse(flyCodeMatches(fns.fly!!, read))
        val before = activeNativeConfig to activeUnmarkedNativeConfig
        activeNativeConfig = NATIVE_LIGHT_PLATINUM_B
        activeUnmarkedNativeConfig = NATIVE_LIGHT_PLATINUM_B
        val own = try {
            // QUICK HATCH: retail Ruby's daycare counter (hatched headless on its own save's Egg).
            assertEquals(RUBY_SAPPHIRE_DAYCARE_STEP_COUNTER, runningQuickHatchCounterOff(GameKind.EMERALD, "AXVE"))
            fieldItemsForGame(GameKind.EMERALD, "AXVE", 0)!!
        } finally {
            activeNativeConfig = before.first
            activeUnmarkedNativeConfig = before.second
        }
        assertSame(FLY_LIGHT_PLATINUM_B, own.fly)
        assertSame(FLIGHT_LIGHT_PLATINUM_B, own.flight)
        assertTrue(flyCodeMatches(own.fly!!, read))
        assertTrue(flightCodeMatches(own.flight!!, read))
        // Water: its surf routines are Ruby's (flown headless: landed on Route 405's pond surfing, took off from it, landed on foot).
        assertTrue(flightSurfMatches(own.flight!!, read))
        assertTrue(flightAllowed(GameKind.EMERALD, retail = false, own.flight))
        assertSame(BOX_SWAP_PORTS["AXVE0"], boxSwapFor(own, NATIVE_LIGHT_PLATINUM_B))
        BOX_SWAP_PORTS.getValue("AXVE0").let { b ->
            assertEquals(b.codeCrcs, listOf(b.boxMonToMon, b.boxMonRestorePP, b.getBoxMonData).map { crc32(read(it, 32)) })
        }
        assertTrue(tmCandidatesFor(GameKind.EMERALD, "AXVE", 0, rebuild = true).single().let { tmCodeMatches(it, read) })
        assertTrue(flashCandidatesFor(GameKind.EMERALD, "AXVE", 0, rebuild = true).single().let { flashCodeMatches(it, read) })
    }

    @Test
    fun `POKEMON CENTER finds retail Ruby's specials`() {
        val f = java.io.File(RETAIL_ROM_DIR + ROM)
        assumeTrue("no Light Platinum ROM on this machine", f.isFile)
        // HealPlayerParty (gSpecials' first entry, 0x080C52B1) healed its own save's lead from 3 HP to 89, headless.
        val c = PokemonCenter.find(f.toOkioPath())!!
        assertEquals(0, c.heal)
        assertTrue(c.nickname != null && c.forget != null && c.relearnSpecial != null)
    }

    @Test
    fun `NEXT BOSS reads every boss's team from the ROM, in order, and follows the save's flags`() {
        val bosses = gameGuide(GuideId.LIGHT_PLATINUM_B)!!.bosses
        assertEquals(26, bosses.size)
        // Both Leagues are one run each for LEVEL CAP: its cap there is the champion's level, not the first member's.
        val leagues = bosses.filter { it.title.startsWith("ELITE FOUR") || it.title.startsWith("CHAMPION") }
        assertEquals(10, leagues.size)
        assertTrue(leagues.all { it.where in LevelCap.LEAGUE })
        val rom = RomFileReader.load(RETAIL_ROM_DIR + ROM) ?: return assumeTrue("no Light Platinum ROM", false)
        playing()
        PokedexSource.reader = rom
        val t = NATIVE_LIGHT_PLATINUM_B.guideTables!!
        val none = SaveProgress(ByteArray(0x120), ByteArray(0x200))
        // Each boss's highest level, read from its party in the ROM: the Zhery region, then the Lauren region.
        val tops = bosses.map { b -> GuideRomSource.party(t, b.trainer(none))!!.maxOf { it.level } }
        assertEquals(
            listOf(22, 27, 35, 40, 45, 48, 54, 64, 67, 69, 71, 73, 77, 64, 66, 68, 70, 72, 74, 76, 78, 75, 77, 79, 81, 85),
            tops,
        )
        assertEquals(bosses[0], bosses.first { !it.isDone(none) })
        // The save from a new game in Yellow Town: no badge yet.
        val p = decodeNative("light_platinum_b", NATIVE_LIGHT_PLATINUM_B).progress
        if (p != null) assertEquals(bosses[0], bosses.first { !it.isDone(p) })
        // Badge 1 set: the second leader is next.
        val one = ByteArray(0x120).also { it[0x807 / 8] = (1 shl (0x807 % 8)).toByte() }
        assertEquals(bosses[1], bosses.first { !it.isDone(SaveProgress(one, ByteArray(0x200))) })
    }

    @Test
    fun `WILD PIN pins its moved table's slots, by vanilla's layout`() {
        assertTrue(WildPin.offered(GUIDE_TABLES_LIGHT_PLATINUM_B))
        // The first build stays as it was.
        assertFalse(WildPin.offered(GUIDE_TABLES_LIGHT_PLATINUM))
        val rom = RomFileReader.load(RETAIL_ROM_DIR + ROM) ?: return assumeTrue("no Light Platinum ROM", false)
        playing()
        PokedexSource.reader = rom
        val t = GUIDE_TABLES_LIGHT_PLATINUM_B
        fun pin(m: WildPin.Method, num: Int, species: Int) = GuideRomSource.pinSlotSets(t, m, 0, num).let { WildPin.pin(species, 0, num, 0, it) }!!
        // Route 401 (0.16)'s grass: its 1% slot's Pokemon at Lv 5 in all 12 slots (played headless: two pinned walks met
        // it, the walk without the pin a slot-0 Pokemon).
        val land = pin(WildPin.Method.LAND, 16, 4)
        assertEquals(listOf(0x0839C4E0), land.blocks.map { it.addr })
        assertEquals(48, land.block.size)
        assertEquals(5 to 5, land.minLevel to land.maxLevel)
        assertTrue(land.onMap(0, 16))
        assertFalse(land.onMap(0, 22))
        // Route 405 (0.22): surfing's 1% slot (met surfing, headless), rock smash and the rods' 10 slots.
        val water = pin(WildPin.Method.WATER, 22, 98)
        assertEquals(listOf(0x086B705C), water.blocks.map { it.addr })
        assertEquals(20, water.block.size)
        assertEquals(25 to 30, water.minLevel to water.maxLevel)
        assertEquals(listOf(0x086B7078), pin(WildPin.Method.ROCK_SMASH, 22, 214).blocks.map { it.addr })
        assertEquals(40, pin(WildPin.Method.FISHING, 22, 313).block.size)
        // A map without that way has no pin.
        assertTrue(GuideRomSource.pinSlotSets(t, WildPin.Method.WATER, 0, 16).isEmpty())
        // Out at its wild battle's start: the battle fixture's gBattleTypeFlags read as wild.
        val mem = FixtureMemoryReader.load("light_platinum_b_battle")
        val b = mem.readCoreMemory(NATIVE_LIGHT_PLATINUM_B.battleTypeFlags, 4)
        val flags = (b[0].toInt() and 0xFF) or (b[1].toInt() and 0xFF shl 8) or (b[2].toInt() and 0xFF shl 16) or (b[3].toInt() shl 24)
        assertEquals(0, flags and 0x08)
        assertTrue(WildPin.endsNow(wasBattling = false, battling = true) { flags })
    }

    @Test
    fun `its hero is its own art, so PLAYER LOOK has nothing of Ruby's to dress`() {
        val f = java.io.File(RETAIL_ROM_DIR + ROM).takeIf { it.isFile } ?: return assumeTrue("no Light Platinum ROM", false)
        // None of Ruby's hero sheets (walking, bikes, surfing, the map head) is in it: no look can be put on.
        val scan = PlayerLook.scan(f.readBytes())
        assertEquals(emptySet<LookChar>(), scan.chars)
        assertTrue(scan.hitsOf(LookChar.RS_BRENDAN, LookPart.RS_NORMAL).isEmpty())
        assertTrue(scan.hitsOf(LookChar.RS_MAY, LookPart.RS_NORMAL).isEmpty())
    }

    private companion object {
        const val ROM = "Pokemon Light Platinum (Light Platinum+) (2026-07-25).gba"
    }
}
