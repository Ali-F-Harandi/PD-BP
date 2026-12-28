package com.pokedaisy.app.companion.data.save

import java.io.File
import java.util.zip.CRC32
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * [GbaSaveImport] on every GBA save of the player's own (copies in memory; the files are only read): each goes into its own game as it
 * is, and out of the wrappings other emulators give it. GBA_IMPORT_OUT=folder writes each case and what came of it, for the C
 * to be held to: `make -C 3ds test-save-import SAVE_IMPORT_CASES=folder`.
 */
class GbaSaveImportRealTest {
    private val saves = File(System.getProperty("user.home"), "Documents/RetroArch/saves/mGBA")
    private val roms = File(System.getenv("POKEDAISY_ROM_DIR") ?: (System.getProperty("user.home") + "/Downloads/Game ROMs & Emulation/gba"))

    private fun crc(b: ByteArray) = CRC32().apply { update(b) }.value.toString(16)

    @Test fun thePlayersSavesInEveryShape() {
        val byName = roms.walkTopDown().filter { it.extension.equals("gba", true) }.associateBy { it.nameWithoutExtension.lowercase() }
        val found = saves.listFiles().orEmpty().filter { it.extension.lowercase() in setOf("sav", "srm") && it.length() in setOf(0x20000L, 0x20010L) }
            .mapNotNull { s -> byName[s.nameWithoutExtension.lowercase()]?.let { s to it } }.sortedBy { it.first.name }
        assumeTrue("no saves with their ROMs here", found.isNotEmpty())
        val out = System.getenv("GBA_IMPORT_OUT")?.let(::File)?.apply { mkdirs() }
        val cases = StringBuilder()
        var retails = 0
        for ((sav, rom) in found) {
            val code = rom.inputStream().use { it.skip(0xAC); String(it.readNBytes(4), Charsets.ISO_8859_1) }
            val retail = Regex("Pokemon - (Ruby|Sapphire|Emerald|FireRed|LeafGreen) Version.*").matches(sav.nameWithoutExtension)
            val whole = sav.readBytes()
            if (whole.take(0x20000).all { it == (-1).toByte() }) continue // never saved in
            val read = GbaSaveImport.read(whole, code, retail)
            assertNotNull(sav.name, read)
            assertArrayEquals(sav.name, whole, read!!.bytes)
            val flash = whole.copyOf(0x20000)
            val junk = ByteArray(0x430) { 0x5C }
            val shapes = mapOf(
                "plain" to whole, "clock48" to flash + ByteArray(48) { 7 }, "behind8k" to flash + ByteArray(0x2000),
                "sps" to junk.copyOf(0x5D) + flash + junk.copyOf(4), "gsv" to junk + flash,
                "first64k" to flash.copyOf(0x10000), "last64k" to flash.copyOfRange(0x10000, 0x20000), "twice" to flash + flash, "32k" to flash.copyOf(0x8000),
            )
            if (retail) {
                retails++
                for (s in listOf("clock48", "behind8k", "sps", "gsv")) assertArrayEquals("${sav.name} $s", flash, GbaSaveImport.read(shapes.getValue(s), code, true)?.bytes)
            }
            for ((name, bytes) in shapes) for (c in if (retail) listOf("AXVE", "BPEE", "BPRE") else listOf(code)) {
                val got = GbaSaveImport.read(bytes, c, retail)
                val file = "${crc(whole)}-$name"
                out?.resolve(file)?.writeBytes(bytes)
                cases.append("$file\t$c\t${if (retail) 1 else 0}\t${if (got == null) "2\t0" else "${if (got.half) 1 else 0}\t${crc(got.bytes)}"}\n")
            }
        }
        out?.resolve("cases.tsv")?.writeText(cases.toString())
        println("GBA saves read: ${found.size}, retail $retails, cases ${cases.lines().size - 1}")
        assertTrue(found.size > 3)
        assertEquals(0, cases.lines().count { it.isNotEmpty() && it.split("\t").size != 5 })
    }
}
