package com.pokedaisy.app.companion.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** TMs / HMs from the DS bag ([DsTm]): the move written into a party record, the TM pocket emptied the game's way. */
class DsTmTest {
    private fun le16(b: ByteArray, o: Int, v: Int) { b[o] = v.toByte(); b[o + 1] = (v shr 8).toByte() }
    private fun le32(b: ByteArray, o: Int, v: Long) { for (i in 0 until 4) b[o + i] = (v shr (8 * i)).toByte() }
    private fun u16(b: ByteArray, o: Int) = (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)

    /**
     * A record as the game stores it: species [species], moves with their PP / PP Ups, HP [hp] of [maxHp], status [status];
     * encrypted ([encrypted]) or with its blocks left in plaintext as HeartGold keeps one between frames.
     */
    private fun record(
        personality: Long, species: Int, moves: IntArray, pp: IntArray, ups: IntArray, hp: Int, maxHp: Int, status: Long,
        size: Int = GEN4_MON_SIZE, encrypted: Boolean = true, egg: Boolean = false,
    ): ByteArray {
        val order = GEN4_BLOCK_ORDERS[(((personality ushr 13) and 0x1F) % 24).toInt()]
        val blocks = ByteArray(0x80)
        val a = order.indexOf('A') * 32
        val b = order.indexOf('B') * 32
        le16(blocks, a, species)
        for (i in 0 until 4) { le16(blocks, b + i * 2, moves[i]); blocks[b + 8 + i] = pp[i].toByte(); blocks[b + 0x0C + i] = ups[i].toByte() }
        le32(blocks, b + 0x10, 0x1234L or (if (egg) 1L shl 30 else 0L))
        var sum = 0
        for (i in 0 until 0x80 step 2) sum += u16(blocks, i)
        val checksum = sum and 0xFFFF
        val party = ByteArray(size - GEN4_BOX_SIZE)
        le32(party, 0, status)
        party[4] = 30
        le16(party, 6, hp)
        le16(party, 8, maxHp)
        val out = ByteArray(size)
        le32(out, 0, personality)
        le16(out, 6, checksum)
        (if (encrypted) gen4Crypt(blocks, 0, 0x80, checksum.toLong()) else blocks).copyInto(out, 8)
        gen4Crypt(party, 0, party.size, personality).copyInto(out, GEN4_BOX_SIZE)
        return out
    }

    @Test
    fun `a free slot takes the move, with the cart's PP and no PP Ups, in either form`() {
        for (encrypted in listOf(true, false)) for (size in listOf(GEN4_MON_SIZE, GEN5_MON_SIZE)) {
            val raw = record(0x8BADF00DL, 25, intArrayOf(33, 45, 0, 0), intArrayOf(3, 0, 0, 0), intArrayOf(0, 3, 0, 0),
                hp = 20, maxHp = 54, status = 0, size = size, encrypted = encrypted)
            val o = DsCenter.open(raw, size != GEN4_MON_SIZE)!!
            assertEquals(true, DsTm.teach(o, 85, 3, 15, setOf(57)))
            val mon = decodeGen4PartyMon(o.close(), 0, size = size)!!
            assertArrayEquals(intArrayOf(33, 45, 85, 0), mon.moves)
            assertArrayEquals(intArrayOf(3, 0, 15, 0), mon.pp)
            assertEquals(20, mon.hp)
        }
    }

    @Test
    fun `four moves - the picked one is replaced, its PP Ups gone, never an HM's, never a move it knows`() {
        val raw = record(0x12345678L, 25, intArrayOf(33, 57, 45, 98), intArrayOf(3, 15, 40, 30), intArrayOf(0, 0, 2, 1),
            hp = 20, maxHp = 54, status = 0)
        var o = DsCenter.open(raw, false)!!
        assertEquals(true, DsTm.teach(o, 85, 2, 15, setOf(57)))
        val mon = decodeGen4PartyMon(o.close(), 0)!!
        assertArrayEquals(intArrayOf(33, 57, 85, 98), mon.moves)
        assertArrayEquals(intArrayOf(3, 15, 15, 30), mon.pp)
        o = DsCenter.open(raw, false)!!
        assertEquals(false, DsTm.teach(o, 85, 1, 15, setOf(57)))
        assertEquals(false, DsTm.teach(o, 45, 0, 15, setOf(57)))
        // The moves changed while the player picked: the one to forget isn't there any more.
        assertEquals(false, DsTm.teach(o, 85, 2, 15, setOf(57), forget = 98))
        assertEquals(true, DsTm.teach(o, 85, 0, 15, setOf(57), forget = 33, keepPp = true))
        assertArrayEquals(intArrayOf(3, 15, 40, 30), decodeGen4PartyMon(o.close(), 0)!!.pp)   // a kept TM gives no PP back
    }

    @Test
    fun `the TM pocket - one taken, an emptied slot moved to the end`() {
        val pocket = ByteArray(4 * 4)
        le16(pocket, 0, 328); le16(pocket, 2, 2)
        le16(pocket, 4, 340); le16(pocket, 6, 1)
        le16(pocket, 8, 420); le16(pocket, 10, 1)
        val one = DsTm.takeOne(pocket, 4, 328)!!
        assertEquals(1, u16(one, 2))
        val gone = DsTm.takeOne(pocket, 4, 340)!!
        assertEquals(listOf(328, 2, 420, 1, 0, 0, 0, 0), (0 until 8).map { u16(gone, it * 2) })
        assertNull(DsTm.takeOne(pocket, 4, 341))
        assertEquals(true, DsTm.usedUp(gen5 = false, hm = false))
        assertEquals(false, DsTm.usedUp(gen5 = false, hm = false, reusable = true))
        assertEquals(false, DsTm.usedUp(gen5 = true, hm = false))
        assertEquals(false, DsTm.usedUp(gen5 = false, hm = true))
    }
}
