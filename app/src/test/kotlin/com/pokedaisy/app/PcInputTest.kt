package com.pokedaisy.app

import org.junit.Assert.assertEquals
import org.junit.Test

/** The pad as PC fan games get it ([pcGameMask]): START opens the game's menu (B's keys), SELECT is the speed-up
 * (START's Alt), every other button as it is. */
class PcInputTest {
    private fun bits(vararg b: Int) = b.fold(0) { m, x -> m or (1 shl x) }

    @Test fun startIsTheMenu() = assertEquals(bits(PcCore.B), pcGameMask(bits(PcCore.START)))

    @Test fun selectIsTheSpeedUp() = assertEquals(bits(PcCore.START), pcGameMask(bits(PcCore.SELECT)))

    @Test fun bothAtOnce() = assertEquals(bits(PcCore.B, PcCore.START), pcGameMask(bits(PcCore.START, PcCore.SELECT)))

    @Test fun theRestUntouched() {
        val rest = bits(PcCore.A, PcCore.B, PcCore.X, PcCore.Y, PcCore.L, PcCore.R, PcCore.UP, PcCore.LEFT, PcCore.L2, PcCore.R3)
        assertEquals(rest, pcGameMask(rest))
        assertEquals(0, pcGameMask(0))
    }
}
