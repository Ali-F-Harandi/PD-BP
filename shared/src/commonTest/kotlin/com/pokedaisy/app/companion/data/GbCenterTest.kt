package com.pokedaisy.app.companion.data

import kotlin.test.Test
import kotlin.test.assertEquals

/** [GbCenter]'s writes and rules on a party laid out as each generation keeps it (the live checks: GbCenterLiveTest). */
class GbCenterTest {
    private class Ram : GameCalls {
        val mem = ByteArray(0x10000)
        override fun call(fn: Long, a0: Int, a1: Int, a2: Int, a3: Int) = 0L
        override fun read(addr: Long, len: Int) = mem.copyOfRange(addr.toInt(), addr.toInt() + len)
        override fun write(addr: Long, bytes: ByteArray): Boolean { bytes.copyInto(mem, addr.toInt()); return true }
    }

    private val count = 0xD163L
    private fun ram(vararg moves: IntArray) = Ram().also { r ->
        r.mem[count.toInt()] = moves.size.toByte()
        moves.forEachIndexed { s, m ->
            r.mem[count.toInt() + 1 + s] = (s + 1).toByte()
            val o = (count + 8).toInt() + s * 44
            r.mem[o] = (s + 1).toByte()
            r.mem[o + 1] = 0; r.mem[o + 2] = 3                       // HP 3
            r.mem[o + 4] = 0x08                                      // poisoned
            m.forEachIndexed { i, mv -> r.mem[o + 8 + i] = mv.toByte(); r.mem[o + 0x1D + i] = (0x40 or 1).toByte() }
            r.mem[o + 0x22] = 0; r.mem[o + 0x23] = 40                // max HP 40
        }
    }
    private val center = GbCenter.gen1(count) { _, _, ppByte -> 20 + 4 * (ppByte shr 6) }
    private fun mon(r: Ram, s: Int) = r.read(count + 8 + s * 44, 44)
    private fun key(r: Ram, s: Int) = gen1MonKey(r.read(count + 8, 6 * 44), s * 44)

    @Test fun healFillsHpStatusAndPpKeepingThePpUps() {
        val r = ram(intArrayOf(0x21, 0x2D), intArrayOf(0x39))
        assertEquals(CenterResult.OK, center.heal(r))
        for (s in 0..1) {
            val m = mon(r, s)
            assertEquals(40, m[2].toInt()); assertEquals(0, m[4].toInt())
            assertEquals(0x40 or 24, m[0x1D].toInt() and 0xFF)
        }
        assertEquals(0, mon(r, 1)[0x1E].toInt())
    }

    @Test fun healWritesNothingWhenAPpCantBeRead() {
        val r = ram(intArrayOf(0x21))
        val before = mon(r, 0)
        assertEquals(CenterResult.FAILED, GbCenter.gen1(count) { _, _, _ -> 0 }.heal(r))
        assertEquals(before.toList(), mon(r, 0).toList())
    }

    @Test fun forgetMovesTheRestUp() {
        val r = ram(intArrayOf(0x21, 0x2D, 0x22))
        assertEquals(CenterResult.OK, center.forget(r, 0, key(r, 0), 0, 0x21, hmFree = false))
        val m = mon(r, 0)
        assertEquals(listOf(0x2D, 0x22, 0, 0), (0..3).map { m[8 + it].toInt() })
        assertEquals(0, m[0x1F].toInt())
    }

    @Test fun forgetKeepsTheGamesRules() {
        val r = ram(intArrayOf(0x21), intArrayOf(0x39, 0x0F))
        assertEquals(CenterResult.LAST_MOVE, center.forget(r, 0, key(r, 0), 0, 0x21, false))
        assertEquals(CenterResult.HM_MOVE, center.forget(r, 1, key(r, 1), 1, 0x0F, false))
        assertEquals(CenterResult.HM_MOVE, center.forget(r, 1, key(r, 1), 0, 0x39, false))
        assertEquals(CenterResult.PARTY_CHANGED, center.forget(r, 1, key(r, 1), 0, 0x21, false))
        assertEquals(CenterResult.OK, center.forget(r, 1, key(r, 1), 0, 0x39, hmFree = true))
    }

    @Test fun gen2RefusesTheLastSurferAndAnEgg() {
        val r = Ram(); val pc = 0xDCD7L; val mons = 0xDCDFL
        r.mem[pc.toInt()] = 2; r.mem[pc.toInt() + 1] = 0x19; r.mem[pc.toInt() + 2] = 0xFD.toByte()
        for (s in 0..1) { val o = (mons + s * 48).toInt(); r.mem[o] = 0x19; r.mem[o + 2] = 0x39; r.mem[o + 3] = 0x21 }
        val c = GbCenter.gen2(pc, mons) { _, _, _ -> 15 }
        val k0 = gen2MonKey(r.read(mons, 6 * 48), 0)
        assertEquals(CenterResult.LAST_SURFER, c.forget(r, 0, k0, 0, 0x39, false))
        assertEquals(CenterResult.EGG, c.forget(r, 1, gen2MonKey(r.read(mons, 6 * 48), 48), 0, 0x39, false))
        assertEquals(CenterResult.OK, c.forget(r, 0, k0, 1, 0x21, false))
    }
}
