package com.pokedaisy.app.companion.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import okio.Path.Companion.toOkioPath

/**
 * EXP SHARE's MODERN on the GBA games ([ExpShare.Found.modern]): three places of agbcc's Cmd_getexp rewritten in their own
 * room. The pieces are what agbcc makes of pret's three getexps, linked alone (so the calls and the pools' words are that
 * link's); the wanted bytes are the same places written by hand and put through GNU as.
 */
class GbaExpModernTest {
    private class Build(val name: String, val c: Int, val code: Map<Int, String>, val want: Map<Int, String>)

    private val builds = listOf(
        Build("Emerald", 0x4530, mapOf(
            0x0 to "f0b54f464646c0b400260f480068503081460e4800684078fbf0baff0c4908700c4a022101400906490e891809788846",
            0x54 to "f0ff0102",
            0x180 to "0721fcf0a5f90004010c002e20d0440c201c291cfcf09cf9494608800004002801d101200880094d201c311cfcf090f928800004002818d10120288015e0000000000e0200f0080200500a0200000c02081c291cfcf07cf94a46108000040028",
            0x25A to "192c10d02868011c5331087801220240002a08d140080870024916e0000000800902006009022868017c64204843094940183821fbf0cffe642812d1",
            0x308 to "007801230340002b12d008494a461088086089460fe0",
            0x338 to "1e4803608146",
        ), mapOf(0x190 to "081c291cc046c046", 0x1D4 to "c046c046", 0x25A to "2868017c64204843134940182d21fbf0e2fe002812d106e0", 0x308 to "01784a461088490812d2400810d101200ee0", 0x338 to "1e4908608946")),
        Build("FireRed", 0x4508, mapOf(
            0x0 to "f0b54f464646c0b400260f480068503081460e4800684078fbf096ff0c4908700c4a022101400906490e891809788846",
            0x54 to "f0ff0102",
            0x180 to "0721fcf059f90004010c002e20d0440c201c291cfcf050f9494608800004002801d101200880094d201c311cfcf044f928800004002818d10120288015e0000000b00d0200e0080200500a0200d00b02081c291cfcf030f94a46108000040028",
            0x25A to "192c10d02868011c5331087801220240002a08d140080870024916e0000000700902005009022868017c64204843094940183821fbf09bfe642812d1",
            0x308 to "007801230340002b14d009494a4610880860894611e0",
            0x33C to "204803608146",
        ), mapOf(0x190 to "081c291cc046c046", 0x1D4 to "c046c046", 0x25A to "2868017c64204843134940182d21fbf0aefe002812d106e0", 0x308 to "01784a461088490814d2400812d1012010e0", 0x33C to "204908608946")),
        Build("Ruby", 0x45B4, mapOf(
            0x0 to "f0b557464e464546e0b400260e4882460e4800684078fbf0a1fe0d4908700d4a022101400906490e8918097888465046",
            0x54 to "f0ff0102",
            0x18C to "0721fbf0a5ff0004010c002e20d0440c201c291cfbf09cff514608800004002801d101200880094d201c311cfbf090ff28800004002818d10120288015e0000000d008020060090200c0080200700b02081c291cfbf07cff5246108000040028",
            0x272 to "192c12d0074be918087801220240002a0bd140080870034829181ae00000000000025f6001000f6001000c4968180178642048430b4940183821fbf076fd642817d1",
            0x332 to "007801230340002b17d00a49534618880860884614e0",
            0x36C to "1e4803608046",
        ), mapOf(0x19C to "081c291cc046c046", 0x1E0 to "c046c046", 0x272 to "17496818017864204843154940182d21fbf08bfd002814d107e0", 0x332 to "017853461888490817d2400815d1012013e0", 0x36C to "1e4908608846")),
    )

    private fun bytes(hex: String) = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    /** The pieces at their places, and the battle script command table the code loads. */
    private fun rom(b: Build, change: (ByteArray) -> Unit = {}): ByteArray {
        val rom = ByteArray(0x20000)
        for ((at, code) in b.code) bytes(code).copyInto(rom, b.c + at)
        fun word(at: Int, v: Int) { for (i in 0..3) rom[at + i] = (v shr (8 * i)).toByte() }
        word(0x18000 + 0x23 * 4, 0x08000000 + b.c + 1)
        word(0x1C000, 0x08018000)
        change(rom)
        return rom
    }

    private fun find(rom: ByteArray) = ExpShare.find(LittleEndianBytes(rom))

    /** Writes that follow on from each other, as one: address and bytes. */
    private fun joined(writes: List<InstantText.Write>) = writes.fold(emptyList<Pair<Long, String>>()) { all, w ->
        val last = all.lastOrNull()
        if (last != null && last.first + last.second.length / 2 == w.addr) all.dropLast(1) + (last.first to last.second + hex(w.value))
        else all + (w.addr to hex(w.value))
    }

    @Test
    fun eachBuildsThreePlaces() {
        for (b in builds) {
            val rom = rom(b)
            val f = find(rom)!!
            assertEquals(b.name, 2, f.full.size)
            val m = f.modern
            assertNotNull(b.name, m)
            assertEquals(b.name, b.want.mapKeys { "%X".format(it.key) }, joined(m!!).associate { (addr, v) -> "%X".format((addr - 0x08000000L).toInt() - b.c) to v })
            for (w in m) {
                val at = (w.addr - 0x08000000L).toInt()
                assertEquals(b.name, hex(rom.copyOfRange(at, at + w.expect.size)), hex(w.expect))
                assertEquals(b.name, w.expect.size, w.value.size)
                // pk_cheats_patch refuses more than 4 bytes a write.
                assertTrue("${b.name} ${w.value.size}", w.value.size in 1..4)
            }
        }
    }

    /** The carts themselves, English and German. Skips the ones that aren't here. */
    @Test
    fun theRetailCarts() {
        var ran = 0
        for (name in listOf(
            "Pokemon - Emerald Version (USA, Europe).gba", "Pokemon - Smaragd-Edition (Germany).gba",
            "Pokemon - FireRed Version (USA, Europe) (Rev 1).gba", "Pokemon - Feuerrote Edition (Germany).gba",
            "Pokemon - LeafGreen Version (USA, Europe) (Rev 1).gba", "Pokemon - Blattgruene Edition (Germany).gba",
            "Pokemon - Ruby Version (USA, Europe) (Rev 2).gba", "Pokemon - Rubin-Edition (Germany) (Rev 1).gba",
            "Pokemon - Sapphire Version (USA, Europe) (Rev 2).gba", "Pokemon - Saphir-Edition (Germany) (Rev 1).gba",
        )) {
            val rom = File(RETAIL_ROM_DIR + name).takeIf { it.isFile } ?: continue
            val m = ExpShare.find(rom.toOkioPath())?.modern
            assertNotNull(name, m)
            assertTrue(name, m!!.all { it.value.size in 1..4 })
            println("EXPMODERN $name|" + m.joinToString(";") { "%08X,%s,%s".format(it.addr, hex(it.expect), hex(it.value)) })
            ran++
        }
        assumeTrue("no retail carts here", ran > 0)
    }

    /** A hack that changed any of the places keeps SPLIT and FULL EXP, without MODERN. */
    @Test
    fun aChangedPlaceHasNoModern() {
        for (b in builds) for ((at, _) in b.want.entries.drop(2)) {
            val f = find(rom(b) { it[b.c + at + 1] = 0x20 })!!
            assertEquals(b.name, 2, f.full.size)
            assertNull("${b.name} %X".format(at), f.modern)
        }
    }

    /** MODERN reads the game's own bits for who fought: only the Game Boy's marks the party (its routine keeps the real ones). */
    @Test
    fun modernLeavesTheGbasBitsAlone() {
        val gba = find(rom(builds[0]))!!
        assertEquals(listOf(false, true, true, false), ExpShare.Mode.entries.map { gba.marks(it) })
        val gb = ExpShare.Found(0xD058L, emptyList(), width = 1, modern = emptyList())
        assertEquals(listOf(false, true, true, true), ExpShare.Mode.entries.map { gb.marks(it) })
    }
}
