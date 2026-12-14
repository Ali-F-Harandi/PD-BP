package com.pokedaisy.app.companion.data

import okio.FileSystem
import okio.Path.Companion.toOkioPath
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hasep's table (Hasep.kt) on a table built here, so these run without the captured fixtures (HasepTest has those):
 * the parser, the library's verdict and the EXPAND row handed to the WIDE tables. */
class HasepTableTest {
    @get:org.junit.Rule val tmp = org.junit.rules.TemporaryFolder()

    /** A ROM head with a HASEPSYM table at 0x200: header (format, layout, entry size, end pointer), 48-byte entries. */
    private fun head(entries: Map<String, Long>, format: Int = HasepSymbols.FORMAT_VERSION, layout: Int = HasepSymbols.LAYOUT_VERSION): ByteArray {
        val at = 0x200
        val b = ByteArray(0x2000)
        "BPEE".encodeToByteArray().copyInto(b, 0xAC)
        HasepSymbols.MAGIC.encodeToByteArray().copyInto(b, at)
        fun u16(o: Int, v: Int) { b[o] = v.toByte(); b[o + 1] = (v shr 8).toByte() }
        fun u32(o: Int, v: Long) { for (k in 0..3) b[o + k] = (v shr (8 * k)).toByte() }
        u16(at + 8, format)
        u16(at + 10, layout)
        u16(at + 12, 48)
        u32(at + 16, 0x08000000L + at + 20 + 48L * entries.size)
        entries.entries.forEachIndexed { i, (name, value) ->
            val o = at + 20 + 48 * i
            name.encodeToByteArray().copyInto(b, o)
            u32(o + 44, value)
        }
        return b
    }

    private fun reader(b: ByteArray) = { addr: Long, len: Int ->
        val off = (addr - 0x08000000L).toInt()
        ByteArray(len) { i -> b.getOrElse(off + i) { 0 } }
    }

    /** Every name [hasepWideRow] needs, at made-up addresses. */
    private val wide = listOf(
        "gBackupMapLayout", "gMapHeader", "gMapGroups", "gSaveBlock1Ptr", "sFieldCameraOffset", "gObjectEvents", "gSprites",
        "gSpriteCoordOffsetX", "gSpriteCoordOffsetY", "sSpriteOrder", "gMain", "sLockFieldControls",
        "gObjectEventGraphicsInfoPointers", "sObjectEventSpritePalettes", "gInitialMovementTypeFacingDirections", "sElevationToPriority",
    ).mapIndexed { i, n -> n to 0x02010000L + 0x100L * i }.toMap() + ("NUM_OBJ_EVENT_GFX" to 300L)

    @Test
    fun `the table parses, functions keep their Thumb bit`() {
        val s = HasepSymbols.parse(reader(head(mapOf("gPlayerParty" to 0x020347DCL, "HandleInputChooseAction" to 0x0805E441L))))!!
        assertEquals(2, s.size)
        assertEquals(0x020347DCL, s["gPlayerParty"])
        assertEquals(0x0805E441L, s["HandleInputChooseAction"])
        assertEquals(0x0805E440L, s.code("HandleInputChooseAction"))
        assertEquals(false, s.has("gEnemyParty"))
    }

    @Test
    fun `a newer layout or format, or no table, is refused`() {
        val names = mapOf("gPlayerParty" to 0x020347DCL)
        assertNull(HasepSymbols.parse(reader(head(names, layout = HasepSymbols.LAYOUT_VERSION + 1))))
        assertNull(HasepSymbols.parse(reader(head(names, format = HasepSymbols.FORMAT_VERSION + 1))))
        assertNull(HasepSymbols.parse(reader(ByteArray(0x2000))))
    }

    @Test
    fun `EXPAND's row takes the table's addresses over Heart and Soul's`() {
        val row = hasepWideRow(HasepSymbols.parse(reader(head(wide)))!!)!!
        assertEquals(0x02010000, row[0])   // VMAP: gBackupMapLayout
        assertEquals(0, row[15])           // SPRITE_PAL_TAGS stays 0, as in Heart and Soul
        assertEquals(0x02010F00, row[16])  // sElevationToPriority
        assertEquals(300, row[30])         // the object graphics count
        assertNull(hasepWideRow(HasepSymbols.parse(reader(head(mapOf("gMain" to 0x03005BC0L))))!!))
    }

    @Test
    fun `the WIDE tables hand pk_wide Hasep's row under the ROM's own CRC`() {
        val b = head(wide)
        var added: Triple<Int, Int, IntArray>? = null
        val tables = WideTables({ false }, { false }, { crc, base, row -> added = Triple(crc, base, row); true })
        val path = tmp.newFile().also { it.writeBytes(b) }.toOkioPath()
        assertEquals("12345678", tables.resolve(path, "12345678"))
        val (crc, base, row) = added!!
        assertEquals(0x12345678, crc)
        assertEquals(HNS_WIDE_CRC, base)
        assertArrayEquals(hasepWideRow(HasepSymbols.parse(reader(b))!!), row)
    }

    @Test
    fun `the library takes a large Emerald-coded ROM with the table, and not without it`() {
        fun supported(b: ByteArray): Boolean {
            val f = tmp.newFile()
            java.io.RandomAccessFile(f, "rw").use { it.write(b); it.setLength(0x2000000L) }
            val path = f.toOkioPath()
            return RomSupportClassifier.isSupported(
                reader = RomIdentityReader.forPath(path),
                size = f.length(),
                readAt = { off, len -> FileSystem.SYSTEM.openReadOnly(path).use { it.readUpTo(off, len) } },
                openSource = { FileSystem.SYSTEM.source(path) },
            )
        }
        assertTrue(supported(head(mapOf("gPlayerParty" to 0x020347DCL))))
        assertEquals(false, supported(head(emptyMap()).also { it.fill(0, 0x200, 0x220) }))
    }
}
