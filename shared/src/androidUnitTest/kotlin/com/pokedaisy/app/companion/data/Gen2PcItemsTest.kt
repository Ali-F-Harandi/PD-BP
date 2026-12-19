package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * The PC's items on Crystal / Gold / Silver (GbPcItems.kt): read from the fixtures, ReceiveItem found right after TossItem
 * in every cart (skipped without them), and WITHDRAW / DEPOSIT on a stand-in game whose ReceiveItem / TossItem do what
 * pokecrystal's engine/items/items.asm does once the loop comes by again.
 */
class Gen2PcItemsTest {
    private val dir = File(File(RETAIL_ROM_DIR).parentFile, "gbc")

    @Test
    fun `the PC's items are read on Crystal and Gold, not on the hacks`() {
        activeGame = GameKind.CRYSTAL
        romLanguage = 'E'
        romGameCode = ""
        val crystal = readGen2Telemetry(FixtureMemoryReader.load("crystal"), GEN2_CRYSTAL).pcItems
        assertTrue("crystal: $crystal", crystal != null && crystal.all { it.quantity in 1..99 })
        activeGame = GameKind.GOLD
        val gold = readGen2Telemetry(FixtureMemoryReader.load("gold"), GEN2_GOLD).pcItems
        // The fixture's PC is empty (its POTION was taken out): an empty list, not null.
        assertEquals(emptyList<Pair<Int, Int>>(), gold?.map { it.itemId to it.quantity })
        for (cfg in listOf(GEN2_PRISM, GEN2_POLISHED_CRYSTAL, GEN2_CRYSTAL_CLEAR_V2_6_0, GEN2_CRYSTAL_LEGACY)) assertEquals(-1L, cfg.numPcItems)
        assertNull(GbField.forGame(GameKind.PRISM)?.pcItems)
    }

    @Test
    fun `ReceiveItem follows TossItem in every cart, each cart only its own`() {
        val carts = listOf(
            "Pokemon - Crystal Version (USA, Europe) (Rev 1).gbc" to GbField.Crystal,
            "Pokemon - Kristall-Edition (Germany).gbc" to GbField.CrystalDe,
            "Pokemon - Version Cristal (France).gbc" to GbField.CrystalFr,
            "Pokemon - Versione Cristallo (Italy).gbc" to GbField.CrystalIt,
            "Pokemon - Edicion Cristal (Spain).gbc" to GbField.CrystalEs,
            "Pokemon - Gold Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc" to GbField.Gold,
            "Pokemon - Silver Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc" to GbField.Silver,
            "Pokemon - Goldene Edition (Germany) (SGB Enhanced) (GB Compatible).gbc" to GbField.GoldDe,
            "Pokemon - Silberne Edition (Germany) (SGB Enhanced) (GB Compatible).gbc" to GbField.SilverDe,
            "Pokemon - Version Or (France) (SGB Enhanced).gbc" to GbField.GoldFr,
            "Pokemon - Version Argent (France) (SGB Enhanced).gbc" to GbField.SilverFr,
            "Pokemon - Versione Oro (Italy) (SGB Enhanced).gbc" to GbField.GoldIt,
            "Pokemon - Versione Argento (Italy) (SGB Enhanced).gbc" to GbField.SilverIt,
            "Pokemon - Edicion Oro (Spain) (SGB Enhanced).gbc" to GbField.GoldEs,
            "Pokemon - Edicion Plata (Spain) (SGB Enhanced).gbc" to GbField.SilverEs,
        ).map { (name, field) -> File(dir, name) to field.pcItems!! }
        assumeTrue("no Gen 2 cart", carts.any { it.first.isFile })
        for ((f, items) in carts) if (f.isFile) {
            val rom = f.readBytes()
            val read = { off: Long, len: Int -> rom.copyOfRange(off.toInt(), (off + len).toInt()) }
            assertTrue(f.name, items.codeMatches(read))
            for ((_, other) in carts) if (other !== items) assertFalse("${f.name}: another cart's", other.codeMatches(read))
        }
    }

    /** Crystal's bag and PC in RAM, its ReceiveItem / TossItem run when the loop comes by after the call. */
    private class FakeCrystal(val cfg: Gen2Config = GEN2_CRYSTAL, val calls: Gen2ItemCalls = GEN2_ITEM_CALLS_CRYSTAL) : GameCalls {
        val ram = HashMap<Long, Byte>()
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

        init {
            list(cfg.numItems); list(cfg.numBalls); list(cfg.numPcItems); put(cfg.numKeyItems, 0, 0xFF)
        }

        override fun call(fn: Long, a0: Int, a1: Int, a2: Int, a3: Int) = 0L
        override fun read(addr: Long, len: Int) = ByteArray(len) { ram[addr + it] ?: 0 }
        override fun write(addr: Long, bytes: ByteArray): Boolean { bytes.forEachIndexed { i, b -> ram[addr + i] = b }; return true }

        override fun gbCallAt(at: Int, fn: Int, a: Int, b: Int, hl: Int): Boolean {
            if (refuse || ++calls_ == refuseCall) return false
            pending?.let { (f, h) -> run(f, h) }
            pending = if (fn == 0x0015) null else fn to hl
            return true
        }

        private val item get() = u8(calls.curItem)
        private val change get() = u8(calls.quantityChange)
        private val index get() = u8(calls.curItem + 1)
        private fun lo(addr: Long) = (addr and 0xFFFF).toInt()

        private fun run(fn: Int, hl: Int) {
            val receive = fn == calls.tossItem + 0x13
            val pocket = when {
                hl != lo(cfg.numItems) -> hl.toLong() or (cfg.numPcItems and 0xFFFF0000L)
                item in KEYS -> cfg.numKeyItems
                item in BALLS -> cfg.numBalls
                else -> cfg.numItems
            }
            if (pocket == cfg.numKeyItems) {
                val keys = (0 until u8(pocket)).map { u8(pocket + 1 + it) }.toMutableList()
                if (receive) { if (keys.size < cfg.keyItemsMax) keys += item } else keys.remove(item)
                put(pocket, keys.size, *keys.toIntArray(), 0xFF)
                return
            }
            val max = when (pocket) { cfg.numPcItems -> 50; cfg.numBalls -> 12; else -> 20 }
            val l = read(pocket).toMutableList()
            if (receive) {
                // PutItemInPocket: room in the stacks there, else a new stack while the pocket has room.
                val room = l.filter { it.first == item }.sumOf { 99 - it.second }
                if (room < change && l.size >= max) return
                var left = change
                for (i in l.indices) if (l[i].first == item && left > 0) {
                    val add = minOf(left, 99 - l[i].second); l[i] = item to l[i].second + add; left -= add
                }
                if (left > 0) l += item to left
            } else {
                // RemoveItemFromPocket: the index hint if it holds the item, else the first stack of it.
                val i = if (index < l.size && l[index].first == item) index else l.indexOfFirst { it.first == item }
                if (i < 0 || l[i].second < change) return
                if (l[i].second == change) l.removeAt(i) else l[i] = item to l[i].second - change
            }
            list(pocket, *l.toTypedArray())
        }
        companion object {
            val KEYS = setOf(0x07)          // BICYCLE
            val BALLS = setOf(0x05, 0x04)   // POKé BALL, GREAT BALL
        }
    }

    private val items get() = GbField.Crystal.pcItems!!

    @Test
    fun `WITHDRAW takes from the PC's stack and puts it in the item's pocket`() {
        val g = FakeCrystal()
        g.list(GEN2_CRYSTAL.numPcItems, 0x12 to 5, 0x05 to 10, 0x12 to 3)
        assertEquals(PcItemResult.MOVED, items.withdraw(g, 0x12, 2, stack = 1))
        assertEquals(listOf(0x12 to 5, 0x05 to 10, 0x12 to 1), g.read(GEN2_CRYSTAL.numPcItems))
        assertEquals(listOf(0x12 to 2), g.read(GEN2_CRYSTAL.numItems))
        assertEquals(PcItemResult.MOVED, items.withdraw(g, 0x05, 10, stack = 0))
        assertEquals(listOf(0x05 to 10), g.read(GEN2_CRYSTAL.numBalls))
        assertEquals(listOf(0x12 to 5, 0x12 to 1), g.read(GEN2_CRYSTAL.numPcItems))
    }

    @Test
    fun `a full bag keeps the PC as it was`() {
        val g = FakeCrystal()
        g.list(GEN2_CRYSTAL.numItems, *Array(20) { (0x20 + it) to 1 })
        g.list(GEN2_CRYSTAL.numPcItems, 0x12 to 5)
        assertEquals(PcItemResult.PACK_FULL, items.withdraw(g, 0x12, 5, 0))
        assertEquals(listOf(0x12 to 5), g.read(GEN2_CRYSTAL.numPcItems))
    }

    @Test
    fun `DEPOSIT puts it in the PC, from its own pocket, key items one at a time`() {
        val g = FakeCrystal()
        g.list(GEN2_CRYSTAL.numItems, 0x12 to 99, 0x12 to 4)
        g.put(GEN2_CRYSTAL.numKeyItems, 1, 0x07, 0xFF)
        assertEquals(PcItemResult.MOVED, items.deposit(g, 0x12, 4, POCKET_ITEMS, stack = 1))
        assertEquals(listOf(0x12 to 99), g.read(GEN2_CRYSTAL.numItems))
        assertEquals(listOf(0x12 to 4), g.read(GEN2_CRYSTAL.numPcItems))
        assertEquals(PcItemResult.MOVED, items.deposit(g, 0x07, 1, POCKET_KEY_ITEMS, stack = 0))
        assertEquals(0, g.u8(GEN2_CRYSTAL.numKeyItems))
        assertEquals(listOf(0x12 to 4, 0x07 to 1), g.read(GEN2_CRYSTAL.numPcItems))
        assertEquals(PcItemResult.FAILED, items.deposit(g, 0x07, 2, POCKET_KEY_ITEMS, 0))
        assertFalse(items.deposits(POCKET_TM_HM))
    }

    @Test
    fun `a full PC, a stack that's gone and a game that can't call keep everything`() {
        val g = FakeCrystal()
        g.list(GEN2_CRYSTAL.numPcItems, *Array(50) { (0x20 + it) to 1 })
        g.list(GEN2_CRYSTAL.numItems, 0x12 to 3)
        assertEquals(PcItemResult.PC_FULL, items.deposit(g, 0x12, 1, POCKET_ITEMS, 0))
        assertEquals(listOf(0x12 to 3), g.read(GEN2_CRYSTAL.numItems))
        assertEquals(PcItemResult.CHANGED, items.deposit(g, 0x12, 1, POCKET_ITEMS, 1))
        assertEquals(PcItemResult.CHANGED, items.withdraw(g, 0x12, 1, 0))
        val h = FakeCrystal().also { it.list(GEN2_CRYSTAL.numPcItems, 0x12 to 1); it.refuse = true }
        assertEquals(PcItemResult.NOT_NOW, items.withdraw(h, 0x12, 1, 0))
        assertEquals(listOf(0x12 to 1), h.read(GEN2_CRYSTAL.numPcItems))
    }

    @Test
    fun `a move whose second half doesn't take is undone, never the item in both`() {
        // ReceiveItem (1) and its settle (2) run, TossItem (3) is turned down: the list that got it tosses it again.
        val g = FakeCrystal().also { it.list(GEN2_CRYSTAL.numPcItems, 0x12 to 5); it.list(GEN2_CRYSTAL.numItems, 0x12 to 1); it.refuseCall = 3 }
        assertEquals(PcItemResult.NOT_NOW, items.withdraw(g, 0x12, 2, 0))
        assertEquals(listOf(0x12 to 5), g.read(GEN2_CRYSTAL.numPcItems))
        assertEquals(listOf(0x12 to 1), g.read(GEN2_CRYSTAL.numItems))
        val h = FakeCrystal().also { it.list(GEN2_CRYSTAL.numItems, 0x12 to 4); it.list(GEN2_CRYSTAL.numPcItems, 0x12 to 1); it.refuseCall = 3 }
        assertEquals(PcItemResult.NOT_NOW, items.deposit(h, 0x12, 4, POCKET_ITEMS, 0))
        assertEquals(listOf(0x12 to 4), h.read(GEN2_CRYSTAL.numItems))
        assertEquals(listOf(0x12 to 1), h.read(GEN2_CRYSTAL.numPcItems))
    }
}
