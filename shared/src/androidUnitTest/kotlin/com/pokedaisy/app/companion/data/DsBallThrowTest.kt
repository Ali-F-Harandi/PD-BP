package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** LAST BALL on Platinum: the bag's cursor read from RAM ([gen4BallCursor]) and the taps it allows ([dsBallThrow]). */
class DsBallThrowTest {
    private val b = GEN4_PLATINUM_US.battle!!
    private val ram = ByteArray(0x400000)
    private val r = object : MemoryReader {
        override fun readCoreMemory(addr: Long, size: Int) = ByteArray(size) { ram[(addr - 0x02000000L).toInt() + it] }
    }
    private fun put32(addr: Long, v: Long) { for (i in 0 until 4) ram[(addr - 0x02000000L).toInt() + i] = (v shr (8 * i)).toByte() }

    // The headless Platinum run's cursor after a Timer Ball (10), page 2 slot 2 of the Poke Balls pocket (0x022A1710).
    private fun cursorAfterTimerBall() {
        val fs = 0x0229F940L; val cursor = 0x022A1710L
        put32(b.fieldSystemPtr, fs); put32(fs + b.offBagCursor, cursor)
        put32(cursor + 0x14, 0x10000); put32(cursor + 0x18, 0x1000000); put32(cursor + 0x1C, 0xA0000); put32(cursor + 0x20, 0x20002)
    }

    private val balls = listOf(2, 3, 4, 6, 7, 8, 9, 10).map { ItemView(it, "", 5, null, POCKET_POKE_BALLS) }

    @Test fun readsTheCursor() {
        assertNull(gen4BallCursor(r, b))
        cursorAfterTimerBall()
        assertEquals(Gen4BallCursor(page = 1, lastUsedItem = 10, lastUsedPocket = 2), gen4BallCursor(r, b))
        // HeartGold's cursor sits at +0x94 (headless), its pocket's page not checked.
        assertNull(gen4BallCursor(r, GEN4_HEARTGOLD_US.battle!!))
    }

    /** Black's: the headless run's cursor after a Premier Ball (12) from page 2 of the pocket (GameSystem 0x0224F74C,
     * cursor 0x0225675C): page byte, slot byte, then the item and its pocket. */
    @Test fun readsBlacksCursor() {
        val bw = GEN5_BLACK.battle!!
        assertNull(gen5BallCursor(r, bw))
        val gs = 0x0224F74CL; val cursor = 0x0225675CL
        put32(bw.gameSystemPtr, gs); put32(gs + bw.offBagCursor, cursor)
        put32(cursor + 0x1C, 1); put32(cursor + 0x24, 0); put32(cursor + 0x28, 0x2000C)
        assertEquals(Gen4BallCursor(page = 1, lastUsedItem = 12, lastUsedPocket = 2), gen5BallCursor(r, bw))
        assertEquals(DsBallThrow.LastUsed, dsBallThrow(balls + ItemView(12, "", 3, null, POCKET_POKE_BALLS), 12, gen5BallCursor(r, bw)!!))
        // White is Black's code: the same place. Black 2 / White 2: not mapped.
        assertEquals(0x238, GEN5_WHITE.battle!!.offBagCursor)
        assertNull(gen5BallCursor(r, GEN5_BLACK2.battle!!))
    }

    @Test fun lastUsedThenThePageItOpensOn() {
        val after = Gen4BallCursor(page = 1, lastUsedItem = 10, lastUsedPocket = 2)
        assertEquals(DsBallThrow.LastUsed, dsBallThrow(balls, 10, after))
        // The Repeat Ball, first on that page.
        assertEquals(DsBallThrow.Slot(0), dsBallThrow(balls, 9, after))
        // The first page needs a page arrow: no throw.
        assertNull(dsBallThrow(balls, 2, after))
        // A potion used last: the pocket's page decides.
        assertEquals(DsBallThrow.Slot(3), dsBallThrow(balls, 6, Gen4BallCursor(0, 17, 0)))
        // A page past the pocket's end (balls used up since): the pocket opens on its last.
        assertEquals(DsBallThrow.Slot(2), dsBallThrow(balls.take(3), 4, Gen4BallCursor(1, 0, 0)))
        assertNull(dsBallThrow(balls, 1, after))
        // HeartGold: LAST USED, or a pocket of one page; never a page it can't be sure of.
        val hg = Gen4BallCursor(page = 0, lastUsedItem = 10, lastUsedPocket = 2, pageKnown = false)
        assertEquals(DsBallThrow.LastUsed, dsBallThrow(balls, 10, hg))
        assertNull(dsBallThrow(balls, 2, hg))
        assertEquals(DsBallThrow.Slot(1), dsBallThrow(balls.take(6), 3, hg))
    }
}
