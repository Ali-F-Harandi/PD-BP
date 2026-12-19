package com.pokedaisy.app.companion.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** WILD PIN on the Game Boy ([GbWildPin]): the slots each generation pins, from the carts, and the frames that keep them. */
class GbWildPinTest {
    private val base = File(RETAIL_ROM_DIR).parentFile
    private fun rom(vararg names: String) = names.firstNotNullOfOrNull { n ->
        listOf("gbc", "gb").map { File(File(base, it), n) }.firstOrNull { it.isFile }?.readBytes()
    }
    private val crystal = arrayOf("Pokemon - Crystal Version (USA, Europe) (Rev 1).gbc", "Pokemon - Crystal Version (USA, Europe) (Rev A).gbc",
        "Pokemon - Crystal Version (USA, Europe).gbc")
    private val gold = arrayOf("Pokemon - Gold Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc", "Pokemon - Gold Version (USA, Europe) (SGB Enhanced).gbc")
    private val red = arrayOf("Pokemon - Red Version (USA, Europe) (SGB Enhanced).gb")

    private fun pairs(b: ByteArray) = (0 until b.size / 2).map { (b[2 * it].toInt() and 0xFF) to (b[2 * it + 1].toInt() and 0xFF) }
    private fun applied(rom: ByteArray, p: InstantText.Patch) = rom.copyOf().also { r ->
        p.writes.forEach { w ->
            val at = (w.addr - GbGamePatches.TAG).toInt()
            assertArrayEquals(w.expect, r.copyOfRange(at, at + w.expect.size))
            w.value.copyInto(r, at)
        }
    }

    @Test
    fun `Gen 2 - Route 29's grass, every time of day, the species' own levels`() {
        val r = rom(*crystal) ?: return assumeTrue(false)
        val at = GbWildPin.gen2Record(r, 24, 3, water = false)!!
        // HOPPIP (187) only by day, at Lv 3: the night's slots take those levels too.
        val plan = GbWildPin.gen2(r, 24, 3, WildPin.Method.LAND, 187, activeGen2.battleMode)!!
        val out = applied(r, plan.rom!!)
        assertEquals(List(21) { 3 to 187 }, pairs(out.copyOfRange(at + 5, at + 47)))
        assertArrayEquals(r.copyOfRange(at, at + 5), out.copyOfRange(at, at + 5))   // the map and its rates kept
        // RATTATA (19): morning / day's one slot at 2, the night's 2, 3, 2 in turn.
        val rat = pairs(applied(r, GbWildPin.gen2(r, 24, 3, WildPin.Method.LAND, 19, 0)!!.rom!!).copyOfRange(at + 5, at + 47))
        assertEquals(List(14) { 2 to 19 } + listOf(2, 3, 2, 2, 3, 2, 2).map { it to 19 }, rat)
        assertNull(GbWildPin.gen2(r, 24, 3, WildPin.Method.LAND, 150, 0))   // not on the map
        assertNull(GbWildPin.gen2(r, 24, 3, WildPin.Method.FISHING, 19, 0))
    }

    @Test
    fun `Gen 2 - Route 30's water, in Crystal and Gold`() {
        var seen = 0
        for (names in listOf(crystal, gold)) {
            val r = rom(*names) ?: continue
            seen++
            val at = GbWildPin.gen2Record(r, 26, 1, water = true)!!
            assertEquals(listOf(20 to 60, 15 to 60, 20 to 61), pairs(r.copyOfRange(at + 3, at + 9)))
            val out = applied(r, GbWildPin.gen2(r, 26, 1, WildPin.Method.WATER, 61, 0)!!.rom!!)
            assertEquals(List(3) { 20 to 61 }, pairs(out.copyOfRange(at + 3, at + 9)))
        }
        assumeTrue(seen > 0)
    }

    @Test
    fun `Gen 1 - Route 1's grass into wGrassMons, kept and put back by the frames`() {
        val r = rom(*red) ?: return assumeTrue(false)
        val field = GB_FIELD_RED_BLUE
        val read = { off: Long, len: Int -> r.copyOfRange(off.toInt(), off.toInt() + len) }
        val plan = GbWildPin.gen1(field, read, 0x0C, WildPin.Method.LAND, 16)!!   // PIDGEY, internal 0x24
        val ram = plan.ram!!
        assertEquals(0xD888L, ram.at)
        assertEquals(listOf(3, 2, 3, 3, 4, 5).let { l -> List(10) { l[it % l.size] to 0x24 } }, pairs(ram.pinned))
        assertNull(GbWildPin.gen1(field, read, 0x0C, WildPin.Method.WATER, 16))   // Route 1 has no water slots
        assertNull(GbWildPin.gen1(field, read, 0x0C, WildPin.Method.LAND, 150))

        // The frames: in on the map, kept through a reload, out at the wild battle and back to the map's own.
        val mem = HashMap<Long, Byte>()
        fun put(a: Long, b: ByteArray) = b.forEachIndexed { i, v -> mem[a + i] = v }
        val g = object : GameCalls {
            override fun call(fn: Long, a0: Int, a1: Int, a2: Int, a3: Int) = 0L
            override fun read(addr: Long, len: Int) = ByteArray(len) { mem[addr + it] ?: 0.toByte() }
            override fun write(addr: Long, bytes: ByteArray): Boolean { put(addr, bytes); return true }
            override fun rom(off: Long, len: Int) = read(off, len)
        }
        put(0xD35E, byteArrayOf(0x0C)); put(ram.at, ram.original)
        val run = GbWildPin.Runner()
        run.select(plan)
        assertNull(run.frame(g)); assertArrayEquals(ram.pinned, g.read(ram.at, 20))
        put(ram.at, ram.original); run.frame(g); assertArrayEquals(ram.pinned, g.read(ram.at, 20))
        put(0xD057, byteArrayOf(1))                                       // wIsInBattle: a wild battle
        assertEquals(plan, run.frame(g)); assertArrayEquals(ram.original, g.read(ram.at, 20))
        assertEquals(true, run.hold)
        run.frame(g); assertArrayEquals(ram.original, g.read(ram.at, 20))   // done: never back in
        put(0xD057, byteArrayOf(0)); run.frame(g); assertEquals(false, run.hold)

        // A trainer's battle (2) keeps it; UNPIN puts the map's own back.
        val again = GbWildPin.Runner(); again.select(plan); again.frame(g)
        put(0xD057, byteArrayOf(2)); assertNull(again.frame(g)); assertArrayEquals(ram.pinned, g.read(ram.at, 20))
        put(0xD057, byteArrayOf(0)); again.select(null); again.frame(g); assertArrayEquals(ram.original, g.read(ram.at, 20))

        // A state (a resume, REWIND) made while pinned brings the pin's slots back: out again with no pin on, or under a new one.
        put(ram.at, ram.pinned)
        val later = GbWildPin.Runner(); later.frame(g, field); assertArrayEquals(ram.original, g.read(ram.at, 20))
        val other = GbWildPin.gen1(field, read, 0x0C, WildPin.Method.LAND, 19)!!   // RATTATA
        put(ram.at, ram.pinned); later.select(other); later.frame(g, field); assertArrayEquals(other.ram!!.pinned, g.read(ram.at, 20))
        later.select(null); later.frame(g, field); assertArrayEquals(ram.original, g.read(ram.at, 20))
        // Another map's slots are left alone, whatever they are.
        put(0xD35E, byteArrayOf(0)); put(ram.at, ram.pinned); repeat(16) { later.frame(g, field) }
        assertArrayEquals(ram.pinned, g.read(ram.at, 20))
    }

    /** Red and Yellow with the Gen II Graphics patch run on retail's configs: their wild data sits where retail's does. */
    @Test
    fun `Gen 1 - the Gen II Graphics carts' slots are retail's`() {
        val yellow = "Pokemon - Yellow Version - Special Pikachu Edition (USA, Europe) (CGB+SGB Enhanced).gb"
        for ((patched, retail, field) in listOf(
            Triple("Pokemon Red Gen II Graphics (v2.0).gb", red[0], GB_FIELD_RED_BLUE), Triple("Pokemon Yellow Gen II Graphics (v1.1).gb", yellow, GB_FIELD_YELLOW))) {
            val a = rom(patched) ?: continue; val b = rom(retail) ?: continue
            for (map in 0 until 0xF8) for (water in listOf(false, true)) {
                val x = field.wildSlots({ o, n -> a.copyOfRange(o.toInt(), o.toInt() + n) }, map, water)
                val y = field.wildSlots({ o, n -> b.copyOfRange(o.toInt(), o.toInt() + n) }, map, water)
                assertEquals("$patched $map $water", y?.first, x?.first)
                assertArrayEquals("$patched $map $water", y?.second, x?.second)
            }
        }
    }
}
