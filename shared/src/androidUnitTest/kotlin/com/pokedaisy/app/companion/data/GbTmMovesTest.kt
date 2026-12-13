package com.pokedaisy.app.companion.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Every Gen 1 table's 55 machines (TM01-50, HM01-05) find their move by name ([GbTmMoves.gen1Ids]); Gen 2's are read from
 * the player's carts (skipped without them).
 */
class GbTmMovesTest {
    private fun check(name: String, text: Map<Int, String>, moves: Map<Int, MoveInfo>) {
        val ids = GbTmMoves.gen1Ids(text, moves)
        assertEquals("$name: machines without a move ${text.keys - ids.keys}", text.keys, ids.keys)
        assertEquals(name, 55, ids.size)
    }

    @Test fun yellow() {
        check("Yellow", tmDescriptionsYellow, moveDataYellow)
        val ids = GbTmMoves.gen1Ids(tmDescriptionsYellow, moveDataYellow)
        assertEquals("MEGA PUNCH", moveDataYellow[ids[0xC9]]?.name)   // TM01
        assertEquals("CUT", moveDataYellow[ids[0xC4]]?.name)          // HM01
        assertEquals("SUBSTITUTE", moveDataYellow[ids[0xFA]]?.name)   // TM50
    }

    @Test fun hacks() {
        check("PureRGB", tmDescriptionsPureRgb, moveDataPureRgb)
        check("Brown", tmDescriptionsBrown, moveDataBrown)
        check("Brown 6.0.1", tmDescriptionsBrown, moveDataBrownV601)
        check("Yellow Legacy", tmDescriptionsYellowLegacy, moveDataYellowLegacy)
    }

    private val gbc = File(File(RETAIL_ROM_DIR).parentFile, "gbc")

    private fun gen2(rom: String, kind: GameKind, cfg: Gen2Config): Map<Int, Int> {
        val f = File(gbc, rom)
        assumeTrue("$rom not on this machine", f.isFile)
        activeGame = kind
        activeGen2 = cfg
        Gen1Dex.rom = f.readBytes()
        return GbTmMoves.ids()
    }

    @After fun reset() {
        Gen1Dex.rom = null
        activeGen2 = GEN2_CRYSTAL
        activeGame = GameKind.FIRERED
    }

    /** TM01 DYNAMICPUNCH (223), TM50 NIGHTMARE (171), HM01 CUT (15), HM07 WATERFALL (127): items 0xBF / 0xF2 / 0xF3 / 0xF9. */
    private fun checkGen2(ids: Map<Int, Int>) {
        assertEquals(57, ids.size)
        assertEquals(223, ids[0xBF])
        assertEquals(171, ids[0xF2])
        assertEquals(15, ids[0xF3])
        assertEquals(127, ids[0xF9])
    }

    @Test fun crystal() {
        checkGen2(gen2("Pokemon - Crystal Version (USA, Europe) (Rev 1).gbc", GameKind.CRYSTAL, GEN2_CRYSTAL))
        assertEquals("DYNAMICPUNCH", GbTmMoves.names()[0xBF])
    }

    @Test fun kristall() = checkGen2(gen2("Pokemon - Kristall-Edition (Germany).gbc", GameKind.CRYSTAL, GEN2_CRYSTAL_DE))

    @Test fun gold() = checkGen2(gen2("Pokemon - Gold Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc", GameKind.GOLD, GEN2_GOLD))
}
