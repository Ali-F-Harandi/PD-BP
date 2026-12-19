package com.pokedaisy.app.companion.data

import okio.Path.Companion.toOkioPath
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * Battle Revolution's faces ([PbrArt]): its archive, LZSS and texture formats on hand-built data, and - with
 * `POKEDAISY_PBR_FILES` naming a folder holding the disc's `menu_face.fsys` and `common.fsys` (never in the repo) - every
 * species' face rebuilt from them.
 */
class PbrArtTest {
    private fun be16(v: Int) = byteArrayOf((v shr 8).toByte(), v.toByte())
    private fun be32(v: Int) = be16(v ushr 16) + be16(v and 0xFFFF)

    @Test fun lzssUnpacksLiteralsAndCopies() {
        // Flags 0b11111110 (LSB first): a copy, then seven literals. The copy reads 3 bytes of the window's zeros.
        val packed = byteArrayOf(0xFE.toByte(), 0x00, 0xF0.toByte(), 'A'.code.toByte(), 'B'.code.toByte(), 'C'.code.toByte(),
            'D'.code.toByte(), 'E'.code.toByte(), 'F'.code.toByte(), 'G'.code.toByte())
        val out = Lzss.unpack(packed, 0, packed.size, 10)
        assertArrayEquals(byteArrayOf(0, 0, 0) + "ABCDEFG".encodeToByteArray(), out)
    }

    @Test fun decodesAnIndexedTextureInTiles() {
        // 8 x 4: one GX tile, pixels 0..31 in reading order; palette 0 transparent, i = opaque grey i * 8.
        val header = ByteArray(0x80)
        be16(8).copyInto(header, 0); be16(4).copyInto(header, 2)
        be32(0x80).copyInto(header, 0x28); be32(0xA0).copyInto(header, 0x48)
        val pixels = ByteArray(32) { it.toByte() }
        val palette = ByteArray(512).also { p ->
            for (i in 1 until 32) be16(0x8000 or (i shl 10) or (i shl 5) or i).copyInto(p, 2 * i)
        }
        val img = GxTexture.decode(header + pixels + palette)!!
        assertEquals(8 to 4, img.width to img.height)
        assertEquals(0, img.argb[0] ushr 24)                       // index 0: transparent
        assertEquals(GxTexture.rgb5a3(0x8000 or (9 shl 10) or (9 shl 5) or 9), img.argb[9])   // row 1, x 1
    }

    @Test fun readsAnArchivesPackedFile() {
        val body = "HELLO".encodeToByteArray()
        val packed = byteArrayOf(0x1F) + body                          // five literals
        val lz = "LZSS".encodeToByteArray() + be32(body.size) + be32(packed.size + 0x10) + ByteArray(4) + packed
        val head = ByteArray(0x60)
        "FSYS".encodeToByteArray().copyInto(head, 0)
        be32(1).copyInto(head, 0x0C)
        be32(0x60).copyInto(head, 0x40)
        val tableAt = 0x60
        val entryAt = 0x70
        val dataAt = 0x100
        val archive = ByteArray(dataAt + lz.size)
        head.copyInto(archive, 0)
        be32(entryAt).copyInto(archive, tableAt)
        be16(0x1234).copyInto(archive, entryAt)
        be32(dataAt).copyInto(archive, entryAt + 4)
        be32(body.size).copyInto(archive, entryAt + 8)
        be32(0x80000000.toInt()).copyInto(archive, entryAt + 0x0C)
        be32(packed.size).copyInto(archive, entryAt + 0x14)
        lz.copyInto(archive, dataAt)
        assertArrayEquals(body, Fsys.files(archive)[0x1234])
    }

    @Test fun readsTheSpeciesTable() {
        val table = be32(2) + be32(0x10) + be32(0x10) + ByteArray(4) +
            be16(0x2286) + ByteArray(14) + be16(0x2287) + ByteArray(14)
        assertEquals(listOf(0x2286, 0x2287), PbrArt.faceIds(table))
        val withFemale = be32(1) + be32(0x10) + be32(0x10) + ByteArray(4) + be16(0x2288) + ByteArray(6) + be16(0x2289) + ByteArray(6)
        assertEquals(listOf(0x2289), PbrArt.faceIds(withFemale, female = true))
    }

    @Test fun rebuildsEveryFaceFromTheDisc() {
        val dir = System.getenv("POKEDAISY_PBR_FILES")?.let(::File)
        assumeTrue("POKEDAISY_PBR_FILES not set", dir != null && File(dir, PbrArt.FACE_ARCHIVE).exists())
        val out = Files.createTempDirectory("pbr-faces").toFile()
        try {
            assertTrue(PbrArt.extract(File(dir, PbrArt.FACE_ARCHIVE).readBytes(), File(dir, PbrArt.TABLE_ARCHIVE).readBytes(), out.toOkioPath()))
            assertTrue(PbrArt.extracted(out.toOkioPath()))
            for (species in listOf(1, 25, 493)) {
                assertTrue("$species", File(out, "${PbrArt.FACES}/$species.png").length() > 100)
                assertTrue("$species shiny", File(out, "${PbrArt.FACES}/shiny/$species.png").length() > 100)
            }
            // Female faces for every species: PIKACHU's apart (the game draws her tail), BULBASAUR's the male one again.
            val f = "${PbrArt.FACES}/${PbrArt.FEMALE}"
            assertTrue(File(out, "$f/25.png").length() > 100 && File(out, "$f/shiny/25.png").length() > 100)
            assertTrue(!File(out, "$f/25.png").readBytes().contentEquals(File(out, "${PbrArt.FACES}/25.png").readBytes()))
            assertArrayEquals(File(out, "${PbrArt.FACES}/1.png").readBytes(), File(out, "$f/1.png").readBytes())
            // The table's first record is BULBASAUR's (the US disc's file 0x2286).
            val table = Fsys.files(File(dir, PbrArt.TABLE_ARCHIVE).readBytes())[PbrArt.TABLE_FILE]!!
            assertEquals(0x2286, PbrArt.faceIds(table).first())
        } finally {
            out.deleteRecursively()
        }
    }
}
