package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** GIVE / TAKE on Gold, Silver and Crystal ([Gen2ItemCalls.give] / [Gen2ItemCalls.take]) over a bag whose TossItem and
 * ReceiveItem are played here: what's held and what the pockets hold after each. */
class Gen2GiveTakeTest {
    private val calls = GEN2_ITEM_CALLS_CRYSTAL
    private val cfg = GEN2_CRYSTAL

    /** A party of one, its ITEMS pocket [items] (id to count); [full] = no new slot. [settles] = the loop comes by again. */
    private inner class Game(held: Int, val items: MutableMap<Int, Int>, val full: Boolean = false, val settles: Boolean = true) : GameCalls {
        val mem = HashMap<Long, Byte>()
        private var running: (() -> Unit)? = null
        val tms = HashMap<Int, Int>()

        init {
            write(cfg.partyCount, byteArrayOf(1, 25, -1))
            write(cfg.partyMons, byteArrayOf(25, held.toByte()))
            bag()
        }

        private fun bag() {
            write(cfg.numItems, byteArrayOf(items.size.toByte()) + items.flatMap { listOf(it.key.toByte(), it.value.toByte()) } + (-1).toByte())
            for ((tm, n) in tms) write(cfg.tmsHms + tm, byteArrayOf(n.toByte()))
        }

        override fun call(fn: Long, a0: Int, a1: Int, a2: Int, a3: Int) = 0L
        override fun read(addr: Long, len: Int) = ByteArray(len) { mem[addr + it] ?: 0 }
        override fun write(addr: Long, bytes: ByteArray): Boolean { bytes.forEachIndexed { i, b -> mem[addr + i] = b }; return true }
        override fun gbCallAt(at: Int, fn: Int, a: Int, b: Int, hl: Int): Boolean {
            // What was set up last runs as the loop goes on.
            running?.invoke(); running = null
            val item = { mem.getValue(calls.curItem).toInt() and 0xFF }
            when (fn) {
                calls.tossItem -> running = { items[item()]?.let { n -> if (n > 1) items[item()] = n - 1 else items.remove(item()) }; bag() }
                calls.receiveItem -> running = {
                    val id = item(); val tm = Gen2ItemCalls.TM_ITEMS.indexOf(id)
                    if (tm >= 0) tms[tm] = (tms[tm] ?: 0) + 1 else if (id in items || !full) items[id] = (items[id] ?: 0) + 1
                    bag()
                }
                else -> return settles
            }
            return true
        }

        val target get() = PartyTarget(0, gen2MonKey(read(cfg.partyMons, 0x30), 0), held, SlotVerdict.OK)
        val held get() = mem.getValue(cfg.partyMons + 1).toInt() and 0xFF
    }

    @Test
    fun `GIVE swaps what it held into the bag, and a full bag changes nothing`() {
        val g = Game(held = 0x12, items = mutableMapOf(0x11 to 2))
        assertEquals(ItemUseResult.GIVEN, calls.give(g, cfg, 0x11, g.target).result)
        assertEquals(0x11, g.held); assertEquals(mapOf(0x11 to 1, 0x12 to 1), g.items)

        val f = Game(held = 0x12, items = mutableMapOf(0x11 to 2), full = true)
        assertEquals(ItemUseResult.BAG_FULL, calls.give(f, cfg, 0x11, f.target).result)
        assertEquals(0x12, f.held); assertEquals(mapOf(0x11 to 2), f.items)
    }

    @Test
    fun `TAKE moves it into the bag, a TM held from a trade with Gen 1 into the TM pocket once`() {
        val g = Game(held = 0x12, items = mutableMapOf())
        assertEquals(ItemUseResult.TAKEN, calls.take(g, cfg, g.target).result)
        assertEquals(0, g.held); assertEquals(mapOf(0x12 to 1), g.items)

        val tm = Game(held = 200, items = mutableMapOf())
        assertEquals(ItemUseResult.TAKEN, calls.take(tm, cfg, tm.target).result)
        assertEquals(0, tm.held); assertEquals(mapOf(Gen2ItemCalls.TM_ITEMS.indexOf(200) to 1), tm.tms)
    }

    @Test
    fun `the loop not coming by again still ends with the item in one place`() {
        val g = Game(held = 0, items = mutableMapOf(0x11 to 1), settles = false)
        assertEquals(ItemUseResult.GIVEN, calls.give(g, cfg, 0x11, g.target).result)
        assertEquals(0x11, g.held); assertEquals(emptyMap<Int, Int>(), g.items)
    }
}
