package com.pokedaisy.app.companion.data

import okio.FileSystem
import okio.Path.Companion.toPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * The DS games' bag text from the cart (NdsArt.Names.itemText): the bank before the item names, as the move texts are the
 * bank before the move names, on every cart read. A TM's is its move's. Before 1.7.0 beta 2 the DS games had none: the
 * bag showed "TM27" and nothing under it (a player's report, Platinum). Skipped where the carts aren't on this machine.
 */
class NdsItemTextTest {
    private val dir = RETAIL_ROM_DIR.replace("/gba/", "/nds/")
    private val carts = listOf(
        "Pokemon - Platinum Version (USA) (Rev 1).nds", "Pokemon - HeartGold Version (USA).nds",
        "Pokemon - Diamond Version (USA) (Rev 5).nds", "Pokemon - Black Version (USA, Europe) (NDSi Enhanced).nds",
        "Pokemon - Black Version 2 (USA, Europe) (NDSi Enhanced) [b].nds",
    )

    @Test
    fun everyCartsBagTextAndATmsIsItsMoves() {
        val found = carts.map { (dir + it).toPath() }.filter { FileSystem.SYSTEM.exists(it) }
        assumeTrue("no DS carts here", found.isNotEmpty())
        for (rom in found) {
            val n = NdsArt.readNames(rom)!!
            assertEquals("$rom: a text per item", n.items.size, n.itemTexts.size)
            assertEquals("$rom: a text per move", n.moves.size, n.moveTexts.size)
            assertTrue("$rom: Potion", n.itemText(17)!!.contains("restores the HP of one Pok"))
            // TM27 teaches Return (216) in every one of them: its text is Return's.
            assertEquals("$rom: TM27", n.moveText(216), n.itemText(354))
            assertTrue("$rom: one line", n.itemText(79)!!.none { it == '\n' })
        }
    }

    @Test
    fun theBagAsksTheCartForADsGame() {
        val rom = (dir + carts[0]).toPath()
        assumeTrue("no Platinum here", FileSystem.SYSTEM.exists(rom))
        val before = activeGame to NdsArt.names
        try {
            NdsArt.names = NdsArt.readNames(rom)
            activeGame = GameKind.PLATINUM
            assertEquals(NdsArt.names!!.itemText(354), itemDescription(354))
            assertTrue(itemDescription(354).startsWith("A full-power attack"))
        } finally { activeGame = before.first; NdsArt.names = before.second }
    }
}
