package com.pokedaisy.app.companion.kits

import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.KitRegionMaps
import com.pokedaisy.app.companion.data.MemoryReader
import com.pokedaisy.app.companion.data.RETAIL_ROM_DIR
import com.pokedaisy.app.companion.data.RomArt
import com.pokedaisy.app.companion.data.RomRegionMap
import com.pokedaisy.app.companion.data.activeGame
import com.pokedaisy.app.companion.data.activeRegionMap
import com.pokedaisy.app.companion.data.lookupLocation
import okio.Path.Companion.toOkioPath
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** A kit's FireRed-style region map ([KitScreensMap], since 1.7.2), on games whose code isn't FireRed 1.0's. */
class KitScreensMapTest {
    private val head = "format = 1\n[kit]\nid = 'a.map'\nname = 'M'\nauthor = 'Me'\nversion = 1\n[game]\ntitle = 'T'\nengine = 'firered'\ncrc32 = '00000001'\n" +
        "[config]\nbase = 'firered_rev0_retail'\n"

    // scripts/kit_map.py's own output for English FireRed rev 1 and LeafGreen rev 0.
    private val rev1 = """
        [map]
        style = 'firered'
        tiles = 0x083ef68c
        palette = 0x083ef34c
        tilemaps = [0x083f090c, 0x083f0b6c, 0x083f0c7c, 0x083f0d60]
        names = 0x083f1d1c
        corners = 0x083f1ed0
        boxes = 0x083f21e8
        grids = [0x083f2500, 0x083f2794, 0x083f2a28, 0x083f2cbc]
        regions = 0x083f1b14
        regionsStart = 0x8f
    """.trimIndent()

    private fun screens(map: String) = GameKits.read(head + map, official = false).screens!!

    private fun refused(map: String, what: String) {
        val e = assertThrows(KitError::class.java) { screens(map) }
        assertTrue("\"${e.message}\" should say \"$what\"", what in e.message!!)
    }

    // Before too: the map is the active game's, and an earlier class can leave a DS game active.
    @Before @After fun reset() {
        KitRegionMaps.screens = null
        RomArt.dirOverride = null
        activeGame = GameKind.FIRERED
    }

    @Test fun readsAndRefuses() {
        val m = screens(rev1)
        assertEquals(4, m.tilemaps.size)
        assertEquals(109, m.sections)
        assertEquals(null, GameKits.read(head + rev1, official = false).map)
        refused(rev1.replace("tiles = 0x083ef68c", "tiles = 0x020ef68c"), "isn't in the ROM")
        refused(rev1.replace("regionsStart = 0x8f", ""), "more than one screen")
        refused(rev1.replace("grids = [0x083f2500, ", "grids = ["), "one a tilemap (4)")
        refused("$rev1\nsocks = 1", "socks")
        refused(rev1.replace("'firered'", "'kalos'"), "'emerald' or 'firered'")
        // One region: no table of the others, and no grid (a tap goes by the boxes).
        assertEquals(1, screens("[map]\nstyle = 'firered'\ntiles = 0x08000000\npalette = 0x08000000\ntilemaps = [0x08000000]\nnames = 0x08000000\ncorners = 0x08000000\nboxes = 0x08000000").tilemaps.size)
    }

    private fun rom(name: String): ByteArray {
        val f = File(RETAIL_ROM_DIR + name)
        assumeTrue("no $name", f.isFile)
        return f.readBytes()
    }

    @Test fun fireRedRev1DrawsTheSameMapAsItsOwnCodeDoes() {
        val want = RomRegionMap.read(RomRegionMap.BytesRom(rom("Pokemon - FireRed Version (USA).gba")))!!
        val bytes = rom("Pokemon - FireRed Version (USA, Europe) (Rev 1).gba")
        RomArt.dirOverride = Files.createTempDirectory("kit-screens").toFile().also { it.deleteOnExit() }.toOkioPath()
        val reader = object : MemoryReader {
            override fun readCoreMemory(address: Long, length: Int): ByteArray =
                (address - 0x08000000L).toInt().let { bytes.copyOfRange(it, minOf(it + length, bytes.size)) }
        }
        val data = KitRegionMaps.buildScreens(reader, bytes.size, screens(rev1), "test")
        assertNotNull(data)
        assertEquals(want.images.size, data!!.images.size)
        assertEquals(want.sections, data.sections)
        assertEquals(want.layouts.map { it?.layers?.map(ByteArray::toList) }, data.layouts.map { it?.layers?.map(ByteArray::toList) })
        data.images.forEachIndexed { i, n ->
            assertArrayEquals(want.images[i].png(), File(RomArt.dir().toString(), "regionmap/$n.png").readBytes())
        }
        // The MAP tab and the place names take it.
        KitRegionMaps.screens = data
        assertEquals(data.images.toList(), activeRegionMap()!!.images.toList())
        assertEquals(data.images[0], lookupLocation(0x58).regionMapAsset)
        assertEquals(want.sections[0x58]!!.name, lookupLocation(0x58).mapSecName)
    }
}
