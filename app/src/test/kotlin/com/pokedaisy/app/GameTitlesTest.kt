package com.pokedaisy.app

import com.pokedaisy.app.companion.data.RETAIL_PORTS
import com.pokedaisy.app.companion.data.RETAIL_PORT_TITLES
import com.pokedaisy.app.companion.data.RomCategory
import com.pokedaisy.app.companion.data.TelemetrySampler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import com.pokedaisy.app.companion.data.RomRandomizer as Rnd
import java.io.File

class GameTitlesTest {
    @Test
    fun `a randomized game shows the seed its file is named with`() {
        assertEquals("874812", GameTitleCatalog.seedIn("Pokemon FireRed Randomized (seed 874812)"))
        assertEquals("42", GameTitleCatalog.seedIn("FireRed randomized Seed_42"))
        assertEquals(null, GameTitleCatalog.seedIn("Pokemon FireRed Randomized"))
        assertEquals("Pokémon FireRed (Randomized, seed 874812)", GameTitleCatalog.shown("Pokémon FireRed (Randomized)", "874812"))
        assertEquals("Pokémon FireRed (Randomized)", GameTitleCatalog.shown("Pokémon FireRed (Randomized)", null))
        // Not randomized: the seed-looking part of a file name is never added.
        assertEquals("Pokémon FireRed", GameTitleCatalog.shown("Pokémon FireRed", "874812"))
    }

    /** A DS game whose header couldn't be read was kept as a GBA one for good (PD-S4KNJR). */
    @Test
    fun `a DS file that can't be read is a DS game still`() {
        val cut = File.createTempFile("cut", ".nds").apply { writeBytes(ByteArray(64)); deleteOnExit() }
        assertFalse(RomIdentity.headerReadable(cut))
        assertTrue(RomIdentity.isNds(cut))
        assertEquals(RomCategory.NDS, GameTitles.platformOf(cut) { null })
        val gone = File(cut.parentFile, "not-here-${System.nanoTime()}.nds")
        assertTrue(RomIdentity.isNds(gone))
        // One read whole goes by its header, whatever its name.
        val gba = File.createTempFile("gba", ".nds").apply { writeBytes(ByteArray(0x400)); deleteOnExit() }
        assertTrue(RomIdentity.headerReadable(gba))
        assertFalse(RomIdentity.isNds(gba))
        assertFalse(RomIdentity.isNds(File.createTempFile("cut", ".gba").apply { writeBytes(ByteArray(64)); deleteOnExit() }))
        // The answers kept before are asked again.
        assertTrue(GameTitles.misread("/roms/White.nds", RomCategory.GBA))
        assertFalse(GameTitles.misread("/roms/White.nds", RomCategory.NDS))
        assertFalse(GameTitles.misread("/roms/Emerald.gba", RomCategory.GBA))
    }

    /** What RANDOMIZE makes from a GBA cart is named and supported as that game (every setting on: CHAOS and the rest). */
    @Test
    fun `a randomized GBA cart is named and supported as its game`() {
        val dir = File(com.pokedaisy.app.companion.data.RETAIL_ROM_DIR)
        val cases = listOf(
            "Pokemon - FireRed Version (USA, Europe) (Rev 1).gba", "Pokemon - LeafGreen Version (USA, Europe) (Rev 1).gba",
            "Pokemon - Ruby Version (USA, Europe) (Rev 2).gba", "Pokemon - Emerald Version (USA, Europe).gba",
        ).filter { File(dir, it).isFile }
        assumeTrue("no GBA carts here", cases.isNotEmpty())
        val all = Rnd.Options(
            Rnd.Starters.RANDOM, Rnd.Wild.RANDOM, true, similarStrength = false, noLegendaries = false, fieldItems = true,
            trainerItems = true, baseStats = true, learnsets = true, levelScale = 25, gifts = true, evolutions = true, abilities = true,
            bossTypes = Rnd.BossTypes.RANDOM, rivalStarter = true, easyEvolutions = true, wildItems = true, tmMoves = true, tmLearners = true,
            toughTrainers = true,
        )
        for (name in cases) {
            val made = Rnd.randomize(File(dir, name).readBytes(), all, 11L)!!
            val f = File.createTempFile("randomized", ".gba").apply { writeBytes(made); deleteOnExit() }
            assertTrue(name, GameTitles.randomizedTitle(f, RomIdentity.gameCode(f))?.endsWith("(Randomized)") == true)
            assertTrue(name, CompanionSupport.isSupported(f))
        }
    }

    /** A RANDOMIZE'd Game Boy cart is its console's kind (it was GBA, so the library drew the GBA picture on a Red). */
    @Test
    fun `a randomized Game Boy cart is a Game Boy game`() {
        val dir = File(com.pokedaisy.app.companion.data.RETAIL_ROM_DIR).parentFile
        val cases = listOf(
            "gbc/Pokemon - Red Version (USA, Europe) (SGB Enhanced).gb" to RomCategory.GB,
            "gbc/Pokemon - Crystal Version (USA, Europe) (Rev 1).gbc" to RomCategory.GBC,
        ).filter { File(dir, it.first).isFile }
        assumeTrue("no Game Boy carts here", cases.isNotEmpty())
        for ((name, kind) in cases) {
            val rom = File(dir, name).readBytes()
            val made = com.pokedaisy.app.companion.data.GbRandomizer.randomize(rom, com.pokedaisy.app.companion.data.RomRandomizer.Options(), 3L)!!
            val f = File.createTempFile("randomized", "." + name.substringAfterLast('.')).apply { writeBytes(made); deleteOnExit() }
            assertEquals(name, kind, GameTitles.categoryOf(f, com.pokedaisy.app.companion.data.GbRandomizer.sha1(made), hashed = true, randomized = true))
            // Named and supported as the game it came from, not left to NOT SUPPORTED.
            assertTrue(name, GameTitles.randomizedTitle(f, null)?.endsWith("(Randomized)") == true)
            assertTrue(name, CompanionSupport.isSupported(f))
        }
    }

    /** A collection's copy (saving patched, its own title screen) is the original still; a hack on the same game isn't. */
    @Test
    fun `a repacked original is no hack, and a hack is`() {
        val dir = File(com.pokedaisy.app.companion.data.RETAIL_ROM_DIR)
        val retail = listOf(
            "Pokemon - Ruby Version (USA, Europe) (Rev 2).gba", "Pokemon - LeafGreen Version (USA, Europe) (Rev 1).gba",
            "Pokemon - Emerald Version (USA, Europe).gba", "Pokemon Mystery Dungeon - Red Rescue Team (USA, Australia).gba",
        ).map { File(dir, it) }.filter { it.isFile }
        assumeTrue("no GBA carts here", retail.isNotEmpty())
        fun kind(f: File) = GameTitles.categoryOf(f, com.pokedaisy.app.companion.data.GbRandomizer.sha1(f.readBytes()), hashed = true, randomized = false)
        for (rom in retail) {
            val bytes = rom.readBytes()
            for (i in 0x200 until 0x240) bytes[i] = 0   // a byte of the code changed: no hash knows it
            val f = File.createTempFile("repacked", ".gba").apply { writeBytes(bytes); deleteOnExit() }
            assertEquals(rom.name, RomCategory.GBA, kind(f))
        }
        val hacks = dir.listFiles().orEmpty().filter { it.name.startsWith("Pokemon ") && !it.name.startsWith("Pokemon - ") && it.extension == "gba" &&
            "Mystery Dungeon" !in it.name && !GameTitleCatalog.isRetail(com.pokedaisy.app.companion.data.GbRandomizer.sha1(it.readBytes())) }
        for (f in hacks) assertFalse(f.name, com.pokedaisy.app.companion.data.RetailCopies.matches(RomIdentity.gameCode(f), RomIdentity.revision(f)) { at, n -> RomArchive.readAt(f, at, n) })
    }

    @Test
    fun `only a main game's cart can be a Game Boy hack`() {
        val main = com.pokedaisy.app.companion.data.RetailCopies::isGameBoyMainGame
        for (t in listOf("POKEMON RED", "POKEMON YEL", "POKEMON_GLD", "PM_CRYSTAL")) assertTrue(t, main(t))
        for (t in listOf("POKEPINBALL", "POKEMONPC\u0000", "POKECARD\u0000", "TETRIS")) assertFalse(t, main(t))
    }

    @Test
    fun `every hack the companion supports has a name`() {
        val missing = TelemetrySampler.SUPPORTED_HACK_SHA1S - GameTitles.BY_SHA1.keys
        assertTrue("no title for $missing", missing.isEmpty())
    }

    /** scripts/port_retail.py's ROMs are named by their hashes too (RETAIL_PORT_TITLES, generated with them). */
    @Test
    fun `every ported ROM has a name`() {
        assertEquals(RETAIL_PORTS.size, RETAIL_PORT_TITLES.size)
        assertTrue(GameTitles.BY_SHA1.keys.containsAll(RETAIL_PORT_TITLES.keys))
        assertEquals("Pokémon Feuerrote Edition", GameTitles.BY_SHA1["18a3758ceeef2c77b315144be2c3910d6f1f69fe"])
    }

    @Test
    fun `tidy drops dump tags and numbering`() {
        assertEquals("Pokemon - FireRed Version", GameTitles.tidy("Pokemon - FireRed Version (USA, Europe) (Rev 1)"))
        assertEquals("Pokemon Emerald Imperium", GameTitles.tidy("Pokemon Emerald Imperium (World) (v1.3.1)"))
        assertEquals("Pokemon Radical Red", GameTitles.tidy("1636 - Pokemon Radical Red"))
        assertEquals("Pokemon Fire Red", GameTitles.tidy("Pokemon_Fire_Red [!]"))
        assertEquals("FireRed Hack", GameTitles.tidy("FireRed Hack"))
        assertEquals("firered-hack", GameTitles.tidy("firered-hack"))
        // Nothing left: the name as it was.
        assertEquals("(Rev 1)", GameTitles.tidy("(Rev 1)"))
    }

    /** The library's GB / GBC views (GitHub #237, #271): Polished Crystal's, Gold's and Silver's headers say dual-mode
     * (0x80), but they're Color games; Yellow says the same and stays GB, Crystal says Color-only (0xC0), Red none.
     * Skips without the ROMs. */
    @Test
    fun `Polished Crystal and Gold are GBC games, Yellow a GB one`() {
        val dir = File(File(com.pokedaisy.app.companion.data.RETAIL_ROM_DIR).parentFile, "gbc")
        fun platform(name: String): RomCategory {
            val rom = File(dir, name)
            assumeTrue("no $rom", rom.isFile)
            return GameTitles.platformOf(rom) { RomIdentity.sha1(rom) }
        }
        assertEquals(RomCategory.GBC, platform("Pokemon Polished Crystal (v3.2.3).gbc"))
        assertEquals(RomCategory.GBC, platform("Pokemon Polished Crystal (v3.2.3) (Faithful).gbc"))
        assertEquals(RomCategory.GBC, platform("Pokemon - Crystal Version (USA, Europe) (Rev 1).gbc"))
        assertEquals(RomCategory.GB, platform("Pokemon - Yellow Version - Special Pikachu Edition (USA, Europe) (CGB+SGB Enhanced).gb"))
        assertEquals(RomCategory.GBC, platform("Pokemon - Gold Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc"))
        assertEquals(RomCategory.GBC, platform("Pokemon - Silver Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc"))
        assertEquals(RomCategory.GB, platform("Pokemon - Gelbe Edition - Special Pikachu Edition (Germany) (GBC,SGB Enhanced).gb"))
        assertEquals(RomCategory.GB, platform("Pokemon - Red Version (USA, Europe) (SGB Enhanced).gb"))
    }
}
