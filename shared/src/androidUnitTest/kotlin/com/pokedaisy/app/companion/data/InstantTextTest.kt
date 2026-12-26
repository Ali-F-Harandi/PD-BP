package com.pokedaisy.app.companion.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import okio.Path.Companion.toOkioPath

/**
 * INSTANT TEXT's patch, found in each ROM by its code ([InstantText.find]). The bytes were played headless with
 * mgba_dump's `rompatch` on FireRed, Emerald and Ruby: pages, scrolling, battle messages. Skips a ROM that isn't here.
 */
class InstantTextTest {
    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    private fun rom(size: Int, at: Int, code: ByteArray): LittleEndianBytes {
        val b = ByteArray(size)
        code.copyInto(b, at)
        return LittleEndianBytes(b)
    }

    // FireRed rev 1's RenderFont, its call at +0x16.
    private val font = hex("10b5041c61790848026848004018800080180168201ce0f1b9fe0004000c0228f0d010bc02bc0847")

    @Test fun `RenderFont is rewritten with its call kept`() {
        val at = 0x2E90
        val patch = InstantText.find(rom(0x8000, at, font))
        assertNotNull(patch)
        val out = rom(0x8000, at, font).bytes
        patch!!.writes.forEach { w ->
            val o = (w.addr - 0x08000000L).toInt()
            assertArrayEquals(w.expect, out.copyOfRange(o, o + w.expect.size))
            w.value.copyInto(out, o)
        }
        val code = out.copyOfRange(at, at + 0x28)
        // The call moved 4 bytes up, to the same place: its offset grows by 2 halfwords.
        assertArrayEquals(hex("10b5041c61790c20414307480068415820" + "1ce0f1bbfe" + "410805d2f3d1607721680978f729eed310bd"), code)
    }

    @Test fun `a function off a word boundary is left alone`() {
        assertNull(InstantText.find(rom(0x8000, 0x2E92, font)))
    }

    @Test fun `two copies of the code are not trusted`() {
        val r = rom(0x8000, 0x2E90, font)
        font.copyInto(r.bytes, 0x4000)
        assertNull(InstantText.find(r))
    }

    @Test fun `no known code means no patch`() {
        assertNull(InstantText.find(LittleEndianBytes(ByteArray(0x8000))))
    }

    private val cases = listOf(
        "Pokemon - FireRed Version (USA, Europe) (Rev 1).gba" to true,
        "Pokemon - FireRed Version (USA).gba" to true,
        "Pokemon - LeafGreen Version (USA, Europe) (Rev 1).gba" to true,
        "Pokemon - Emerald Version (USA, Europe).gba" to true,
        "Pokemon - Ruby Version (USA, Europe) (Rev 1).gba" to true,
        "Pokemon - Ruby Version (USA, Europe) (Rev 2).gba" to true,
        "Pokemon - Sapphire Version (USA, Europe) (Rev 2).gba" to true,
        "Pokemon Royal Sapphire (v1.7).gba" to true,
        "Pokemon Light Platinum (Light Platinum+).gba" to true,
        "Pokemon Emerald Legacy (v1.1.4).gba" to true,
        "Pokemon FireRed Reignited (v2.19.5).gba" to true,
        "Pokemon Unbound (v2.1.1.1).gba" to true,
        "Pokemon Unbound (v2.1.1.1) (Spanish v1.25).gba" to true,
        "Pokemon Unbound (v2.1.1.1) (German v2.1.3).gba" to true,
        "Pokemon Unbound (v2.1.1.1) (ZA Megas v1.2).gba" to true,
        "Pokemon Radical Red (v4.1).gba" to true,
        "Pokemon Quetzal (Alpha 9.0) (English).gba" to true,
        // One function for every font, and no room anywhere.
        "Pokemon Monomyth (v1.2).gba" to false,
    )

    @Test fun `each ROM gets the patch it should`() {
        var seen = 0
        for ((name, want) in cases) {
            val f = File(RETAIL_ROM_DIR, name)
            if (!f.exists()) continue
            seen++
            assertEquals(name, want, InstantText.find(f.toOkioPath()) != null)
        }
        assumeTrue("no ROMs here", seen > 0)
    }

    @Test fun `Ruby and Sapphire in every language are one branch`() {
        val roms = retailRomFiles().toList()
            .filter { Regex("Rubin|Rubi|Saphir|Zafiro|Zaffiro|Rubis").containsMatchIn(it.name) && "Debug" !in it.name }
        assumeTrue("no ROMs here", roms.isNotEmpty())
        for (f in roms) assertEquals(f.name, 1, InstantText.find(f.toOkioPath())?.writes?.size)
    }

    /**
     * The hacks on pokeemerald-expansion 1.14 and later ([InstantText.findNewer]): the engine's own instant speed, its
     * flag check answered yes at each of its fourteen calls near the text code. name -> the first call's address.
     *
     * Played headless (2026-12-02) in Wishes of Tomorrow, Generation 3 Evolved and Team Rocket 2026: a two-line message
     * shown by script on the save, pictures 14, 18, 24, 44 and 104 frames in - without the writes it came letter by
     * letter (9 letters at the first picture), with them both lines were up at the first.
     */
    @Test fun `newer engine builds turn on the engine's own instant speed`() {
        val cases = listOf(
            "Pokemon Wishes of Tomorrow (v1.2.6).gba" to 0x082129B2L,
            "Pokemon Wishes of Tomorrow (v1.3.2).gba" to 0x082171BAL,
            "Pokemon Wishes of Tomorrow (v1.3.0).gba" to 0x08216EAEL,
            "Pokemon Heart and Soul (v2.0.6).gba" to 0x0821ED22L,
            "Pokemon Homestead (v1.0.1).gba" to 0x082070F6L,
            "Pokemon Team Rocket Edition 2026 (v3.1) (Spanish).gba" to 0x081B1FD2L,
            "Pokemon Generation 3 Evolved (v1.0.26).gba" to 0x0821D662L,
            "Pokemon Generation 3 Evolved (v1.1.6).gba" to 0x08229CD6L,   // played headless: a wild battle's line at once
            "Pokemon Generation 3 Evolved (v1.1.7).gba" to 0x0822A03EL,
        )
        for ((name, first) in cases) {
            val f = File(RETAIL_ROM_DIR, name)
            if (!f.exists()) continue
            val patch = InstantText.find(f.toOkioPath())
            assertEquals(name, first, patch?.writes?.first()?.addr)
            patch!!
            assertEquals(name, 14, patch.writes.size)
            // Each a `bl` (the same routine: FlagGet) made `movs r0, #1; nop`, all within the text code.
            assertEquals(name, listOf("0120c046"), patch.writes.map { w -> w.value.joinToString("") { "%02x".format(it) } }.distinct())
            assertEquals(name, true, patch.writes.all { it.expect.size == 4 && it.expect[1].toInt() and 0xF8 == 0xF0 && it.expect[3].toInt() and 0xF8 == 0xF8 })
            assertEquals(name, true, patch.writes.last().addr - patch.writes.first().addr < 0x500)
        }
    }

    /**
     * The other gcc builds ([InstantText.findFonts]): the loop over the three spare fonts' functions, the font table
     * pointed at it. name -> the loop's address, the table's, the printer's delay byte, how many fonts go through it.
     * Played headless in the first nine (ROM_FEATURES' Instant text says what was shown).
     */
    @Test fun `the font table leads to the loop where RenderFont is built in`() {
        var seen = 0
        for ((name, want) in listOf(
            "Pokemon Epsilon Emerald (v1.0.6)" to "088062B4 08BCF61C 1e 6",
            "Pokemon Platinum Emerald (v0.54.8)" to "081F5B24 08BB3B08 25 9",
            "Pokemon SoulGold (v1.2.1)" to "08264628 09173AB0 25 9",
            "Pokemon Lazarus (v2.0)" to "08007518 08E6A128 1e 8",
            "Pokemon Emerald Seaglass (v3.0)" to "08007260 08A512DC 1e 8",
            "Pokemon Emerald Imperium (v1.3.1)" to "0821799C 08DF3FEC 1e 8",
            "Pokemon Crestfall (v2.1.0)" to "0824C820 08B1DE98 25 9",
            "Pokemon Modern Emerald (v3.6)" to "08007320 08BE1FF0 1e 5",
            "Pokemon Ceruleum (v1.1.1)" to null,
            "Pokemon Elite Redux (2.65.5.2b)" to "08257304 090B7F98 1e 5",
        )) {
            val f = File(RETAIL_ROM_DIR, "$name.gba")
            if (!f.exists()) continue
            seen++
            val w = InstantText.find(f.toOkioPath())!!.writes
            val bytes = withRomFile(f.toOkioPath()) { r -> w.map { FileLittleEndian(r).let { le -> ByteArray(4) { i -> le.get((it.addr - 0x08000000L).toInt() + i) } } } }
            w.forEachIndexed { i, x -> assertArrayEquals(name, x.expect, bytes[i]) }
            val out = w.associate { it.addr to it.value }
            val loop = w.first().addr
            val table = w.map { it.addr }.zipWithNext().first { (a, b) -> b - a > 4 }.second
            // The copies' entries are FONT_SHORT's, each font's its own way into the loop.
            val to = (0..5).map { out.getValue(table + 12 * it).let { v -> java.nio.ByteBuffer.wrap(v).order(java.nio.ByteOrder.LITTLE_ENDIAN).int } - loop }
            assertEquals(name, listOf(1L, 5L, 9L, 9L, 9L, 9L), to)
            val code = w.filter { it.addr < loop + 0x100 && it.addr >= loop }.flatMap { it.value.toList() }.toByteArray()
            val fonts = (0 until 16).takeWhile { code[4 * it + 1].toInt() == 0x21 && code[4 * it].toInt() == 4 * it }.size
            assertArrayEquals(name, hex("30b50400"), code.copyOfRange(4 * fonts, 4 * fonts + 4))
            if (want != null) assertEquals(name, want, "%08X %08X %02x %d".format(loop, table, code[4 * fonts + 22], fonts))
        }
        assumeTrue("no ROMs here", seen > 0)
    }

    /** A "ROM" with [copies] of gcc's GetPlayerTextSpeed, each testing FlagGet(0) twice, and [extra] more calls after. */
    private fun newerRom(copies: Int = 5, extra: Int = 4, otherFlag: Boolean = false): LittleEndianBytes {
        val rom = ByteArray(0x8000)
        fun put16(at: Int, vararg v: Int) = v.forEachIndexed { i, x -> rom[at + 2 * i] = x.toByte(); rom[at + 2 * i + 1] = (x shr 8).toByte() }
        fun bl(at: Int, to: Int) { val o = (to - (at + 4)) shr 1; put16(at, 0xF000 or (o shr 11 and 0x7FF), 0xF800 or (o and 0x7FF)) }
        val flagGet = 0x1000
        for (k in 0 until copies) {
            val f = 0x4000 + 0x54 * k
            // ldr r4; ldr r1, [r4]; ldrb r3, [r1, #0x14]; lsls r2, r3, #29; lsrs r2, r2, #29; cmp r2, #3; bhi
            put16(f, 0x4C11, 0x6821, 0x7D0B, 0x075A, 0x0F52, 0x2A03, 0xD80B)
            put16(f + 14, if (otherFlag) 0x2005 else 0x2000); bl(f + 16, flagGet); put16(f + 20, 0x2800, 0xD110)
            // the mending path: movs r0, #0; strb r3, [r1, #0x14]; bl FlagGet; cmp r0, #0; beq
            put16(f + 0x30, 0x2207, 0x4393, 0x2202, 0x4313, 0x2000, 0x750B); bl(f + 0x3C, flagGet); put16(f + 0x40, 0x2800, 0xD0EE)
        }
        for (k in 0 until extra) { val c = 0x4000 + 0x54 * copies + 0x20 * k; put16(c, 0x2000); bl(c + 2, flagGet); put16(c + 6, 0x2800, 0xD000, 0xE010) }
        // A FlagGet(0) for something else, far from the text code: never touched.
        put16(0x7000, 0x2000); bl(0x7002, flagGet)
        return LittleEndianBytes(rom)
    }

    @Test fun `a newer build by hand`() {
        val patch = InstantText.findNewer(newerRom())
        assertNotNull(patch)
        assertEquals(14, patch!!.writes.size)
        assertEquals(0x08004010L, patch.writes.first().addr)
        assertEquals(true, patch.writes.none { it.addr >= 0x08007000L })
        // Too few copies, too few calls around them, or a flag of the hack's own: left alone.
        assertNull(InstantText.findNewer(newerRom(copies = 3)))
        assertNull(InstantText.findNewer(newerRom(extra = 0)))
        assertNull(InstantText.findNewer(newerRom(otherFlag = true)))
    }
}
