package com.pokedaisy.app.companion.kits

import com.pokedaisy.app.companion.data.BlazeBlack
import com.pokedaisy.app.companion.data.FixtureMemoryReader
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.JOURNEY_ROM_TEXT
import com.pokedaisy.app.companion.data.KitRegionMaps
import com.pokedaisy.app.companion.data.KitText
import com.pokedaisy.app.companion.data.NATIVE_ELITE_REDUX_V2_65_5_2B
import com.pokedaisy.app.companion.data.NATIVE_MARIOMON_V1_4_2
import com.pokedaisy.app.companion.data.POKEDEX_MARIOMON_V1_4_2
import com.pokedaisy.app.companion.data.RETAIL_ROM_DIR
import com.pokedaisy.app.companion.data.RomArt
import com.pokedaisy.app.companion.data.RomFileReader
import com.pokedaisy.app.companion.data.activeGame
import com.pokedaisy.app.companion.data.activeMapSecData
import com.pokedaisy.app.companion.data.activeMoveData
import com.pokedaisy.app.companion.data.activeSpeciesNames
import com.pokedaisy.app.companion.data.activeSpeciesTypeData
import com.pokedaisy.app.companion.data.eliteRedux265_5
import com.pokedaisy.app.companion.data.emeraldHack
import com.pokedaisy.app.companion.data.hackTextLightPlatinum
import com.pokedaisy.app.companion.data.itemNamesEliteRedux265_5
import com.pokedaisy.app.companion.data.kitOverlay
import com.pokedaisy.app.companion.data.mapSecDataEliteRedux
import com.pokedaisy.app.companion.data.mapSecDataLightPlatinum
import com.pokedaisy.app.companion.data.mapSecDataMariomonV13
import com.pokedaisy.app.companion.data.mariomonV13
import com.pokedaisy.app.companion.data.mariomonV14
import com.pokedaisy.app.companion.data.moveDataEliteRedux265_5
import com.pokedaisy.app.companion.data.moveDataMariomonV13
import com.pokedaisy.app.companion.data.readNativeTelemetry
import com.pokedaisy.app.companion.data.regionLayoutsLightPlatinum
import com.pokedaisy.app.companion.data.regionLayoutsMariomonV13
import com.pokedaisy.app.companion.data.resetNativeBagCache
import com.pokedaisy.app.companion.data.speciesName
import com.pokedaisy.app.companion.data.speciesNamesEliteRedux265_5
import com.pokedaisy.app.companion.data.speciesTypeDataMariomonV14
import okio.Path.Companion.toOkioPath
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * docs/game-kits/examples/ for 1.7.2's kit sections, each on a game the app reads by itself, so each must read what the
 * app's own support shows: [names] in a rebuilt hack's shapes (Elite Redux 2.65.5.2b's pointers, Journey's expansion
 * records) and over a kind with tables of its own (kitOverlay), an EvoLayout written out, [map] (Light Platinum's and
 * Super Mariomon's maps drawn from the ROM, pixel for pixel RomArt's) and a DS hack's [cart] ownTables (Blaze Black).
 * Each needs its ROM (skipped without it).
 */
class KitExamplesRomTest {
    private val previousGame = activeGame

    @After fun tearDown() {
        activeGame = previousGame
        kitOverlay = null
        emeraldHack = null
        eliteRedux265_5 = false
        mariomonV13 = false
        mariomonV14 = false
        KitRegionMaps.current = null
        RomArt.dirOverride = null
        BlazeBlack.kitCart = false
        GameKitRegistry.enabled = false
        GameKitRegistry.kits = emptyList()
    }

    private fun example(name: String): GameKit {
        val dir = listOf(File("../docs/game-kits/examples/$name"), File("docs/game-kits/examples/$name")).first { it.isDirectory }
        return GameKits.read(File(dir, "kit.toml").readText(), official = false)
    }

    private fun rom(file: String): RomFileReader {
        val r = RomFileReader.load(RETAIL_ROM_DIR + file)
        assumeTrue("$file not found", r != null)
        return r!!
    }

    /** The ids where [kit] doesn't say what [app] does (only [app]'s ids: the kit may know more). An apostrophe is one
     * character either way: the app's generated tables write ' or ’ as each generator did, the kit the ROM's own. */
    private fun <V> differ(app: Map<Int, V>, kit: Map<Int, V>, same: (V, V?) -> Boolean = { a, b -> a.plain() == b.plain() }): List<String> =
        app.filter { (id, v) -> !same(v, kit[id]) }.map { (id, v) -> "$id: app $v, kit ${kit[id]}" }

    private fun Any?.plain(): String = toString().replace('’', '\'')

    private fun assertSame(what: String, diffs: List<String>) = assertTrue("$what: ${diffs.size} differ: ${diffs.take(8)}", diffs.isEmpty())

    @Test
    fun eliteRedux() {
        val kit = example("elite-redux-2.65.5.2b")
        assertEquals(GameKind.ELITE_REDUX, kit.kind)
        // Its config is the built-in one but the bag's item list (2.65.4.1b's: a kit can't name 2.65.5.2b's yet).
        assertEquals(NATIVE_ELITE_REDUX_V2_65_5_2B.copy(itemFlagsBag = kit.config!!.itemFlagsBag), kit.config)
        val r = rom("Pokemon Elite Redux (2.65.5.2b).gba")
        val t = KitText.read(r, kit.names!!)
        assertSame("species", differ(speciesNamesEliteRedux265_5, t.species))
        assertSame("moves", differ(moveDataEliteRedux265_5, t.moves))
        assertSame("items", differ(itemNamesEliteRedux265_5, t.items))
        assertSame("places", differ(mapSecDataEliteRedux.mapValues { it.value.name }, t.mapSecs))
        // Over 2.65.4.1b's tables (the kind's own), the kit's names are 2.65.5.2b's.
        activeGame = GameKind.ELITE_REDUX
        eliteRedux265_5 = false
        kitOverlay = t
        assertSame("active species", differ(speciesNamesEliteRedux265_5, activeSpeciesNames))
        assertSame("active moves", differ(moveDataEliteRedux265_5, activeMoveData))
        // The save reads through it.
        val ram = runCatching { FixtureMemoryReader.load("elite_redux_v2655") }.getOrNull() ?: return
        resetNativeBagCache()
        assertTrue(readNativeTelemetry(r.withRam(ram), kit.config!!).party.isNotEmpty())
    }

    @Test
    fun journeysOwnNames() {
        val kit = example("journey-v1.0.3").matchable().first()
        assertEquals(GameKind.GEN3_EVOLVED, kit.kind)
        val r = rom("Pokemon Journey (v1.0.3).gba")
        val t = KitText.read(r, kit.names!!)
        val app = JOURNEY_ROM_TEXT.read(r, romSize = 32L shl 20)
        assertSame("species", differ(app.species, t.species))
        assertSame("types", differ(app.types, t.types))
        assertSame("moves", differ(app.moves, t.moves))
        assertSame("items", differ(app.items, t.items))
        assertSame("places", differ(app.mapSecs, t.mapSecs))
        // Over Generation 3 Evolved's tables, Journey's own: its curries are items Generation 3 Evolved doesn't name.
        activeGame = GameKind.GEN3_EVOLVED
        kitOverlay = t
        assertSame("active species", differ(app.species, activeSpeciesNames))
        val ram = runCatching { FixtureMemoryReader.load("journey") }.getOrNull() ?: return
        resetNativeBagCache()
        val tel = readNativeTelemetry(r.withRam(ram), kit.config!!)
        assertEquals(listOf("Bulbasaur", "Hoppip"), tel.party.map { speciesName(it.species) })
    }

    @Test
    fun superMariomonWithEverything() {
        val kit = example("super-mariomon-v1.4.2").matchable().first()
        val cfg = kit.config!!
        // The written-out evolution table is the built-in one; the rest of the config too, but for the Pokedex record
        // spelled over v1.5.1's (the same values).
        assertEquals(POKEDEX_MARIOMON_V1_4_2.evoLayout, cfg.pokedex!!.evoLayout)
        assertEquals(POKEDEX_MARIOMON_V1_4_2, cfg.pokedex)
        assertEquals(NATIVE_MARIOMON_V1_4_2.copy(pokedex = cfg.pokedex, guideTables = cfg.guideTables, missions = cfg.missions), cfg)
        assertEquals(NATIVE_MARIOMON_V1_4_2.guideTables, cfg.guideTables)
        assertEquals(NATIVE_MARIOMON_V1_4_2.missions, cfg.missions)
        val r = rom("Super Mariomon (v1.4.2).gba")
        val t = KitText.read(r, kit.names!!, kit.map)
        // Its moves are v1.3's, its types v1.5's with five of its own: the ROM's, both.
        assertSame("moves", differ(moveDataMariomonV13.filterKeys { it < 833 }, t.moves))
        assertSame("types", differ(speciesTypeDataMariomonV14.filterKeys { it < 1402 }, t.types))
        assertSame("places", differ(mapSecDataMariomonV13.mapValues { it.value.name.lowercase() }, t.mapSecs.mapValues { it.value.lowercase() }))
        // Its map: RomArt's picture of it, pixel for pixel, and its own cursor grid.
        val dir = Files.createTempDirectory("kit-map").toFile()
        RomArt.dirOverride = dir.toOkioPath()
        val built = KitRegionMaps.build(r, kit.map!!, "test")
        assertNotNull(built)
        RomArt.extractTo(File(RETAIL_ROM_DIR + "Super Mariomon (v1.4.2).gba").readBytes(), dir.toOkioPath())
        assertTrue(File(dir, "regionmap/${built!!.image}.png").readBytes().contentEquals(File(dir, "regionmap/mariomon.png").readBytes()))
        assertTrue(built.layout.layers[0].contentEquals(regionLayoutsMariomonV13[0].layers[0]))
        // The boxes: every place the built-in map draws a box for, the same box.
        val boxed = mapSecDataMariomonV13.filterValues { it.region == 0 && it.w > 0 }
        assertSame("boxes", differ(boxed, t.mapSecBoxes) { a, b -> b != null && a.copy(name = b.name) == b })
        // Over v1.5.1's tables (the base config's), the active ones are v1.4.2's.
        activeGame = GameKind.MARIOMON
        kitOverlay = t
        assertSame("active types", differ(speciesTypeDataMariomonV14.filterKeys { it < 1402 }, activeSpeciesTypeData))
        assertEquals("Trainer Tower".lowercase(), activeMapSecData[167]?.name?.lowercase())
    }

    @Test
    fun lightPlatinumsNamesAndMap() {
        val kit = example("light-platinum")
        assertEquals(GameKind.EMERALD, kit.kind)
        val r = rom("Pokemon Light Platinum (Light Platinum+).gba")
        val t = KitText.read(r, kit.names!!, kit.map)
        val app = hackTextLightPlatinum
        assertSame("species", differ(app.species, t.species))
        assertSame("moves", differ(app.moves, t.moves))
        assertSame("items", differ(app.items, t.items))
        assertSame("places", differ(app.mapSecs, t.mapSecs))
        assertSame("types", differ(app.types, t.types))
        assertSame("boxes", differ(mapSecDataLightPlatinum, t.mapSecBoxes))
        val dir = Files.createTempDirectory("kit-map").toFile()
        RomArt.dirOverride = dir.toOkioPath()
        val built = KitRegionMaps.build(r, kit.map!!, "test")!!
        RomArt.extractTo(File(RETAIL_ROM_DIR + "Pokemon Light Platinum (Light Platinum+).gba").readBytes(), dir.toOkioPath())
        assertTrue(File(dir, "regionmap/${built.image}.png").readBytes().contentEquals(File(dir, "regionmap/light_platinum.png").readBytes()))
        assertTrue(built.layout.layers[0].contentEquals(regionLayoutsLightPlatinum[0].layers[0]))
    }

    @Test
    fun blazeBlacksCarts() {
        val kit = example("blaze-black-volt-white-v3.1")
        assertTrue(kit.ownTables)
        assertEquals(4, kit.builds.size)
        GameKitRegistry.enabled = true
        GameKitRegistry.kits = listOf(kit)
        assertEquals("blaze-black-full", GameKitRegistry.forRom(null, "9884ae94", 209715200L, "IRBO", 0)?.buildName)
        val vw = GameKitRegistry.forRom(null, "95b377b9", 268435456L, "IRAO", 0)
        assertEquals(GameKind.WHITE, vw?.kind)
        assertTrue(vw!!.ownTables)
        // A hack of Black on retail's own header (no "KX" maker code): read with its own tables only while a kit says so.
        val header = ByteArray(0x200).also {
            "IRBO".toByteArray().copyInto(it, 0x0C)
            "01".toByteArray().copyInto(it, 0x10)
        }
        val read: (Long, Int) -> ByteArray? = { off, len -> header.copyOfRange(off.toInt(), off.toInt() + len) }
        BlazeBlack.kitCart = false
        assertFalse(BlazeBlack.ownTables(read))
        BlazeBlack.kitCart = true
        assertTrue(BlazeBlack.ownTables(read))
    }

    @Test
    fun whatTheNewSectionsRefuse() {
        fun refused(text: String, why: String) = try {
            GameKits.read(text, official = false)
            throw AssertionError("taken:\n$text")
        } catch (e: KitError) {
            assertTrue("$why: ${e.message}", e.message.orEmpty().contains(why))
        }
        val gba = "format = 1\n[kit]\nid = 'test.x'\nname = 'X'\nauthor = 'T'\nversion = 1\n[game]\ntitle = 'X'\nengine = 'emerald'\n" +
            "sha1 = '0123456789012345678901234567890123456789'\n[config]\nbase = 'emerald'\n"
        refused(gba + "[names]\nmapSections = 0x08000000", "mapSectionCount")
        refused(gba + "[names]\nitems = 0x08000000\nitemCount = 10\nitemStride = 16\nitemNameAt = 12", "past the record")
        refused(gba + "[names]\ntypeNames = [[18, 'Sound']]", "Sound")
        refused(gba + "[map]\nstyle = 'emerald'\ntiles = 0x08000000\ntilemap = 0x08000000\npalette = 0x08000000\ngrid = 0x08000000",
            "mapSections")
        refused(gba + "[names]\nmapSections = 0x08000000\nmapSectionCount = 4\n[map]\nstyle = 'kalos'", "'emerald' or 'firered'")
        refused(gba + "[map]\nstyle = 'firered'", "`map.tiles` is needed")
        refused(gba.replace("base = 'emerald'", "base = 'emerald'\n[config.pokedex]\nbase = 'POKEDEX_EMERALD'\nevoLayout = { scheme = 'NOPE' }"), "NOPE")
        val ds = "format = 1\n[kit]\nid = 'test.x'\nname = 'X'\nauthor = 'T'\nversion = 1\n[game]\ntitle = 'X'\nengine = 'black2'\n" +
            "code = 'IREO'\nrevision = 0\ncrc32 = '0123abcd'\n[cart]\nownTables = true\n"
        refused(ds, "hack of Black or White")
    }
}
