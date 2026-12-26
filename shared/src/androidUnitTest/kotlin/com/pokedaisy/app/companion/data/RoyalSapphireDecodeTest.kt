package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Pokémon Royal Sapphire v1.7 (NATIVE_ROYAL_SAPPHIRE): retail Sapphire rev 1 edited in place and padded out to
 * 32 MB, so it reads on Sapphire's config with its own names laid over (ActiveTables' emeraldHack) and one moved
 * table, gWildMonHeaders, on GUIDE_TABLES_ROYAL_SAPPHIRE. The fixtures are the user's own save (`royal_sapphire`,
 * standing in Slateport City) and a scripted wild battle in it (`royal_sapphire_battle`).
 */
class RoyalSapphireDecodeTest {
    @After fun leaveIt() { emeraldHack = null }

    private fun playing() {
        activeGame = GameKind.EMERALD
        emeraldHack = emeraldHackFor(NATIVE_ROYAL_SAPPHIRE)
    }

    @Test
    fun `party and location decode from the real save`() {
        playing()
        val t = decodeNative("royal_sapphire", NATIVE_ROYAL_SAPPHIRE)
        assertEquals(6, t.party.size)
        val lead = t.party[0]
        assertEquals(100, lead.level)
        assertEquals(290, lead.maxHp)
        // Species 235 is retail's SMEARGLE slot, which the hack renamed.
        assertEquals(235, lead.species)
        assertEquals("SNEASLER", speciesName(lead.species))
        assertEquals(listOf(100, 100, 41, 42, 35, 32), t.party.map { it.level })
        // Its moves read the hack's names: move 90 is retail's FISSURE slot.
        assertEquals("EARTH POWER", lookupMove(90).name)
        assertTrue("EARTH POWER" in t.party[3].moves.filter { it != 0 }.map { lookupMove(it).name })
        // Ruby / Sapphire keep no encryption key, so the money is plain at SaveBlock1 + 0x490.
        assertEquals(107884L, t.money)
        assertFalse(t.inBattle)
    }

    @Test
    fun `the battle fixture reads the hack's own battlers`() {
        playing()
        val t = decodeNative("royal_sapphire_battle", NATIVE_ROYAL_SAPPHIRE)
        assertTrue(t.inBattle)
        // SNEASLER against the scripted wild PIKACHU Lv5.
        assertEquals("SNEASLER", speciesName(t.battleMons[BATTLE_POS_PLAYER_LEFT].species))
        val foe = t.battleMons[BATTLE_POS_OPPONENT_LEFT]
        assertEquals("PIKACHU", speciesName(foe.species))
        assertEquals(5, foe.level)
    }

    @Test
    fun `its own names, types and places lie over Sapphire's`() {
        playing()
        val hack = emeraldHack!!
        // The four species slots it reused, and their types from its gBaseStats.
        assertEquals("Meltan", hack.species[83])
        assertEquals("Overqwil", hack.species[132])
        assertEquals("Sneasler", hack.species[235])
        assertEquals("Melmetal", hack.species[411])
        assertEquals(SpeciesTypes(8, 8), hack.types[83])     // Meltan: Steel
        assertEquals(SpeciesTypes(3, 17), hack.types[132])   // Overqwil: Poison / Dark
        assertEquals(SpeciesTypes(3, 1), hack.types[235])    // Sneasler: Poison / Fighting
        // Its routes carry names rather than numbers, and a few places were renamed outright.
        assertEquals("118 Coast", hack.mapSecs[33])
        assertEquals("Scorched Cave", hack.mapSecs[80])
        assertEquals("Navel Rock", hack.mapSecs[73])
        // Its moves, and the move advice's data for every one of them (it rebalanced them throughout).
        assertEquals("Earth Power", hack.moves[90]?.name)
        assertEquals("Head Smash", hack.moves[11]?.name)
        assertEquals(MOVES_COUNT, hack.moveStats?.size)
        // The type chart, type names and the regional order are retail's, so nothing carries them.
        assertNull(hack.typeChart)
        assertTrue(hack.typeNames.isEmpty())
        assertEquals(1, hack.items.size)   // GOOD ROD -> FISHING ROD
    }

    @Test
    fun `it is found by its hash, over retail's 16 MB limit`() {
        assertEquals(NATIVE_ROYAL_SAPPHIRE, TelemetrySampler.rubySapphireHackConfig(TelemetrySampler.ROYAL_SAPPHIRE_V1_7_SHA1))
        assertNull(TelemetrySampler.rubySapphireHackConfig("0".repeat(40)))
        assertTrue(TelemetrySampler.ROYAL_SAPPHIRE_V1_7_SHA1 in TelemetrySampler.SUPPORTED_HACK_SHA1S)
        // EXPAND and the field reads borrow retail Sapphire rev 1's row: it leaves every table that row
        // names untouched (checked headless with `wideon 22 bafedae5` + `widecheck`).
        assertEquals(0xbafedae5.toInt(), TelemetrySampler.retailTablesCrc(0xfde50ad2.toInt()))
        assertNull(TelemetrySampler.retailTablesCrc(0xbafedae5.toInt()))
    }

    @Test
    fun `the bag, the places and the dex read with the ROM in hand`() {
        playing()
        val (t, rom) = decodeRetail("royal_sapphire", NATIVE_ROYAL_SAPPHIRE, ROM)
        assumeTrue("no Royal Sapphire ROM on this machine", rom != null)
        val names = itemNamesEmeraldGame
        // R / S keep their bag pockets in a ROM table, so the bag only reads with the ROM.
        assertEquals("FULL RESTORE x65", pocket(t, POCKET_ITEMS, names).first())
        assertEquals("GREAT BALL x65", pocket(t, POCKET_POKE_BALLS, names).first())
        assertEquals("TM02 x1", pocket(t, POCKET_TM_HM, names).first())
        assertEquals("CHERI BERRY x2", pocket(t, POCKET_BERRIES, names).first())
        // Its one renamed item, through the overlay rather than the bundled table.
        assertEquals("FISHING ROD", itemName(263))
        // The place it stands in, named from the merged map sections.
        assertEquals(8, t.regionMapSectionId)
        assertEquals("Slateport City", activeMapSecData[t.regionMapSectionId]?.name)
        assertEquals("118 Coast", activeMapSecData[33]?.name)
        // Its Pokedex is Sapphire's tables, rewritten in place.
        assertEquals(364, t.pokedex!!.seen.size)
        assertEquals(240, t.pokedex!!.caught.size)
        PokedexSource.reader = rom!!
        val pikachu = PokedexSource.entry(NATIVE_ROYAL_SAPPHIRE.pokedex!!, 25)!!
        assertEquals("MOUSE", pikachu.category)
        assertEquals(listOf(35, 55, 30, 50, 40, 90), pikachu.baseStats)
    }

    @Test
    fun `the wild table moved, and Slateport City's grass comes out of the new one`() {
        val rom = RomFileReader.load(RETAIL_ROM_DIR + ROM) ?: return assumeTrue("no Royal Sapphire ROM", false)
        playing()
        PokedexSource.reader = rom
        val t = NATIVE_ROYAL_SAPPHIRE.guideTables!!
        assertEquals(GUIDE_TABLES_ROYAL_SAPPHIRE, t)
        assertEquals(0x0859E840L, t.wildHeaders)
        // Retail Sapphire's address holds other data in the hack, so the old one finds nothing here.
        assertEquals(0x0839D2B4L, GUIDE_TABLES_SAPPHIRE.wildHeaders)

        // The fixture's own map: group 0 / num 1 is Slateport City, which retail has no grass on and the hack
        // does - the whole point of the moved table. The game's own encounter tables list the same twelve.
        val here = GuideRomSource.encounters(t, 0, 1)!!
        assertTrue(here.grass.isNotEmpty())
        assertTrue(here.grass.all { it.minLevel == 14 && it.maxLevel == 14 })
        assertEquals(
            setOf("EKANS", "SUNKERN", "EXEGGCUTE", "PLUSLE", "MINUN", "SNUBBULL",
                "DODUO", "PINECO", "NUMEL", "POOCHYENA", "SPEAROW"),
            here.grass.map { speciesName(it.species) }.toSet(),
        )
        // Petalburg City (0 / 0) gained grass too, at the level its tables give.
        val petalburg = GuideRomSource.encounters(t, 0, 0)!!
        assertTrue(petalburg.grass.all { it.minLevel == 5 })
        assertTrue("SKITTY" in petalburg.grass.map { speciesName(it.species) })
    }

    @Test
    fun `the field features find retail Sapphire's code where retail has it`() {
        val b = java.io.File(RETAIL_ROM_DIR + ROM).takeIf { it.isFile }?.readBytes()
        assumeTrue("no Royal Sapphire ROM on this machine", b != null)
        val read = { addr: Long, len: Int ->
            b!!.copyOfRange((addr - 0x08000000).toInt(), (addr - 0x08000000).toInt() + len)
        }
        playing()
        // Field items, PC anywhere and FLY come from AXPE rev 1's tables, each gated on its functions' code CRCs -
        // the hack edited retail in place, so they all still match.
        val fns = fieldItemsFor("AXPE", 1)!!
        assertTrue(fieldItemCodeMatches(fns, read))
        assertTrue(pcCodeMatches(fns.pc!!, read))
        assertTrue(flyCodeMatches(fns.fly!!, read))
        // TMs from the bag: a hack with its own text takes the rebuild branch, which now offers retail R / S's table
        // for an AXVE / AXPE header and lets the CRCs decide.
        val tm = tmCandidatesFor(GameKind.EMERALD, "AXPE", 1, rebuild = true).single()
        assertEquals(TM_SAPPHIRE, tm)
        assertTrue(tmCodeMatches(tm, read))
        // FLASH the same way, and its badge rule is retail's own bytes (no CFRU hook, no patched-out check).
        val flash = flashCandidatesFor(GameKind.EMERALD, "AXPE", 1, rebuild = true).single()
        assertEquals(FLASH_SAPPHIRE, flash)
        assertTrue(flashCodeMatches(flash, read))
        assertEquals(flash, flashBadgeRule(flash, read))
        // The DEX and GUIDE tables, as the Poller checks them.
        val rom = RomFileReader.load(RETAIL_ROM_DIR + ROM)!!
        assertTrue(pokedexMatchesRom(rom, NATIVE_ROYAL_SAPPHIRE.pokedex!!))
        assertTrue(guideTablesMatchRom(rom, NATIVE_ROYAL_SAPPHIRE.guideTables!!))
    }

    /**
     * Ruby / Sapphire never had item pictures: the game's own bag lists names and counts alone, and no config of
     * theirs carries an item icon table. Every item has to say so, because the screens that draw one fall back on a
     * null asset (the HUD's LAST BALL and its ball counts draw a ball, the bag panel turns into a list); while they
     * claimed an "items/<id>.png" nobody could decode, those came out blank.
     */
    @Test
    fun `its items own up to having no pictures`() {
        playing()
        activeNativeConfig = NATIVE_ROYAL_SAPPHIRE
        val (t, rom) = decodeRetail("royal_sapphire", NATIVE_ROYAL_SAPPHIRE, ROM)
        assumeTrue("no Royal Sapphire ROM on this machine", rom != null)
        assertTrue(t.items.isNotEmpty())
        assertNull(activeItemSpriteDir)
        assertTrue(buildSnapshotView(t).items.all { it.iconAsset == null })
        // The games that do have them keep them.
        activeNativeConfig = NATIVE_EMERALD_RETAIL
        assertEquals("items", activeItemSpriteDir)
        activeNativeConfig = NATIVE_SAPPHIRE
        assertNull(activeItemSpriteDir)   // retail Ruby / Sapphire are the same case
    }

    /**
     * No item icons, but the battle's twelve ball sprites (gBallSpriteSheets / gBallSpritePalettes) are in the ROM: the
     * HUD's ball counts and LAST BALL draw each kind from them (Gen3BallArt), not one red and white ball for all.
     */
    @Test
    fun `its balls come from the battle's ball sprites`() {
        val b = java.io.File(RETAIL_ROM_DIR + ROM).takeIf { it.isFile }?.readBytes()
        assumeTrue("no Royal Sapphire ROM on this machine", b != null)
        assertEquals(0x20A8D4, Gen3BallArt.findTable(b!!))
        val balls = Gen3BallArt.images(b)
        assertEquals((1..12).toSet(), balls.keys)
        balls.values.forEach {
            assertEquals(16, it.width); assertEquals(16, it.height)
            assertEquals(0, it.argb[0])   // the corner is see-through
        }
        // Twelve different pictures, not one ball twelve times.
        assertEquals(12, balls.values.map { it.argb.toList() }.toSet().size)
        // The POKE BALL's top half is red; the GREAT BALL's blue.
        fun reddest(img: RomArt.Image) = img.argb.filter { it != 0 }.maxOf { ((it shr 16) and 0xFF) - (it and 0xFF) }
        fun bluest(img: RomArt.Image) = img.argb.filter { it != 0 }.maxOf { (it and 0xFF) - ((it shr 16) and 0xFF) }
        assertTrue(reddest(balls[4]!!) > 100)
        assertTrue(bluest(balls[3]!!) > 60)

        playing()
        activeNativeConfig = NATIVE_ROYAL_SAPPHIRE
        assertEquals("balls3/2.png", Gen3BallArt.ballAsset(2))
        assertNull(Gen3BallArt.ballAsset(13))
        activeNativeConfig = NATIVE_EMERALD_RETAIL
        assertNull(Gen3BallArt.ballAsset(2))   // its own item icons win
    }

    private companion object {
        const val ROM = "Pokemon Royal Sapphire (v1.7).gba"
        const val MOVES_COUNT = 355
    }
}
