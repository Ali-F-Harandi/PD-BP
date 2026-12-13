package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * The PC's items on Red / Blue / Yellow (GbPcItems.kt's [Gen1PcItems]): read from the fixtures, AddItemToInventory found
 * after RemoveItemFromInventory in the carts (skipped without them), and WITHDRAW / DEPOSIT on a stand-in game whose two
 * functions do what pokered's engine/items/inventory.asm does once the loop comes by again.
 */
class Gen1PcItemsTest {
    private val dir = File(File(RETAIL_ROM_DIR).parentFile, "gbc")

    @Test
    fun `the PC's items are read in every retail language, not on the hacks`() {
        romLanguage = 'E'
        for ((fixture, cfg) in listOf("red" to GEN1_RED, "blue" to GEN1_BLUE, "yellow" to GEN1_YELLOW, "red_de" to GEN1_RED_DE,
            "red_fr" to GEN1_RED_FR, "blue_it" to GEN1_BLUE_IT, "red_es" to GEN1_RED_ES, "yellow_de" to GEN1_YELLOW_DE,
            "yellow_fr" to GEN1_YELLOW_FR).filter { it.first in FixtureMemoryReader.keys() }.also { assumeTrue("no Gen 1 fixture", it.isNotEmpty()) }) {
            // Every fixture's PC holds the one item the game puts there (each one there is: not every language's is here).
            assertEquals(fixture, listOf(0x12 to 1), readGen1Telemetry(FixtureMemoryReader.load(fixture), cfg).pcItems?.map { it.itemId to it.quantity })
        }
        for (cfg in listOf(GEN1_PURE_RED, GEN1_YELLOW_LEGACY, GEN1_BROWN, GEN1_GREEN_LANDAR)) assertEquals(-1L, cfg.pcItems)
        // The PC's list is the bag's + 0x21D, the place the field's moves use.
        for (cfg in listOf(GEN1_RED, GEN1_YELLOW, GEN1_RED_DE, GEN1_YELLOW_DE)) assertEquals(cfg.bagCount + 0x21D, cfg.pcItems)
    }

    @Test
    fun `AddItemToInventory follows RemoveItemFromInventory in each cart, Yellow's too, each only its own`() {
        val carts = mapOf(
            GEN1_ITEM_CALLS_RED_BLUE_FR to listOf("Pokemon - Version Rouge (France) (SGB Enhanced).gb", "Pokemon - Version Bleue (France) (SGB Enhanced).gb"),
            GEN1_ITEM_CALLS_RED_IT to listOf("Pokemon - Versione Rossa (Italy) (SGB Enhanced).gb"),
            GEN1_ITEM_CALLS_BLUE_IT to listOf("Pokemon - Versione Blu (Italy) (SGB Enhanced).gb"),
            GEN1_ITEM_CALLS_RED_BLUE_ES to listOf("Pokemon - Edicion Roja (Spain) (SGB Enhanced).gb", "Pokemon - Edicion Azul (Spain) (SGB Enhanced).gb"),
            GEN1_ITEM_CALLS_RED_DE to listOf("Pokemon - Rote Edition (Germany) (SGB Enhanced).gb", "Pokemon - Blaue Edition (Germany) (SGB Enhanced).gb"),
            // Yellow's homecall goes through BankswitchCommon: AddItemToInventory is 0x10 after RemoveItemFromInventory there.
            GEN1_ITEM_CALLS_YELLOW to listOf("Pokemon - Yellow Version - Special Pikachu Edition (USA, Europe) (CGB+SGB Enhanced).gb"),
            GEN1_ITEM_CALLS_YELLOW_DE to listOf("Pokemon - Gelbe Edition - Special Pikachu Edition (Germany) (GBC,SGB Enhanced).gb"),
        ).mapKeys { (calls, _) -> Gen1PcItems(calls, calls.numBagItems + 0x21D) }
        var seen = 0
        for ((items, names) in carts) for (name in names) {
            val f = File(dir, name)
            if (!f.isFile) continue
            val rom = f.readBytes()
            for (other in carts.keys) assertEquals(name, other === items, other.codeMatches { off, len -> rom.copyOfRange(off.toInt(), (off + len).toInt()) })
            seen++
        }
        assumeTrue("no Red / Blue / Yellow cart", seen > 0)
    }

    /** Red's bag and PC in RAM, AddItemToInventory / RemoveItemFromInventory run when the loop comes by after the call. */
    private class FakeRed(val calls: Gen1ItemCalls = GEN1_ITEM_CALLS_RED) : GameCalls {
        val ram = HashMap<Long, Byte>()
        val box = calls.numBagItems + 0x21D
        private var pending: Pair<Int, Int>? = null
        var refuse = false
        /** The game turns down this call (1 = the first) and no other: the second half of a move. */
        var refuseCall = 0
        private var calls_ = 0

        fun put(addr: Long, vararg v: Int) = v.forEachIndexed { i, b -> ram[addr + i] = b.toByte() }
        fun u8(addr: Long) = (ram[addr] ?: 0).toInt() and 0xFF
        fun list(addr: Long, vararg pairs: Pair<Int, Int>) {
            put(addr, pairs.size)
            pairs.forEachIndexed { i, (id, q) -> put(addr + 1 + 2 * i, id, q) }
            put(addr + 1 + 2 * pairs.size, 0xFF)
        }
        fun read(addr: Long): List<Pair<Int, Int>> = (0 until u8(addr)).map { u8(addr + 1 + 2 * it) to u8(addr + 2 + 2 * it) }

        init { list(calls.numBagItems); list(box) }

        override fun call(fn: Long, a0: Int, a1: Int, a2: Int, a3: Int) = 0L
        override fun read(addr: Long, len: Int) = ByteArray(len) { ram[addr + it] ?: 0 }
        override fun write(addr: Long, bytes: ByteArray): Boolean { bytes.forEachIndexed { i, b -> ram[addr + i] = b }; return true }

        override fun gbCallAt(at: Int, fn: Int, a: Int, b: Int, hl: Int): Boolean {
            if (refuse || ++calls_ == refuseCall) return false
            pending?.let { (f, h) -> run(f, h) }
            pending = if (fn == calls.ret) null else fn to hl
            return true
        }

        private fun run(fn: Int, hl: Int) {
            val addr = hl.toLong()
            val l = read(addr).toMutableList()
            val q = u8(calls.itemQuantity)
            if (fn == calls.removeItem) {
                // RemoveItemFromInventory_: the place's quantity down, the slot gone at 0, whatever item it holds.
                val i = u8(calls.whichPokemon)
                if (l[i].second == q) l.removeAt(i) else l[i] = l[i].first to l[i].second - q
            } else {
                // AddItemToInventory_: the first stack of the item, past 99 a new one, nothing without a free slot.
                val item = u8(calls.game.curItem)
                val free = (if (addr == calls.numBagItems) 20 else 50) - l.size
                val i = l.indexOfFirst { it.first == item }
                when {
                    i >= 0 && l[i].second + q < 100 -> l[i] = item to l[i].second + q
                    free <= 0 -> return
                    i >= 0 -> { l += item to l[i].second + q - 99; l[i] = item to 99 }
                    else -> l += item to q
                }
            }
            list(addr, *l.toTypedArray())
        }
    }

    private val items = Gen1PcItems(GEN1_ITEM_CALLS_RED, GEN1_ITEM_CALLS_RED.numBagItems + 0x21D)

    @Test
    fun `WITHDRAW and DEPOSIT move the item's stack between the bag and the PC`() {
        val g = FakeRed()
        g.list(g.box, 0x14 to 5, 0x04 to 10, 0x14 to 3)
        g.list(GEN1_ITEM_CALLS_RED.numBagItems, 0x04 to 2)
        assertEquals(PcItemResult.MOVED, items.withdraw(g, 0x14, 2, stack = 1))
        assertEquals(listOf(0x14 to 5, 0x04 to 10, 0x14 to 1), g.read(g.box))
        assertEquals(listOf(0x04 to 2, 0x14 to 2), g.read(GEN1_ITEM_CALLS_RED.numBagItems))
        assertEquals(PcItemResult.MOVED, items.deposit(g, 0x04, 2, POCKET_ITEMS, stack = 0))
        assertEquals(listOf(0x14 to 2), g.read(GEN1_ITEM_CALLS_RED.numBagItems))
        assertEquals(listOf(0x14 to 5, 0x04 to 12, 0x14 to 1), g.read(g.box))
        assertTrue(items.deposits(POCKET_KEY_ITEMS))
    }

    @Test
    fun `a full bag, a full PC, a stack that's gone and a game that can't call keep everything`() {
        val g = FakeRed()
        g.list(GEN1_ITEM_CALLS_RED.numBagItems, *Array(20) { (0x20 + it) to 1 })
        g.list(g.box, 0x14 to 5)
        assertEquals(PcItemResult.PACK_FULL, items.withdraw(g, 0x14, 5, 0))
        assertEquals(listOf(0x14 to 5), g.read(g.box))
        g.list(g.box, *Array(50) { (0x60 + it) to 1 })
        assertEquals(PcItemResult.PC_FULL, items.deposit(g, 0x20, 1, POCKET_ITEMS, 0))
        assertEquals(20, g.read(GEN1_ITEM_CALLS_RED.numBagItems).size)
        assertEquals(PcItemResult.CHANGED, items.withdraw(g, 0x14, 1, 0))
        assertEquals(PcItemResult.CHANGED, items.deposit(g, 0x20, 2, POCKET_ITEMS, 0))
        val h = FakeRed().also { it.list(it.box, 0x14 to 1); it.refuse = true }
        assertEquals(PcItemResult.NOT_NOW, items.withdraw(h, 0x14, 1, 0))
        assertFalse(h.read(h.box).isEmpty())
    }

    @Test
    fun `a move whose second half doesn't take is undone, never the item in both`() {
        // The add (1) and its settle (2) run, the take (3) is turned down: the bag gives the item back.
        val g = FakeRed().also { it.list(it.box, 0x14 to 5); it.list(GEN1_ITEM_CALLS_RED.numBagItems, 0x04 to 2); it.refuseCall = 3 }
        assertEquals(PcItemResult.NOT_NOW, items.withdraw(g, 0x14, 2, 0))
        assertEquals(listOf(0x14 to 5), g.read(g.box))
        assertEquals(listOf(0x04 to 2), g.read(GEN1_ITEM_CALLS_RED.numBagItems))
        val h = FakeRed().also { it.list(it.box, 0x14 to 5); it.list(GEN1_ITEM_CALLS_RED.numBagItems, 0x04 to 2); it.refuseCall = 3 }
        assertEquals(PcItemResult.NOT_NOW, items.deposit(h, 0x04, 1, POCKET_ITEMS, 0))
        assertEquals(listOf(0x14 to 5), h.read(h.box))
        assertEquals(listOf(0x04 to 2), h.read(GEN1_ITEM_CALLS_RED.numBagItems))
    }
}
