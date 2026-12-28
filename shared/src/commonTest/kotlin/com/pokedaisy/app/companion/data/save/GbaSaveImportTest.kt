package com.pokedaisy.app.companion.data.save

import kotlin.test.*

/** [GbaSaveImport] on made-up saves (3ds/test/save_import_test.c has the same ones). */
class GbaSaveImportTest {
    private val flash = GbaSaveImport.FLASH

    /** A new game's save: no Pokemon yet, the kind's word at 0xAC (Emerald's key), both slots written. */
    private fun madeUp(format: Gen3SaveFormat, kind: Long): ByteArray {
        val out = ByteArray(flash) { 0xFF.toByte() }
        for (slot in 0..1) for (id in 0 until 14) {
            val s = ByteArray(0x1000)
            if (id == 0) putU32(s, 0xAC, kind)
            if (id == 1 && format == Gen3SaveFormat.EMERALD) putU32(s, format.moneyOff, kind)
            putU16(s, 0xFF4, id)
            putU16(s, 0xFF6, Gen3SaveFile.checksum(s, 0, format.chunkSize(id)))
            putU32(s, 0xFF8, Gen3SaveFile.SIGNATURE)
            putU32(s, 0xFFC, slot + 2L)
            s.copyInto(out, (slot * 14 + id) * 0x1000)
        }
        return out
    }

    private val games = listOf(
        "BPRE" to madeUp(Gen3SaveFormat.FIRERED_LEAFGREEN, 1), "AXVE" to madeUp(Gen3SaveFormat.RUBY_SAPPHIRE, 0),
        "BPEE" to madeUp(Gen3SaveFormat.EMERALD, 0x1234567),
    )
    private fun junk(n: Int) = ByteArray(n) { 0x5C }

    @Test fun everyShapeComesOutPlain() {
        for ((code, save) in games) for (retail in listOf(true, false)) {
            fun taken(file: ByteArray) = assertNotNull(GbaSaveImport.read(file, code, retail), "$code $retail").also { assertFalse(it.half) }.bytes
            assertContentEquals(save, taken(save))
            assertContentEquals(save + junk(16), taken(save + junk(16)), "mGBA's clock stays")
            for (n in listOf(4, 44, 48, 0x2000, 0x10000)) assertContentEquals(save, taken(save + junk(n)), "$n behind")
            for (n in listOf(1, 16, 0x5D, 0x430, 0xFFF)) assertContentEquals(save, taken(junk(n) + save + junk(4)), "$n before")
            assertNull(GbaSaveImport.read(save + save, code, retail), "two saves in one file")
            assertNull(GbaSaveImport.read(save.copyOf(0x8000), code, retail), "cut to 32 KB")
        }
    }

    @Test fun halfASaveSaysSo() {
        for ((code, save) in games) {
            val half = assertNotNull(GbaSaveImport.read(save.copyOf(flash / 2), code, true))
            assertTrue(half.half)
            assertContentEquals(save.copyOf(flash / 2) + ByteArray(flash / 2) { 0xFF.toByte() }, half.bytes)
        }
    }

    @Test fun anotherGamesOrADamagedSaveIsRefused() {
        for ((code, save) in games) {
            for ((other, _) in games) assertEquals(other == code, GbaSaveImport.read(save, other, true) != null, "$code in $other")
            assertNull(GbaSaveImport.read(save, "B24E", false))
            assertNull(GbaSaveImport.read(save, "BPPE", true))
            val hurt = save.copyOf().also { it[0x5020] = 1 }
            assertNotNull(GbaSaveImport.read(hurt, code, true), "the other slot still reads")
            assertNull(GbaSaveImport.read(hurt.copyOf(flash / 2), code, true))
            assertNull(GbaSaveImport.read(hurt.also { it[0x13020] = 1 }, code, true))
        }
    }

    @Test fun aSaveNothingSignedGoesByItsSize() {
        val noise = ByteArray(flash + 48) { (it * 31 shr 3).toByte() }
        assertEquals(flash, GbaSaveImport.read(noise.copyOf(flash), "B24E", true)?.bytes?.size)
        assertEquals(0x8000, GbaSaveImport.read(noise.copyOf(0x8000 + 48), "BPPE", true)?.bytes?.size)
        assertNull(GbaSaveImport.read(noise.copyOf(0x9000), "BPPE", true))
        assertNull(GbaSaveImport.read(noise.copyOf(flash), "BPRE", true))
        assertNotNull(GbaSaveImport.read(noise.copyOf(flash), "BPRE", false), "a hack may sign its own way")
        for (retail in listOf(true, false)) assertNull(GbaSaveImport.read(ByteArray(flash) { -1 }, "BPRE", retail), "blank")
        for (n in listOf(0, 100, 0xFFF, 0x1000)) assertNull(GbaSaveImport.read(junk(n), "BPRE", true))
    }
}
