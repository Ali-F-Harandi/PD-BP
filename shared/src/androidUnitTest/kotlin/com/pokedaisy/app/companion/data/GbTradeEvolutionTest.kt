package com.pokedaisy.app.companion.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * TRADE EVOLUTIONS on the Game Boy (GbTradeEvolution.kt): each cart has its own config's code (skipped without the carts),
 * the right party Pokémon get EVOLVE, and the helper / script bytes stay as they are.
 */
class GbTradeEvolutionTest {
    private val dir = File(File(RETAIL_ROM_DIR).parentFile, "gbc")
    private val yellowName = "Pokemon - Yellow Version - Special Pikachu Edition (USA, Europe) (CGB+SGB Enhanced).gb"
    private val crystalNames = listOf(
        "Pokemon - Crystal Version (USA, Europe) (Rev 1).gbc",
        "Pokemon - Crystal Version (USA).gbc",
        "Pokemon - Crystal Version (Australia).gbc",
    )

    private fun romOf(name: String): ByteArray {
        val f = File(dir, name)
        assumeTrue("$name not on this machine", f.isFile)
        return f.readBytes()
    }

    private fun GbTradeEvo.matches(rom: ByteArray) = signatures.all { (off, hex) ->
        val want = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        off + want.size <= rom.size && rom.copyOfRange(off.toInt(), off.toInt() + want.size).contentEquals(want)
    }

    /** 64 KB of bus, plus Color WRAM bank 1 at (1 << 16) | D000-DFFF, and a cart. */
    private class Memory(val rom: ByteArray) : GameCalls {
        val bus = ByteArray(0x10000)
        val bank1 = ByteArray(0x1000)
        var calledAt: List<Int>? = null
        private fun at(addr: Long): Pair<ByteArray, Int> =
            if (addr >= 0x10000) bank1 to (addr and 0xFFFF).toInt() - 0xD000 else bus to addr.toInt()
        operator fun get(addr: Long) = at(addr).let { (m, i) -> m[i].toInt() and 0xFF }
        operator fun set(addr: Long, v: Int) = at(addr).let { (m, i) -> m[i] = v.toByte() }
        override fun call(fn: Long, a0: Int, a1: Int, a2: Int, a3: Int) = -1L
        override fun read(addr: Long, len: Int) = ByteArray(len) { get(addr + it).toByte() }
        override fun write(addr: Long, bytes: ByteArray): Boolean { bytes.forEachIndexed { i, b -> set(addr + i, b.toInt()) }; return true }
        override fun rom(off: Long, len: Int) = rom.copyOfRange(off.toInt(), off.toInt() + len)
        override fun gbCallAt(at: Int, fn: Int, a: Int, b: Int, hl: Int): Boolean { calledAt = listOf(at, fn, a, b, hl); return true }
    }

    private val redName = "Pokemon - Red Version (USA, Europe) (SGB Enhanced).gb"
    private val blueName = "Pokemon - Blue Version (USA, Europe) (SGB Enhanced).gb"
    private val goldName = "Pokemon - Gold Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc"
    private val silverName = "Pokemon - Silver Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc"

    /** Every config against every cart here: each cart has its own config's code and no other's. */
    @Test
    fun `each cart has its own config's code, and no other's`() {
        val carts = listOf(yellowName to GB_TRADE_EVO_YELLOW, redName to GB_TRADE_EVO_RED_BLUE, blueName to GB_TRADE_EVO_RED_BLUE,
            goldName to GB_TRADE_EVO_GOLD_SILVER, silverName to GB_TRADE_EVO_GOLD_SILVER) + crystalNames.map { it to GB_TRADE_EVO_CRYSTAL }
        val configs = listOf(GB_TRADE_EVO_YELLOW, GB_TRADE_EVO_RED_BLUE, GB_TRADE_EVO_GOLD_SILVER, GB_TRADE_EVO_CRYSTAL)
        var checked = 0
        for ((name, own) in carts) {
            val rom = File(dir, name).takeIf { it.isFile }?.readBytes() ?: continue
            for (cfg in configs) assertEquals("$name / ${configs.indexOf(cfg)}", cfg === own, cfg.matches(rom))
            checked++
        }
        assumeTrue("no cart on this machine", checked > 0)
    }

    @Test
    fun `the code is in Yellow and every Crystal release, and in no other game`() {
        val yellow = romOf(yellowName)
        assertTrue(GB_TRADE_EVO_YELLOW.matches(yellow))
        assertFalse(GB_TRADE_EVO_CRYSTAL.matches(yellow))
        var crystals = 0
        for (name in crystalNames) {
            val rom = File(dir, name).takeIf { it.isFile }?.readBytes() ?: continue
            assertTrue(name, GB_TRADE_EVO_CRYSTAL.matches(rom))
            assertFalse(name, GB_TRADE_EVO_YELLOW.matches(rom))
            crystals++
        }
        assumeTrue("no Crystal cart on this machine", crystals > 0)
        // Neither Yellow's nor Crystal's code in the German Yellow, Red or Gold (each has its own config), where they're here.
        for (name in listOf(
            "Pokemon - Gelbe Edition - Special Pikachu Edition (Germany) (GBC,SGB Enhanced).gb",
            "Pokemon - Red Version (USA, Europe) (SGB Enhanced).gb",
            "Pokemon - Gold Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc",
        )) {
            val rom = File(dir, name).takeIf { it.isFile }?.readBytes() ?: continue
            assertFalse(name, GB_TRADE_EVO_YELLOW.matches(rom))
            assertFalse(name, GB_TRADE_EVO_CRYSTAL.matches(rom))
        }
    }

    /** Yellow's party_struct: species +0 (internal), OT ID +12, DVs +27, level +0x21; wPartyMon1 = wPartyCount + 8. */
    private fun Memory.gen1Mon(slot: Int, internal: Int, level: Int, otId: Int = 0x1234, dvs: Int = 0xABCD) {
        val base = 0xD162L + 8 + slot * 44
        this[0xD163L + slot] = internal
        this[base] = internal
        this[base + 12] = otId shr 8; this[base + 13] = otId and 0xFF
        this[base + 27] = dvs shr 8; this[base + 28] = dvs and 0xFF
        this[base + 0x21] = level
    }

    @Test
    fun `Yellow - KADABRA, GRAVELER, MACHOKE and HAUNTER get EVOLVE, nothing else`() {
        val m = Memory(romOf(yellowName)).also { GB_FIELD_YELLOW.standOnMap(it) }
        // KADABRA $26, MANKEY $39, GRAVELER $27, PIKACHU $54, HAUNTER $93, MACHOKE $29.
        listOf(0x26, 0x39, 0x27, 0x54, 0x93, 0x29).forEachIndexed { i, s -> m.gen1Mon(i, s, 30, dvs = 0x1000 + i) }
        m[0xD162L] = 6
        val targets = GB_FIELD_YELLOW.tradeTargets(m)
        val key = { slot: Int -> gen1MonKey(m.read(0xD16AL + slot * 44, 44), 0) }
        assertEquals(mapOf(key(0) to 65, key(2) to 76, key(4) to 94, key(5) to 68), targets)
    }

    @Test
    fun `Yellow - the helper's bytes, called from the overworld loop`() {
        val m = Memory(romOf(yellowName)).also { GB_FIELD_YELLOW.standOnMap(it) }
        m.gen1Mon(0, 0x39, 20); m.gen1Mon(1, 0x26, 20)
        m[0xD162L] = 2
        val key = gen1MonKey(m.read(0xD16AL + 44, 44), 0)
        assertEquals(TradeEvoResult.MOVED, GB_FIELD_YELLOW.tradeEvolve(0, key, m))
        assertEquals(TradeEvoResult.EVOLVING, GB_FIELD_YELLOW.tradeEvolve(1, key, m))
        assertEquals(listOf(0x0248, 0xD953, 0, 0, 0), m.calledAt)
        val tested = ("F0 B8 F5 3E 01 E0 8C 06 01 21 0E 6F CD 84 3E CD EC 36 3E 01 EA 91 CF 3E 01 EA D4 CC 3E 32 EA 2A D1 " +
            "06 0E 21 B8 6D CD 84 3E AF EA 2A D1 EA D4 CC CD 6B 21 CD DD 16 06 1C 21 36 5D CD 84 3E 06 03 21 59 6D CD 84 3E C3 D8 28")
            .split(' ').map { it.toInt(16).toByte() }.toByteArray()
        assertArrayEquals(tested, m.read(0xD953L, tested.size))
        // Not on a free field (a step under way): nothing written, nothing called.
        m.calledAt = null
        m[0xCFC4L] = 1
        assertEquals(TradeEvoResult.NOT_NOW, GB_FIELD_YELLOW.tradeEvolve(1, key, m))
        assertNull(m.calledAt)
    }

    @Test
    fun `Red - KADABRA gets EVOLVE, and the helper at Red's addresses`() {
        val m = Memory(romOf(redName)).also { GB_FIELD_RED_BLUE.standOnMap(it) }
        // Red's RAM is Yellow's + 1: wPartyCount D163.
        fun mon(slot: Int, internal: Int) {
            val base = 0xD163L + 8 + slot * 44
            m[0xD164L + slot] = internal; m[base] = internal; m[base + 0x21] = 25; m[base + 28] = slot
        }
        mon(0, 0x39); mon(1, 0x26)
        m[0xD163L] = 2
        val key = gen1MonKey(m.read(0xD16BL + 44, 44), 0)
        assertEquals(mapOf(key to 65), GB_FIELD_RED_BLUE.tradeTargets(m))
        assertEquals(TradeEvoResult.EVOLVING, GB_FIELD_RED_BLUE.tradeEvolve(1, key, m))
        assertEquals(listOf(0x0405, 0xD954, 0, 0, 0), m.calledAt)
        val tested = ("F0 B8 F5 3E 01 E0 8C 06 01 21 96 70 CD D6 35 CD F4 36 3E 01 EA 92 CF 3E 01 EA D4 CC 3E 32 EA 2B D1 " +
            "06 0E 21 0E 6D CD D6 35 AF EA 2B D1 EA D4 CC CD 07 23 CD 0F 19 06 1C 21 A2 5C CD D6 35 06 03 21 DC 6E CD D6 35 C3 E8 29")
            .split(' ').map { it.toInt(16).toByte() }.toByteArray()
        assertArrayEquals(tested, m.read(0xD954L, tested.size))
    }

    @Test
    fun `Gold - METAL COAT ONIX gets EVOLVE, and the queued script`() {
        val m = Memory(romOf(goldName)).also { GbField.Gold.standOnMap(it) }
        // Gold / Silver's party: wPartyCount DA22, wPartyMon1 DA2A (WRAM bank 1); the struct is Crystal's.
        fun mon(slot: Int, species: Int, item: Int) {
            val base = wramx(1, 0xDA2A) + slot * 0x30
            m[wramx(1, 0xDA23) + slot] = species; m[base] = species; m[base + 1] = item; m[base + 22] = slot
        }
        mon(0, 95, 0x70); mon(1, 95, 0x8F)
        m[wramx(1, 0xDA22)] = 2
        val key = gen2MonKey(m.read(wramx(1, 0xDA2A) + 0x30, 0x30), 0)
        assertEquals(mapOf(key to 208), GbField.Gold.tradeTargets(m))
        assertEquals(TradeEvoResult.EVOLVING, GbField.Gold.tradeEvolve(1, key, m))
        val tested = "47 1B 05 D0 01 1B 42 D0 02 0E 10 DB 61 1B 42 D0 00 7A 90".split(' ').map { it.toInt(16).toByte() }.toByteArray()
        assertArrayEquals(tested, m.read(0xC1D9L, tested.size))
        assertArrayEquals(byteArrayOf(1, 1, 0xD9.toByte(), 0xC1.toByte()), m.read(wramx(1, 0xD183), 4))
    }

    /** Crystal's party_struct: species +0, item +1, OT ID +6, DVs +21, level +0x1F; wPartyCount DCD7 (WRAM bank 1). */
    private fun Memory.gen2Mon(slot: Int, species: Int, item: Int, listed: Int = species) {
        val base = wramx(1, 0xDCDF) + slot * 0x30
        this[wramx(1, 0xDCD8) + slot] = listed
        this[base] = species
        this[base + 1] = item
        this[base + 6] = 0x12; this[base + 7] = slot
        this[base + 21] = 0xA0; this[base + 22] = slot
        this[base + 0x1F] = 30
    }

    private fun crystal(): Memory {
        val rom = crystalNames.firstNotNullOfOrNull { File(dir, it).takeIf { f -> f.isFile } }
        assumeTrue("no Crystal cart on this machine", rom != null)
        return Memory(rom!!.readBytes()).also { GbField.Crystal.standOnMap(it) }
    }

    @Test
    fun `Crystal - the item rules of a trade - METAL COAT yes, nothing or an Everstone no - and eggs skipped`() {
        val m = crystal()
        m.gen2Mon(0, 95, 0x8F)                 // ONIX holding a METAL COAT
        m.gen2Mon(1, 95, 0x00)                 // ONIX holding nothing
        m.gen2Mon(2, 95, 0x70)                 // ONIX holding an Everstone
        m.gen2Mon(3, 64, 0x00)                 // KADABRA
        m.gen2Mon(4, 64, 0x70)                 // KADABRA holding an Everstone
        m.gen2Mon(5, 64, 0x00, listed = 0xFD)  // an egg
        m[wramx(1, 0xDCD7)] = 6
        val key = { slot: Int -> gen2MonKey(m.read(wramx(1, 0xDCDF) + slot * 0x30, 0x30), 0) }
        assertEquals(mapOf(key(0) to 208, key(3) to 65), GbField.Crystal.tradeTargets(m))
    }

    @Test
    fun `Crystal - the queued script`() {
        val m = crystal()
        m.gen2Mon(0, 92, 0); m.gen2Mon(1, 95, 0x8F)
        m[wramx(1, 0xDCD7)] = 2
        val key = gen2MonKey(m.read(wramx(1, 0xDCDF) + 0x30, 0x30), 0)
        assertEquals(TradeEvoResult.NO_EVOLUTION, GbField.Crystal.tradeEvolve(0, gen2MonKey(m.read(wramx(1, 0xDCDF), 0x30), 0), m))
        assertEquals(TradeEvoResult.EVOLVING, GbField.Crystal.tradeEvolve(1, key, m))
        val tested = "47 1B 09 D1 01 1B DC C2 02 0E 10 D8 61 1B DC C2 00 7B 91".split(' ').map { it.toInt(16).toByte() }.toByteArray()
        assertArrayEquals(tested, m.read(0xCFD8L, tested.size))
        // wMapReentryScriptQueueFlag set, then the bank and address.
        assertArrayEquals(byteArrayOf(1, 1, 0xD8.toByte(), 0xCF.toByte()), m.read(wramx(1, 0xD45C), 4))
        // The queue is busy now: a second one waits.
        assertEquals(TradeEvoResult.NOT_NOW, GbField.Crystal.tradeEvolve(1, key, m))
    }
}
