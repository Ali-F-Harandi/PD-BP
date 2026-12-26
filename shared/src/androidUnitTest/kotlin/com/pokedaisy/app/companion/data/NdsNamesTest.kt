package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import okio.Path.Companion.toOkioPath

/**
 * A DS cart's names read from its own text (GitHub #230: a French Sacred Gold, an IPKE HeartGold, showed English ones):
 * on the US carts they must be the app's own tables, line for line. Skips without the ROMs (`-DromDir=`'s ../nds/).
 */
class NdsNamesTest {
    private val nds = File(File(RETAIL_ROM_DIR).parentFile, "nds")

    private fun names(rom: String): NdsArt.Names {
        val f = File(nds, rom)
        assumeTrue("no $f", f.isFile)
        return NdsArt.readNames(f.toOkioPath())!!
    }

    @Test fun heartGold() = check(names("Pokemon - HeartGold Version (USA).nds"), itemNamesHeartGold, GEN4_HEARTGOLD_US)

    @Test fun platinum() = check(names("Pokemon - Platinum Version (USA) (Rev 1).nds"), itemNamesPlatinum, GEN4_PLATINUM_US)

    /** The natures in the cart's own words (a German HeartGold said "Hasty"). */
    @Test fun heartGoldsNatures() {
        assertEquals("Hasty", names("Pokemon - HeartGold Version (USA).nds").nature(11))
    }

    @Test fun germanHeartGoldsNatures() {
        val n = names("Pokemon - Goldene Edition HeartGold (Germany).nds")
        assertEquals(listOf("Robust", "Hastig", "Mild", "Kauzig"), listOf(0, 11, 16, 24).map { n.nature(it) })
        val game = activeGame; val old = NdsArt.names
        try {
            activeGame = GameKind.HEARTGOLD
            NdsArt.names = n
            assertEquals("Hastig", natureName(11))
            NdsArt.names = null
            assertEquals("Hasty", natureName(11))
        } finally { activeGame = game; NdsArt.names = old }
    }

    @Test fun aBankThatIsntTheNaturesIsLeftOut() {
        fun of(lines: List<String>) = NdsArt.Names(emptyList(), emptyList(), emptyList(), emptyList(), 'D', natures = lines)
        assertEquals(null, of(emptyList()).nature(11))
        assertEquals(null, of(List(30) { "Text" }).nature(11))
        assertEquals(null, of(List(25) { if (it == 3) "" else "Text" }).nature(11))
        assertEquals("Text", of(List(25) { "Text" }).nature(11))
    }

    private fun check(n: NdsArt.Names, items: Map<Int, String>, cfg: Gen4Config) {
        assertEquals('E', n.language)
        for (id in 1..493) assertEquals("species $id", speciesNamesPlatinum[id], n.species(id))
        for ((id, m) in moveDataPlatinum) assertEquals("move $id", m.name, n.move(id))
        for ((id, name) in items) if (id > 0) assertEquals("item $id", name, n.item(id))
        // Every map header's place through the cart's location names = the app's English one.
        for ((header, name) in cfg.mapPlaces) assertEquals("header $header", name, n.place(cfg.mapPlaceIds.getValue(header)))
    }
}
