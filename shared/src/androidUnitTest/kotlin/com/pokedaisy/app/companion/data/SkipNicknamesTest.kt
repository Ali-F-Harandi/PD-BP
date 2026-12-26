package com.pokedaisy.app.companion.data

import okio.Path.Companion.toOkioPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** SKIP NICKNAMES' places ([SkipNicknames], [GbGamePatches.Found.nick]): the catch's question, the gifts' and the hatched
 * egg's, pinned on retail carts and one hack of each engine. Skips a ROM that isn't here. */
class SkipNicknamesTest {
    private fun rom(name: String) = File(RETAIL_ROM_DIR + name).takeIf { it.isFile }
    private fun bytes(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    /** The catch's sites, how many gifts, the egg's switch table and its steps. */
    @Test
    fun pinnedPlaces() {
        var seen = 0
        for ((name, caught, gifts, egg) in listOf(
            Row("Pokemon - FireRed Version (USA).gba", listOf(0x1D9A63), 11, 0x47364 to 13),
            Row("Pokemon - FireRed Version (USA, Europe) (Rev 1).gba", listOf(0x1D9AD3), 11, null),
            Row("Pokemon - Emerald Version (USA, Europe).gba", listOf(0x2DBDA5), 15, 0x71AC0 to 13),
            Row("Pocket Monsters - Emerald (Japan).gba", listOf(0x28A32D), 15, null),
            Row("Pokemon - Ruby Version (USA, Europe).gba", listOf(0x1D9EE3), 1, 0x43038 to 12),
            // CFRU: two copies of its own beside the game's.
            Row("Pokemon Unbound (v2.1.1.1).gba", listOf(0x1D9A63, 0x81D065, 0x81D0A4), 9, null),
            // The expansion, before and after it numbered the battle commands anew.
            Row("Pokemon Emerald Seaglass (v3.0).gba", listOf(0x26CEB0), 17, 0x539E2C to 13),
            Row("Pokemon Too Many Types 2 (v1.5.2).gba", listOf(0x2619A4), 17, 0x584298 to 13),
            Row("Pokemon SoulGold (v1.2.1).gba", listOf(0x2D68B1), 15, 0x4FAA04 to 13),
            Row("Pokemon Crestfall (v2.1.0).gba", listOf(0x2D5DD3), 18, 0xB90EA0 to 13),
        )) {
            val f = rom(name) ?: continue
            seen++
            val s = withRomFile(f.toOkioPath()) { SkipNicknames.sites(FileLittleEndian(it)) }
            assertEquals(name, caught, s.caught)
            assertEquals(name, gifts, s.gifts.size)
            assertEquals(name, "SoulGold" in name, s.menu)
            if (egg != null) assertEquals(name, egg, s.egg) else assertNotNull(name, s.egg)
        }
        assumeTrue(seen > 0)
    }

    @Test
    fun whatGoesIn() {
        val f = rom("Pokemon - Emerald Version (USA, Europe).gba")
        assumeTrue(f != null)
        val w = SkipNicknames.find(f!!.toOkioPath())!!.writes
        assertEquals(2 + 2 * 15 + 2, w.size)
        fun at(a: Long) = w.single { it.addr == a }.let { bytes(it.expect) + ">" + bytes(it.value) }
        // printstring GIVENICKNAME -> three waitstates; setbyte 0 -> 4.
        assertEquals("100d01>3a3a3a", at(0x082DBDA5))
        assertEquals("00>04", at(0x082DBDAE))
        // Each msgbox: setvar VAR_RESULT, NO; nop x 3.
        for (g in withRomFile(f.toOkioPath()) { SkipNicknames.sites(FileLittleEndian(it)) }.gifts) {
            assertEquals("160d8000", at(0x08000000L + g).substringAfter('>'))
            assertEquals("00000000", at(0x08000004L + g).substringAfter('>'))
        }
        // CB2_EggHatch's steps 8 and 9 are its 11 and 12.
        val table = f.readBytes().copyOfRange(0x71AC0, 0x71AC0 + 13 * 4)
        fun step(i: Int) = bytes(table.copyOfRange(4 * i, 4 * i + 4))
        assertEquals(step(8) + ">" + step(11), at(0x08071AC0 + 4L * 8))
        assertEquals(step(9) + ">" + step(12), at(0x08071AC0 + 4L * 9))
    }

    /** SoulGold's catch asks with a menu of its own: only its gifts and eggs change. */
    @Test
    fun soulGoldKeepsItsCatchMenu() {
        val f = rom("Pokemon SoulGold (v1.2.1).gba")
        assumeTrue(f != null)
        val w = SkipNicknames.find(f!!.toOkioPath())!!.writes
        assertEquals(2 * 15 + 2, w.size)
        assertEquals(false, w.any { it.addr in 0x082D68B1L..0x082D68BCL })
    }

    /** Every write fits what the core takes (four bytes), and an all-games sweep finds what the survey of 2026-12-22 did. */
    @Test
    fun everyRomHere() {
        assumeTrue(System.getenv("QOL_REPORT") == "1")
        val out = StringBuilder()
        for (f in File(RETAIL_ROM_DIR).listFiles { x -> x.extension == "gba" }.orEmpty().sortedBy { it.name }) {
            val s = withRomFile(f.toOkioPath()) { SkipNicknames.sites(FileLittleEndian(it)) }
            val p = SkipNicknames.find(f.toOkioPath())
            assertEquals(f.name, true, p == null || p.writes.all { it.value.size in 1..4 })
            out.append("${f.name}\t${s.caught.size}\t${s.gifts.size}\t${if (s.egg != null) 1 else 0}\t${s.menu}\t${p?.writes?.size ?: "-"}\n")
        }
        File("build/skip-nicknames.tsv").apply { parentFile.mkdirs() }.writeText(out.toString())
    }

    @Test
    fun gameBoy() {
        var seen = 0
        for ((name, want) in listOf(
            "Pokemon - Red Version (USA, Europe) (SGB Enhanced).gb" to 1, "Pokemon - Blue Version (USA, Europe) (SGB Enhanced).gb" to 1,
            "Pokemon - Gelbe Edition - Special Pikachu Edition (Germany) (GBC,SGB Enhanced).gb" to 1,
            "Pokemon - Gold Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc" to 8,
            "Pokemon - Crystal Version (USA).gbc" to 8, "Pokemon Crystal Legacy (v1.3.1).gbc" to 8,
        )) {
            val f = File(RETAIL_ROM_DIR.replace("/gba/", "/gbc/") + name).takeIf { it.isFile } ?: continue
            seen++
            assertEquals(name, want, GbGamePatches.find(f.readBytes())!!.nick!!.writes.size)
        }
        assumeTrue(seen > 0)
    }

    @Test
    fun nothingInAnEmptyRom() {
        assertNull(SkipNicknames.find(LittleEndianBytes(ByteArray(0x20000))))
        assertNull(SkipNicknames.find(LittleEndianBytes(ByteArray(0x20000) { 0xFF.toByte() })))
    }

    private data class Row(val name: String, val caught: List<Int>, val gifts: Int, val egg: Pair<Int, Int>?)
}
