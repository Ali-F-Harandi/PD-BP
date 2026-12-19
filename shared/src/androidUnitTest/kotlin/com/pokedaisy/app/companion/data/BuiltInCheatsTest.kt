package com.pokedaisy.app.companion.data

import com.pokedaisy.app.companion.data.BuiltInCheats.Kind
import org.junit.Assert.assertEquals
import org.junit.Test

/** CHEATS > BUILT IN over a fake memory laid out as retail FireRed rev 1's config says. */
class BuiltInCheatsTest {
    private val cfg = NATIVE_FIRERED_REV1
    private val mem = HashMap<Long, Byte>()
    private fun read(a: Long, n: Int) = ByteArray(n) { mem[a + it] ?: 0 }
    private fun write(a: Long, b: ByteArray): Boolean { b.forEachIndexed { i, v -> mem[a + i] = v }; return true }
    private fun u16(a: Long) = (read(a, 2)[0].toInt() and 0xFF) or ((read(a, 2)[1].toInt() and 0xFF) shl 8)
    private fun u32(a: Long) = read(a, 4).let { b -> (0 until 4).sumOf { (b[it].toLong() and 0xFF) shl (8 * it) } }
    private fun put16(a: Long, v: Int) = write(a, byteArrayOf(v.toByte(), (v shr 8).toByte()))
    private fun put32(a: Long, v: Long) = write(a, ByteArray(4) { (v shr (8 * it)).toByte() })

    @Test
    fun `HP back to full, PP kept for the Pokémon that came out, money at the most`() {
        val l = cfg.battleMonLayout
        val mon = cfg.battleMons
        put16(mon + l.species, 4)                 // CHARMANDER
        put16(mon + l.moves, 10)                  // SCRATCH
        write(mon + l.pp, byteArrayOf(35, 25, 0, 0))
        put16(mon + l.maxHp, 39); put16(mon + l.hp, 39)
        val s = BuiltInCheats.Session()
        val all = Kind.entries.toSet()
        fun step(battle: Boolean = true) = s.step(cfg, all, battle, ::read, ::write)
        step()
        put16(mon + l.hp, 12); write(mon + l.pp, byteArrayOf(34, 25, 0, 0))
        step()
        assertEquals(39, u16(mon + l.hp))
        assertEquals(35, read(mon + l.pp, 1)[0].toInt())
        // Another Pokémon switched in: its own PP is what's kept, never the last one's.
        put16(mon + l.species, 7); write(mon + l.pp, byteArrayOf(10, 0, 0, 0))
        step()
        assertEquals(10, read(mon + l.pp, 1)[0].toInt())
        // A fainted one is left at 0.
        put16(mon + l.hp, 0); step()
        assertEquals(0, u16(mon + l.hp))
        // MAX MONEY: SaveBlock1 / 2 behind their pointers, the money XORed with the key.
        put32(cfg.saveBlock1Ptr, 0x0202552CL); put32(cfg.saveBlock2Ptr, 0x02024588L)
        put32(0x02024588L + cfg.encryptionKeyOff, 0x12345678L)
        step(battle = false)
        assertEquals(cfg.maxMoney, u32(0x0202552CL + cfg.moneyOff) xor 0x12345678L)
        assertEquals(listOf(Kind.INFINITE_HP, Kind.INFINITE_PP, Kind.MAX_MONEY), BuiltInCheats.supported(cfg))
    }
}
