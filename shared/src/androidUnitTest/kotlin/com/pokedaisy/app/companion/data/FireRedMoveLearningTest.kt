package com.pokedaisy.app.companion.data

import com.pokedaisy.app.companion.data.save.SyntheticSave
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * MOVE ADVICE's card on FireRed / LeafGreen's own select-move summary (`summaryFireRed`): pokefirered's struct, read at
 * its offsets over a synthetic RAM - mode 2 on page 3 with the input state before the exit fade, the move being learned
 * in moveIds[4], the Pokémon from sLastViewedMonIndex beside the pointer.
 */
class FireRedMoveLearningTest {
    private val cfg = NATIVE_FIRERED_REV1
    private val struct = 0x02010000L

    private class Ram : MemoryReader {
        val ewram = ByteArray(0x40000)
        val iwram = ByteArray(0x8000)
        override fun readCoreMemory(addr: Long, size: Int): ByteArray = when (addr) {
            in 0x02000000L until 0x02040000L -> ewram.copyOfRange((addr - 0x02000000L).toInt(), (addr - 0x02000000L).toInt() + size)
            in 0x03000000L until 0x03008000L -> iwram.copyOfRange((addr - 0x03000000L).toInt(), (addr - 0x03000000L).toInt() + size)
            else -> ByteArray(size)
        }
        fun put(addr: Long, vararg bytes: Int) = bytes.forEachIndexed { i, b ->
            if (addr >= 0x03000000L) iwram[(addr - 0x03000000L).toInt() + i] = b.toByte() else ewram[(addr - 0x02000000L).toInt() + i] = b.toByte()
        }
        fun put16(addr: Long, v: Int) = put(addr, v and 0xFF, v shr 8)
        fun put32(addr: Long, v: Long) = put(addr, (v and 0xFF).toInt(), (v shr 8 and 0xFF).toInt(), (v shr 16 and 0xFF).toInt(), (v shr 24 and 0xFF).toInt())
    }

    /** One party Pokémon (the 80-byte box record + Lv20, 50 / 50 HP), the summary open on [page] in [state]. */
    private fun ram(page: Int, state: Int, mode: Int = 2): Ram = Ram().apply {
        val mon = SyntheticSave.mon(0x12345678L, 0x0BADF00DL, 25, 8000, moves = intArrayOf(84, 39, 98, 86)) + ByteArray(20)
        mon[0x54] = 20; mon[0x56] = 50; mon[0x58] = 50
        mon.forEachIndexed { i, b -> put(cfg.playerParty + i, b.toInt() and 0xFF) }
        put(cfg.playerPartyCount, 1)
        put32(cfg.summaryScreen, struct)
        put(cfg.summaryScreen + 0x2C, 0)              // sLastViewedMonIndex
        put(struct + 0x3208, mode)
        put(struct + 0x3214, page)
        put16(struct + 0x3260, 85)                    // moveIds[4]: the move being learned
        put(struct + 0x3288, state)                   // selectMoveInputHandlerState
    }

    @Test
    fun `the select-move page shows the card, the moves page and the exit fade don't`() {
        val prior = activeGame
        try {
            activeGame = GameKind.FIRERED
            val watch = MoveLearningWatch()
            assertEquals(MoveLearningPrompt(0, 85), readNativeTelemetry(ram(page = 3, state = 0), cfg, watch).moveLearning)
            // Backed out to the plain moves page (2), or a move picked (the exit fade, state 6): gone.
            assertNull(readNativeTelemetry(ram(page = 2, state = 0), cfg, watch).moveLearning)
            assertNull(readNativeTelemetry(ram(page = 3, state = 6), cfg, watch).moveLearning)
            // An ordinary summary (mode 0) on the moves page isn't asking anything.
            assertNull(readNativeTelemetry(ram(page = 3, state = 0, mode = 0), cfg, MoveLearningWatch()).moveLearning)
            // Configs without it (the Spanish port, LeafGreen rev 1's base) read nothing.
            assertEquals(0L, NATIVE_LEAFGREEN_REV1.summaryScreen)
            assertEquals(0x0203B140L, NATIVE_LEAFGREEN_REV1_RETAIL.summaryScreen)
        } finally {
            activeGame = prior
        }
    }
}
