package com.pokedaisy.app.companion.kits

import com.pokedaisy.app.companion.data.FixtureMemoryReader
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.KitText
import com.pokedaisy.app.companion.data.POCKET_ITEMS
import com.pokedaisy.app.companion.data.POCKET_POKE_BALLS
import com.pokedaisy.app.companion.data.PokedexSource
import com.pokedaisy.app.companion.data.RETAIL_ROM_DIR
import com.pokedaisy.app.companion.data.RomFileReader
import com.pokedaisy.app.companion.data.activeGame
import com.pokedaisy.app.companion.data.emeraldHack
import com.pokedaisy.app.companion.data.itemName
import com.pokedaisy.app.companion.data.lookupMove
import com.pokedaisy.app.companion.data.readNativeTelemetry
import com.pokedaisy.app.companion.data.resetNativeBagCache
import com.pokedaisy.app.companion.data.speciesName
import com.pokedaisy.app.companion.data.activeSpeciesTypeData
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * The official Hyper Emerald kit (kits/official/hyper-emerald/kit.toml) on the `hyper_emerald` fixture: a new game
 * played headless in Lost Artifacts v5.7 bugfix 2, given PIKACHU Lv10, RIOLU Lv12 (holding a POTION) and KELDEO Lv20, 10
 * POKE BALLs and 5 POTIONs (its README). RIOLU and KELDEO are species Emerald doesn't have: their names, types and the
 * moves they know come from the kit's [names], read from the ROM.
 */
class HyperEmeraldKitTest {
    private val kitFile = listOf(File("../kits/official/hyper-emerald/kit.toml"), File("kits/official/hyper-emerald/kit.toml")).first { it.isFile }

    @After fun tearDown() {
        emeraldHack = null
    }

    @Test
    fun theKitReadsWithItsBuilds() {
        val kit = GameKits.read(kitFile.readText(), official = true)
        assertEquals(listOf("original", "bugfix-2", "en-qol", "en-qol-2"), kit.matchable().map { it.buildName })
        GameKitRegistry.enabled = true
        GameKitRegistry.kits = listOf(kit)
        try {
            val m = GameKitRegistry.forRom("f785bed9d9e82e8da13ea4a5ad747e3ea4ec7ba9", null, 33554432, "BPEE")
            assertEquals("bugfix-2", m?.buildName)
            // The first 5.7 release: bugfix 2's tables and RAM.
            val first = GameKitRegistry.forRom("f82238b71fe9ee27fd40dda727057b59d3b6578e", null, 33554432, "BPEE")
            assertEquals("original", first?.buildName)
            assertEquals(m?.names?.species, first?.names?.species)
            assertEquals(m?.config?.monIconTable, first?.config?.monIconTable)
            assertEquals("en-qol", GameKitRegistry.forRom(null, "e86b3224", 33554432, "BPEE")?.buildName)
            val v2 = GameKitRegistry.forRom("fb949e029125f05960bbf14cd244165f56830d6a", null, 33554432, "BPEE")
            assertEquals("en-qol-2", v2?.buildName)
            // v2.0 moved its tables: its own species names, the kit's items.
            assertEquals(0x09AD6580L, v2?.names?.species)
            assertEquals(0x09AD4A00L, v2?.config?.monIconTable)
            assertEquals(0x08FCBFF4L, v2?.config?.itemIconTable)
            assertEquals(null, GameKitRegistry.forRom("8decf0571ba3f17d31c76168346e240a14e248ce", null, 33554432, "BPEE"))
            assertEquals(GameKind.EMERALD, m?.kind)
            assertTrue(m?.names != null)
        } finally {
            GameKitRegistry.enabled = false
            GameKitRegistry.kits = emptyList()
        }
    }

    @Test
    fun theSavesPartyAndBagReadThroughTheKit() {
        val rom = RomFileReader.load(RETAIL_ROM_DIR + "Pokemon Hyper Emerald Lost Artifacts (v5.7) (Bugfix 2).gba")
        assumeTrue("Hyper Emerald ROM not found", rom != null)
        val ram = runCatching { FixtureMemoryReader.load("hyper_emerald") }.getOrNull()
        assumeTrue("hyper_emerald fixture not found", ram != null)
        val kit = GameKits.read(kitFile.readText(), official = true).matchable().first { it.buildName == "bugfix-2" }
        val reader = rom!!.withRam(ram!!)
        activeGame = GameKind.EMERALD
        PokedexSource.reader = reader
        emeraldHack = KitText.read(reader, kit.names!!)
        resetNativeBagCache()
        val t = readNativeTelemetry(reader, kit.config!!)
        assertEquals(listOf("Pikachu" to 10, "Riolu" to 12, "Keldeo" to 20), t.party.map { speciesName(it.species) to it.level })
        assertEquals(listOf(25, 500, 700), t.party.map { it.species })
        // RIOLU is FIGHTING, KELDEO WATER / FIGHTING (the app's type ids: FIGHTING 1, WATER 11).
        assertEquals(1, activeSpeciesTypeData.getValue(500).type1)
        assertEquals(11 to 1, activeSpeciesTypeData.getValue(700).let { it.type1 to it.type2 })
        assertEquals(13, t.party[1].heldItem)
        // Their moves' names are the hack's: every one known (none blank).
        assertTrue(t.party.flatMap { it.moves.toList() }.filter { it != 0 }.all { lookupMove(it).name.isNotBlank() })
        val bag = t.items.associate { itemName(it.itemId) to (it.quantity to it.pocket) }
        assertEquals(10 to POCKET_POKE_BALLS, bag["Poké Ball"] ?: bag["Poke Ball"])
        assertEquals(5 to POCKET_ITEMS, bag["Potion"])
    }

    /** The signed package publish_kits.py staged (build/kits/v1/, on the owner's machine): official with the app's keys. */
    @Test
    fun theSignedPackageIsOfficial() {
        val f = listOf(File("../build/kits/v1/official.hyper-emerald-1.pdkit"), File("build/kits/v1/official.hyper-emerald-1.pdkit"))
            .firstOrNull { it.isFile }
        assumeTrue("not staged (python3 scripts/publish_kits.py)", f != null)
        val files = java.util.zip.ZipInputStream(f!!.inputStream()).use { z ->
            generateSequence { z.nextEntry }.associate { it.name to z.readBytes() }
        }
        val kit = KitPackage.read(files, "1.7.0")
        assertTrue(kit.official)
        assertEquals(listOf("bugfix-2", "en-qol", "en-qol-2"), kit.matchable().map { it.buildName })
    }

    /** The first 5.7 release's names, read from its own ROM through its build (no save of its own: bugfix 2's RAM, word for word). */
    @Test
    fun theOriginalBuildsNamesReadFromItsRom() {
        val rom = RomFileReader.load(RETAIL_ROM_DIR + "Pokemon Hyper Emerald Lost Artifacts (v5.7).gba")
        assumeTrue("Hyper Emerald v5.7 ROM not found", rom != null)
        val kit = GameKits.read(kitFile.readText(), official = true).matchable().first { it.buildName == "original" }
        activeGame = GameKind.EMERALD
        emeraldHack = KitText.read(rom!!, kit.names!!)
        assertEquals(listOf("Pikachu", "Riolu", "Keldeo"), listOf(25, 500, 700).map { speciesName(it) })
        assertEquals(1, activeSpeciesTypeData.getValue(500).type1)                                // RIOLU FIGHTING
        assertEquals(11 to 1, activeSpeciesTypeData.getValue(700).let { it.type1 to it.type2 })   // KELDEO WATER / FIGHTING
        assertEquals("Pound" to 40, lookupMove(1).let { it.name to it.power })
        assertEquals("Potion", itemName(13))
    }

    /** EN+QoL v2.0's tables, read from its ROM through its build (no save of its own: its RAM is bugfix 2's, word for word). */
    @Test
    fun theV2BuildsNamesAndTablesReadFromItsRom() {
        val rom = RomFileReader.load(RETAIL_ROM_DIR + "Pokemon Hyper Emerald Lost Artifacts (v5.7) (EN+QoL v2.0).gba")
        assumeTrue("Hyper Emerald EN+QoL v2.0 ROM not found", rom != null)
        val kit = GameKits.read(kitFile.readText(), official = true).matchable().first { it.buildName == "en-qol-2" }
        activeGame = GameKind.EMERALD
        emeraldHack = KitText.read(rom!!, kit.names!!)
        assertEquals(listOf("Pikachu", "Riolu", "Keldeo", "Great Tusk"), listOf(25, 500, 700, 1200).map { speciesName(it) })
        assertEquals(11 to 1, activeSpeciesTypeData.getValue(700).let { it.type1 to it.type2 })   // KELDEO WATER / FIGHTING
        assertEquals("Pound" to 40, lookupMove(1).let { it.name to it.power })
        assertEquals("Stored Power", lookupMove(500).name)
        assertEquals("Potion", itemName(13))
    }
}
