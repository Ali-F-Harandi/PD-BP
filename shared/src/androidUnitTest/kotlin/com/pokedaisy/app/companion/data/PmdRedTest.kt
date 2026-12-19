package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Red Rescue Team's reader over the headless new game (Machop "Daisy", partner Charmander, Team "Pokémon"): `pmd_red`
 * is the save booted into the team base, `pmd_red_dungeon` Tiny Woods B2F mid-floor (both READMEs say how).
 */
class PmdRedTest {
    private var before = GameKind.FIRERED

    @Before fun setUp() { before = activeGame; activeGame = GameKind.PMD_RED }
    @After fun tearDown() { activeGame = before; PmdRed.europe = false }

    @Test fun townTeamToolboxAndTeamInfo() {
        val t = readPmdRedTelemetry(FixtureMemoryReader.load("pmd_red"))
        val pmd = t.pmd!!
        assertEquals(listOf("Daisy", "Charmander"), t.party.map { it.nickname })
        assertEquals(listOf("Machop", "Charmander"), t.party.map { speciesName(it.species) })
        assertEquals(listOf(6, 6), t.party.map { it.level })
        assertEquals(listOf("Low Kick", "Leer"), t.party[0].moves.filter { it != 0 }.map { lookupMove(it).name })
        assertEquals(listOf("Growl", "Scratch"), t.party[1].moves.filter { it != 0 }.map { lookupMove(it).name })
        assertEquals(listOf("Oran Berry", "Pecha Berry", "Rawst Berry"), t.items.map { itemName(it.itemId) })
        assertEquals(0L, t.money)
        assertEquals("Pokémon", pmd.teamName)
        assertTrue(!pmd.inDungeon)
        assertNull(t.mapSecName)
        // Play time 0:08:xx, as the save's own CONTINUE screen says (0:08:27 when it was written).
        assertEquals(8, (t.frameCounter / 3600).toInt())
    }

    @Test fun theEuropeanCartAtItsOwnAddresses() {
        // A new game on the European cart, Tiny Woods B1F: the US records at the European globals.
        PmdRed.europe = true
        val t = readPmdRedTelemetry(FixtureMemoryReader.load("pmd_red_eu_dungeon"))
        val pmd = t.pmd!!
        assertEquals(listOf("Daisy", "Charmander"), t.party.map { it.nickname })
        assertEquals(listOf("Bulbasaur", "Charmander"), t.party.map { speciesName(it.species) })
        assertEquals(listOf(5, 5), t.party.map { it.level })
        assertEquals("Tiny Woods B1F", t.mapSecName)
        assertEquals("Pokémon", pmd.teamName)
        // Pelipper's board, filled by the new game: find an item in Tiny Woods B2F for money, a friend's rescue at the end.
        assertEquals(5, pmd.board.size)
        assertEquals(PmdJobKind.FIND_ITEM, pmd.board[0].kind)
        assertEquals("Oran Berry", itemNamesPmdRed[pmd.board[0].item])
        assertEquals("Tiny Woods B2F", pmdFloorName(pmd.board[0].dungeonId, pmd.board[0].floor))
        assertEquals(PmdReward.MONEY, pmd.board[0].reward)
        assertEquals(PmdJobKind.RESCUE_TARGET, pmd.board[4].kind)
        assertEquals("Wurmple", speciesName(pmd.board[4].target))
        assertEquals(emptyList<PmdJob>(), pmd.jobs)
        // The US addresses read nothing there.
        PmdRed.europe = false
        assertTrue(readPmdRedTelemetry(FixtureMemoryReader.load("pmd_red_eu_dungeon")).party.isEmpty())
    }

    @Test fun floorsReadAsTheGameWritesThem() {
        // Tiny Woods goes down, Mt. Steel up (gDungeons' stairDirectionUp).
        assertEquals("Tiny Woods B2F", pmdFloorName(0, 2))
        assertEquals("Mt. Steel 3F", pmdFloorName(2, 3))
    }

    @Test fun pelippersBoardAndTheJobList() {
        val pmd = readPmdRedTelemetry(FixtureMemoryReader.load("pmd_red")).pmd!!
        // Nothing taken yet; five jobs on the board, the game's own (the save's next day).
        assertEquals(emptyList<PmdJob>(), pmd.jobs)
        assertEquals(5, pmd.board.size)
        val first = pmd.board[0]
        assertEquals(PmdJobKind.RESCUE_CLIENT, first.kind)
        assertEquals("Wurmple", speciesName(first.client))
        assertEquals("Tiny Woods", dungeonNamesPmdRed[first.dungeonId])
        assertEquals(2, first.floor)
        // Money + ??: its item stays the game's surprise.
        assertEquals(PmdReward.MONEY_EXTRA, first.reward)
        assertEquals(0, first.rewardItem)
        val sunkern = pmd.board[3]
        assertEquals("Sunkern", speciesName(sunkern.client))
        assertEquals("Thunderwave Cave", dungeonNamesPmdRed[sunkern.dungeonId])
        assertEquals(4, sunkern.floor)
        assertEquals(PmdReward.ITEM_EXTRA, sunkern.reward)
        assertEquals("Gravelerock", itemNamesPmdRed[sunkern.rewardItem])
    }

    @Test fun dungeonFloorExplorersAndStairs() {
        val t = readPmdRedTelemetry(FixtureMemoryReader.load("pmd_red_dungeon"))
        val pmd = t.pmd!!
        assertTrue(pmd.inDungeon)
        assertEquals("Tiny Woods B2F", t.mapSecName)
        assertEquals(listOf("Daisy", "Charmander"), t.party.map { it.nickname })
        assertEquals(listOf("Machop", "Charmander"), t.party.map { speciesName(it.species) })
        // The floor's HP bar: 13/30 for the leader (the screenshot in the README).
        assertEquals(13 to 30, t.party[0].hp to t.party[0].maxHp)
        assertEquals(3 to 3, pmd.stairs)
        assertEquals(2, pmd.bellies.size)
        assertTrue(pmd.bellies.all { (now, max) -> max == 100 && now in 1..100 })
    }

    @Test fun typesAreGen3s() {
        assertEquals(SpeciesTypes(1, 1), speciesTypeDataPmdRed[66])   // Machop: Fighting
        assertEquals(SpeciesTypes(10, 10), speciesTypeDataPmdRed[4])  // Charmander: Fire
        assertEquals(66, nationalDexPmdRed[66])
        assertEquals(255, nationalDexPmdRed[280])                     // Torchic: the game's 280, Dex No. 255
    }
}

/** Red Rescue Team's portraits rebuilt from the cart ([PmdArt]); skipped without the ROM. */
class PmdArtTest {
    private val rom = java.io.File(RETAIL_ROM_DIR, "Pokemon Mystery Dungeon - Red Rescue Team (USA, Australia).gba")

    @Test fun portraitsFromTheCart() {
        org.junit.Assume.assumeTrue("no Red Rescue Team ROM in $RETAIL_ROM_DIR", rom.isFile)
        val faces = PmdArt.portraits(rom.readBytes())
        // The story's 73 faces: the starters, the town's people, the bosses.
        assertEquals(73, faces.size)
        for (species in listOf(1, 4, 25, 66, 280)) {
            val img = faces.getValue(species)
            assertEquals(PmdArt.PORTRAIT_SIZE, img.width)
            // A real face: many colours, and no see-through corner (portraits are square pictures).
            assertTrue(img.argb.toSet().size >= 8)
            assertTrue(img.argb.all { (it ushr 24) == 0xFF })
        }
    }

    @Test fun atDecompressesWhatItSays() {
        org.junit.Assume.assumeTrue("no Red Rescue Team ROM in $RETAIL_ROM_DIR", rom.isFile)
        val bytes = rom.readBytes()
        val archive = PmdArt.monsterArchive(bytes)!!
        // Charmander's face: AT4PX, 800 bytes (25 tiles of 32).
        val siro = archive.getValue("kao004")
        val table = (bytes[siro + 4].toInt() and 0xFF) or ((bytes[siro + 5].toInt() and 0xFF) shl 8) or
            ((bytes[siro + 6].toInt() and 0xFF) shl 16) or ((bytes[siro + 7].toInt() and 0xFF) shl 24)
        val gfxPtr = (table - 0x08000000) + 4
        val gfx = ((bytes[gfxPtr].toInt() and 0xFF) or ((bytes[gfxPtr + 1].toInt() and 0xFF) shl 8) or
            ((bytes[gfxPtr + 2].toInt() and 0xFF) shl 16) or ((bytes[gfxPtr + 3].toInt() and 0xFF) shl 24)) - 0x08000000
        assertEquals(800, PmdArt.decompressAt(bytes, gfx)!!.size)
    }
}
