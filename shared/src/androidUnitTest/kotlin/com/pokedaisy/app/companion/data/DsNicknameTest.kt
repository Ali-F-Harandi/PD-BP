package com.pokedaisy.app.companion.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** NICKNAME on the DS games ([DsCenter.nickname]): the name as block C's 22 bytes, in each generation's characters. */
class DsNicknameTest {
    private fun u16(b: ByteArray, o: Int) = (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)

    @Test
    fun `Gen 5 names are UTF-16 with the games' own gender marks, then the end and zeroes`() {
        val b = DsCenter.nameBytes("Ab♂♀", gen5 = true)!!
        assertEquals(22, b.size)
        assertArrayEquals(intArrayOf(0x41, 0x62, 0x246D, 0x246E, 0xFFFF, 0, 0), IntArray(7) { u16(b, it * 2) })
    }

    @Test
    fun `Gen 4 names are the games' character codes`() {
        val b = DsCenter.nameBytes("ZED9", gen5 = false)!!
        val codes = Gen4Text.encode("ZED9")!!
        assertArrayEquals(codes, IntArray(4) { u16(b, it * 2) })
        assertEquals(0xFFFF, u16(b, 8))
        assertEquals("ZED9", Gen4Text.name(b, 0, 11))
    }

    @Test
    fun `no empty name, none past ten, nothing the games can't write`() {
        assertNull(DsCenter.nameBytes("", gen5 = false))
        assertNull(DsCenter.nameBytes("ABCDEFGHIJK", gen5 = true))
        assertNull(DsCenter.nameBytes("A\u0001", gen5 = false))
        assertEquals(22, DsCenter.nameBytes("ABCDEFGHIJ", gen5 = false)!!.size)
    }
}
