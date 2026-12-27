package com.pokedaisy.app.companion.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The DS games' POKéMON CENTER ([DsCenter]): HEAL and FORGET written into a party record the way the game keeps it. */
class DsCenterTest {
    private fun le16(b: ByteArray, o: Int, v: Int) { b[o] = v.toByte(); b[o + 1] = (v shr 8).toByte() }
    private fun le32(b: ByteArray, o: Int, v: Long) { for (i in 0 until 4) b[o + i] = (v shr (8 * i)).toByte() }
    private fun u16(b: ByteArray, o: Int) = (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)

    /**
     * A record as the game stores it: species [species], moves with their PP / PP Ups, HP [hp] of [maxHp], status [status];
     * encrypted ([encrypted]) or with its blocks in plaintext, as a frame that ends while the game reads it leaves one.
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

    private val pp35: (Int) -> Int? = { if (it == 0) null else 35 }

    @Test
    fun `HEAL - HP to max, status cleared, PP to its max with PP Ups, the record still decodes`() {
        for (size in listOf(GEN4_MON_SIZE, GEN5_MON_SIZE)) {
            val raw = record(0x8BADF00DL, 25, intArrayOf(33, 45, 57, 0), intArrayOf(3, 0, 10, 0), intArrayOf(0, 3, 1, 0),
                hp = 0, maxHp = 54, status = if (size == GEN4_MON_SIZE) 0x08L else 5L, size = size)
            val o = DsCenter.open(raw, size != GEN4_MON_SIZE)!!
            assertTrue(o.atRest)
            assertEquals(true, DsCenter.heal(o, pp35))
            val healed = o.close()
            val mon = decodeGen4PartyMon(healed, 0, size = size)!!
            assertEquals(54, mon.hp)
            assertEquals(0L, mon.status)
            // 35, 35 + 3 * 7, 35 + 7; the empty slot stays 0.
            assertArrayEquals(intArrayOf(35, 56, 42, 0), mon.pp)
            assertArrayEquals(intArrayOf(33, 45, 57, 0), mon.moves)
            val again = DsCenter.open(healed, size != GEN4_MON_SIZE)!!
            assertEquals(false, DsCenter.heal(again, pp35))
            assertTrue(again.atRest)
        }
    }

    /** A frame that ends while the game reads a record leaves it in plaintext: a write then is a Bad Egg (seen on HeartGold). */
    @Test
    fun `nothing is written while the game reads a party record`() {
        fun mon(p: Long, encrypted: Boolean) = record(p, 25, intArrayOf(33, 45, 0, 0), intArrayOf(3, 0, 0, 0), intArrayOf(0, 0, 0, 0), 0, 54, 0, encrypted = encrypted)
        val ram = Ram(GEN4_HEARTGOLD_US, listOf(mon(0x11112222L, true), mon(0x33334444L, false)))
        val before = ram.mem.copyOf()
        val game = GameKind.HEARTGOLD
        assertEquals(false, DsCenter.atRest(game, ram::read))
        assertEquals(CenterResult.NOT_NOW, DsCenter.heal(game, ram, free, pp35))
        assertEquals(CenterResult.NOT_NOW, DsCenter.forget(game, ram, free, 1, 0x33334444L, 0, 33))
        assertEquals(CenterResult.NOT_NOW, DsCenter.relearn(game, ram, free, 1, 0x33334444L, 98, -1, 20, emptySet()))
        assertEquals(MoveOrderResult.NOT_NOW, DsPartyOrder.reorderMoves(game, ram, free, 1, 0x33334444L, 0, 1))
        assertEquals(PartySwapResult.NOT_NOW, DsPartyOrder.swap(game, ram, free, 0, 1, 0x11112222L, 0x33334444L))
        assertArrayEquals(before, ram.mem)
        // Its flags say so for a longer edit: the same.
        val flagged = mon(0x33334444L, true).also { it[4] = 2 }
        assertEquals(false, DsCenter.atRest(game, Ram(GEN4_HEARTGOLD_US, listOf(flagged))::read))
        assertTrue(DsCenter.atRest(game, Ram(GEN4_HEARTGOLD_US, listOf(mon(0x11112222L, true)))::read))
    }

    @Test
    fun `HEAL takes a wrong Bad Egg mark off a Pokemon whose data is whole`() {
        val moves = intArrayOf(33, 45, 0, 0)
        val whole = record(0x11112222L, 142, moves, intArrayOf(35, 35, 0, 0), intArrayOf(0, 0, 0, 0), 54, 54, 0).also { it[4] = 4 }
        // Noise that adds up: no such species, or a move no cart has.
        val noise = record(0x33334444L, 0x9123, moves, intArrayOf(1, 1, 0, 0), intArrayOf(0, 0, 0, 0), 54, 54, 0).also { it[4] = 4 }
        val badMove = record(0x55556666L, 25, intArrayOf(33, 0x7777, 0, 0), intArrayOf(1, 1, 0, 0), intArrayOf(0, 0, 0, 0), 54, 54, 0).also { it[4] = 4 }
        val ram = Ram(GEN4_HEARTGOLD_US, listOf(whole, noise, badMove))
        assertEquals(CenterResult.OK, DsCenter.heal(GameKind.HEARTGOLD, ram, free) { if (it in 1..467) 35 else null })
        assertEquals(listOf(0, 4, 4), (0..2).map { ram.record(it)[4].toInt() })
        assertEquals(142, decodeGen4PartyMon(ram.record(0), 0)!!.species)
    }

    @Test
    fun `an untouched record closes to the same bytes`() {
        val raw = record(0x01234567L, 1, intArrayOf(33, 0, 0, 0), intArrayOf(35, 0, 0, 0), intArrayOf(0, 0, 0, 0), 20, 20, 0)
        assertArrayEquals(raw, DsCenter.open(raw, false)!!.close())
    }

    @Test
    fun `FORGET - the later moves, PP and PP Ups move up one`() {
        val raw = record(0x55AA55AAL, 6, intArrayOf(10, 20, 30, 40), intArrayOf(1, 2, 3, 4), intArrayOf(0, 1, 2, 3), 40, 40, 0)
        val o = DsCenter.open(raw, false)!!
        DsCenter.forget(o, 1)
        val mon = decodeGen4PartyMon(o.close(), 0)!!
        assertArrayEquals(intArrayOf(10, 30, 40, 0), mon.moves)
        assertArrayEquals(intArrayOf(1, 3, 4, 0), mon.pp)
        val b = o.order.indexOf('B') * 32
        assertArrayEquals(byteArrayOf(0, 2, 3, 0), o.blocks.copyOfRange(b + 0x0C, b + 0x10))
    }

    /** HeartGold's party in fake main RAM, through the config's SaveData pointer. */
    private class Ram(val cfg: Gen4Config, records: List<ByteArray>) : GameCalls {
        val mem = ByteArray(0x400000)
        val body = 0x02100000L
        init {
            fun put(addr: Long, b: ByteArray) = b.copyInto(mem, (addr - 0x02000000L).toInt())
            put(cfg.saveDataPtr, ByteArray(4) { ((body - cfg.bodyOff) shr (8 * it)).toByte() })
            put(body + cfg.partyOff + 4, byteArrayOf(records.size.toByte(), 0, 0, 0))
            records.forEachIndexed { i, r -> put(body + cfg.partyOff + 8 + i * GEN4_MON_SIZE, r) }
        }
        fun record(i: Int) = mem.copyOfRange((body + cfg.partyOff + 8 + i * GEN4_MON_SIZE - 0x02000000L).toInt(),
            (body + cfg.partyOff + 8 + (i + 1) * GEN4_MON_SIZE - 0x02000000L).toInt())
        override fun call(fn: Long, a0: Int, a1: Int, a2: Int, a3: Int) = 0L
        override fun read(addr: Long, len: Int) = mem.copyOfRange((addr - 0x02000000L).toInt(), (addr - 0x02000000L).toInt() + len)
        override fun write(addr: Long, bytes: ByteArray): Boolean { bytes.copyInto(mem, (addr - 0x02000000L).toInt()); return true }
    }

    private val free = GameField.SCREEN or GameField.KNOWN

    @Test
    fun `the whole party healed in RAM, eggs left alone, nothing written off the field`() {
        val lead = record(0x11112222L, 25, intArrayOf(33, 0, 0, 0), intArrayOf(0, 0, 0, 0), intArrayOf(0, 0, 0, 0), 1, 30, 0x40)
        val egg = record(0x33334444L, 25, intArrayOf(33, 0, 0, 0), intArrayOf(0, 0, 0, 0), intArrayOf(0, 0, 0, 0), 10, 10, 0, egg = true)
        val ram = Ram(GEN4_HEARTGOLD_US, listOf(lead, egg))
        assertEquals(CenterResult.NOT_NOW, DsCenter.heal(GameKind.HEARTGOLD, ram, free or GameField.LOCKED, pp35))
        assertArrayEquals(lead, ram.record(0))
        assertEquals(CenterResult.OK, DsCenter.heal(GameKind.HEARTGOLD, ram, free, pp35))
        val mon = decodeGen4PartyMon(ram.record(0), 0)!!
        assertEquals(30, mon.hp); assertEquals(0L, mon.status); assertEquals(35, mon.pp[0])
        assertArrayEquals(egg, ram.record(1))
    }

    @Test
    fun `FORGET keeps the last move and the party's last Surf`() {
        val one = record(0x11112222L, 25, intArrayOf(33, 0, 0, 0), intArrayOf(5, 0, 0, 0), intArrayOf(0, 0, 0, 0), 30, 30, 0)
        val surfer = record(0x55556666L, 7, intArrayOf(57, 33, 0, 0), intArrayOf(5, 5, 0, 0), intArrayOf(0, 0, 0, 0), 30, 30, 0)
        val ram = Ram(GEN4_HEARTGOLD_US, listOf(one, surfer))
        assertEquals(CenterResult.LAST_MOVE, DsCenter.forget(GameKind.HEARTGOLD, ram, free, 0, 0x11112222L, 0, 33))
        assertEquals(CenterResult.LAST_SURFER, DsCenter.forget(GameKind.HEARTGOLD, ram, free, 1, 0x55556666L, 0, 57))
        assertEquals(CenterResult.PARTY_CHANGED, DsCenter.forget(GameKind.HEARTGOLD, ram, free, 1, 0x1L, 1, 33))
        assertEquals(CenterResult.OK, DsCenter.forget(GameKind.HEARTGOLD, ram, free, 1, 0x55556666L, 0, 57, hmFree = true))
        assertArrayEquals(intArrayOf(33, 0, 0, 0), decodeGen4PartyMon(ram.record(1), 0)!!.moves)
    }

    @Test
    fun `a move moved with its PP and PP Ups, the record still decodes`() {
        run {
            val raw = record(0x0BADCAFEL, 25, intArrayOf(33, 45, 57, 98), intArrayOf(1, 2, 3, 4), intArrayOf(0, 1, 2, 3),
                hp = 10, maxHp = 54, status = 0)
            val ram = Ram(GEN4_HEARTGOLD_US, listOf(raw))
            assertEquals(MoveOrderResult.NOT_NOW, DsPartyOrder.reorderMoves(GameKind.HEARTGOLD, ram, free or GameField.MENU, 0, 0x0BADCAFEL, 0, 3))
            assertEquals(MoveOrderResult.CHANGED, DsPartyOrder.reorderMoves(GameKind.HEARTGOLD, ram, free, 0, 0x12345678L, 0, 3))
            assertEquals(MoveOrderResult.REORDERED, DsPartyOrder.reorderMoves(GameKind.HEARTGOLD, ram, free, 0, 0x0BADCAFEL, 0, 3))
            val mon = decodeGen4PartyMon(ram.record(0), 0)!!
            assertEquals(listOf(45, 57, 98, 33), mon.moves.toList())
            assertEquals(listOf(2, 3, 4, 1), mon.pp.toList())
            val o = DsCenter.open(ram.record(0), false)!!
            assertEquals(listOf(1, 2, 3, 0), (0 until 4).map { o.blocks[o.block('B') + 0x0C + it].toInt() })
            assertTrue(o.atRest)
        }
    }

    @Test
    fun `two Pokemon trade slots`() {
        val a = record(0x11112222L, 25, intArrayOf(33, 0, 0, 0), intArrayOf(5, 0, 0, 0), intArrayOf(0, 0, 0, 0), 7, 30, 0)
        val b = record(0x33334444L, 152, intArrayOf(45, 0, 0, 0), intArrayOf(9, 0, 0, 0), intArrayOf(0, 0, 0, 0), 20, 40, 0)
        val ram = Ram(GEN4_HEARTGOLD_US, listOf(a, b))
        assertEquals(PartySwapResult.FAILED, DsPartyOrder.swap(GameKind.HEARTGOLD, ram, free, 0, 1, 0x11112222L, 0x99999999L))
        assertEquals(PartySwapResult.SWAPPED, DsPartyOrder.swap(GameKind.HEARTGOLD, ram, free, 0, 1, 0x11112222L, 0x33334444L))
        val first = decodeGen4PartyMon(ram.record(0), 0)!!
        val second = decodeGen4PartyMon(ram.record(1), 0)!!
        assertEquals(152 to 20, first.species to first.hp)
        assertEquals(25 to 7, second.species to second.hp)
        assertTrue(DsCenter.atRest(GameKind.HEARTGOLD, ram::read))
    }

    /** The shared code's log lines while [body] runs. */
    private fun logged(body: () -> Unit): List<String> {
        val lines = mutableListOf<String>()
        val before = Logs.sink
        Logs.sink = Logs.Sink { tag, _, message, _ -> lines += "$tag $message" }
        try { body() } finally { Logs.sink = before }
        return lines
    }

    @Test
    fun `a swap writes both records before and after into the diagnostic log`() {
        val a = record(0x11112222L, 25, intArrayOf(33, 0, 0, 0), intArrayOf(5, 0, 0, 0), intArrayOf(0, 0, 0, 0), 7, 30, 0)
        val b = record(0x33334444L, 152, intArrayOf(45, 0, 0, 0), intArrayOf(9, 0, 0, 0), intArrayOf(0, 0, 0, 0), 20, 40, 0)
        val ram = Ram(GEN4_HEARTGOLD_US, listOf(a, b))
        val lines = logged { DsPartyOrder.swap(GameKind.HEARTGOLD, ram, free, 0, 1, 0x11112222L, 0x33334444L) }
        assertEquals(2, lines.size)
        assertTrue(lines.all { it.startsWith("pokedaisy/diag DS party swap (HEARTGOLD, slots 0 and 1 of 2)") })
        assertTrue(lines[0], "before: A pid 11112222" in lines[0] && "species 25, blocks encrypted" in lines[0] &&
            "B pid 33334444" in lines[0] && "species 152, blocks encrypted" in lines[0])
        assertTrue(lines[1], "after: A pid 33334444" in lines[1] && "species 152, blocks encrypted" in lines[1] &&
            "B pid 11112222" in lines[1] && "species 25, blocks encrypted" in lines[1])
    }

    @Test
    fun `a party slot that stops reading is written once, after a few samples`() {
        val good = record(0x55556666L, 25, intArrayOf(33, 0, 0, 0), intArrayOf(5, 0, 0, 0), intArrayOf(0, 0, 0, 0), 7, 30, 0)
        val bad = good.copyOf().also { it[6] = (it[6] + 1).toByte() }   // the checksum no longer adds up: a Bad Egg
        val lines = logged {
            DsPartyWatch.sample(3, good, 0, good.size, ok = true, gen5 = false)
            repeat(DsPartyWatch.BAD_SAMPLES * 3) { DsPartyWatch.sample(3, bad, 0, bad.size, ok = false, gen5 = false) }
        }
        assertEquals(1, lines.size)
        assertTrue(lines[0], lines[0].startsWith("pokedaisy/diag DS party: slot 3 doesn't read") && "pid 55556666" in lines[0] &&
            "doesn't add up" in lines[0])
        // The same Pokemon going bad again isn't written twice.
        assertEquals(0, logged {
            DsPartyWatch.sample(3, good, 0, good.size, ok = true, gen5 = false)
            repeat(DsPartyWatch.BAD_SAMPLES) { DsPartyWatch.sample(3, bad, 0, bad.size, ok = false, gen5 = false) }
        }.size)
    }
}
