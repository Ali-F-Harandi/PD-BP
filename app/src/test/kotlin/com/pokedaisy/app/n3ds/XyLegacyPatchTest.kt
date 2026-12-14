package com.pokedaisy.app.n3ds

import com.pokedaisy.app.n3ds.N3dsImage.Companion.le32
import com.pokedaisy.app.n3ds.N3dsImage.Companion.le64
import com.pokedaisy.app.n3ds.N3dsImage.Companion.sha256
import com.pokedaisy.app.n3ds.N3dsImage.Companion.u32
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * [XyLegacyPatch] on the player's own files (skipped without them): X Legacy / Y Legacy v1.0's patch sets over the
 * decrypted Pokemon X / Y carts, the result read back and its hashes worked out again. Slow (it writes 1.8 GB a game),
 * so it's opt-in: `POKEDAISY_XY_LEGACY=1` (and `POKEDAISY_XY_LEGACY_KEEP=<folder>` keeps the games it builds).
 */
class XyLegacyPatchTest {
    private val home = File(System.getProperty("user.home"))
    private val carts = File(home, "Downloads/Game ROMs & Emulation/3ds")
    private val patches = File(home, "Downloads/Game ROMs & Emulation/patches/Pokemon X and Y Legacy (v1.0)")

    private fun build(patchName: String, cartName: String, titleId: Long, game: String) {
        val zip = File(patches, patchName)
        val cart = File(carts, cartName)
        assumeTrue(System.getenv("POKEDAISY_XY_LEGACY") == "1" && zip.isFile && cart.isFile)
        assertTrue(XyLegacyPatch.looksLikePatch(zip))
        val patch = XyLegacyPatch.open(zip)
        assertEquals(game, patch.game)
        assertEquals(titleId, patch.titleId)
        val keep = System.getenv("POKEDAISY_XY_LEGACY_KEEP")?.let(::File)
        val dir = keep ?: Files.createTempDirectory("xylegacy").toFile()
        val out = File(dir, "Pokemon $game Legacy (v1.0).3ds")
        try {
            N3dsImage(cart).use { base ->
                assertNull(patch.mismatch(base))
                patch.build(base, File(dir, "work-$game"), out)
                N3dsImage(out).use { made ->
                    assertEquals(titleId, made.titleId)
                    assertEquals(titleId, made.programId)
                    assertTrue(made.decrypted)
                    assertEquals(base.romFiles.map { it.path }.sorted(), made.romFiles.map { it.path }.sorted())
                    // The header's hashes, from the bytes on disk.
                    assertArrayEquals(sha256(made.exheader, 0, 0x400), made.ncch.copyOfRange(0x160, 0x180))
                    assertEquals(0, made.exheader[0x0D].toInt() and 1)
                    RandomAccessFile(out, "r").use { raf ->
                        fun read(at: Long, n: Int) = ByteArray(n).also { raf.seek(at); raf.readFully(it) }
                        val exefsAt = made.ncchAt + u32(made.ncch, 0x1A0) * 0x200
                        assertArrayEquals(sha256(read(exefsAt, 0x200)), made.ncch.copyOfRange(0x1C0, 0x1E0))
                        val romfsAt = made.ncchAt + u32(made.ncch, 0x1B0) * 0x200
                        val region = read(romfsAt, (u32(made.ncch, 0x1B8) * 0x200).toInt())
                        assertArrayEquals(sha256(region), made.ncch.copyOfRange(0x1E0, 0x200))
                        // The master hash is level 1's first block's; level 2's first hash is level 3's first block's.
                        val master = le32(region, 8)
                        val level3At = romfsAt + N3dsImage.roundUp(0x60L + master, 0x1000)
                        val level1At = level3At + N3dsImage.roundUp(le64(region, 0x44), 0x1000)
                        val level2At = level1At + N3dsImage.roundUp(le64(region, 0x14), 0x1000)
                        assertArrayEquals(sha256(read(level1At, 0x1000)), region.copyOfRange(0x60, 0x80))
                        assertArrayEquals(sha256(read(level3At, 0x1000)), read(level2At, 32))
                        assertEquals(raf.length(), made.ncchAt + u32(made.ncch, 0x104) * 0x200)
                    }
                    // An untouched file is the base's, byte for byte, at its new place.
                    val same = made.romFiles.first { it.path.startsWith("sound/") && it.size < (8 shl 20) }
                    assertArrayEquals(base.readRom(base.romFile(same.path)!!), made.readRom(same))
                }
            }
        } finally {
            if (keep == null) dir.deleteRecursively()
        }
    }

    @Test fun xLegacy() = build("X_Legacy_V1.0_patches.zip", "Pokemon X (USA) (En,Ja,Fr,De,Es,It,Ko).3ds", 0x000400000E4C3100L, "X")
    @Test fun yLegacy() = build("Y_Legacy_V1.0_patches.zip", "Pokemon Y (USA) (En,Ja,Fr,De,Es,It,Ko).3ds", 0x000400000E4C3200L, "Y")

    @Test fun deltaAndRecipeFormats() {
        // RDP2: copy 4 from 2, 3 bytes of its own, copy 2 from 0.
        val source = "abcdefgh".toByteArray()
        val delta = java.io.ByteArrayOutputStream().apply {
            fun q(v: Long) = write(ByteArray(8).also { N3dsImage.put64(it, 0, v) })
            write("RDP2".toByteArray()); q(8); q(9); write(ByteArray(4)); write(byteArrayOf(3, 0, 0, 0))
            write(0); q(2); q(4)
            write(1); q(3); write("XYZ".toByteArray())
            write(0); q(0); q(2)
        }.toByteArray()
        assertEquals("cdefXYZab", String(XyLegacyPatch.rdp2(source, delta)))
        // LZR2 over "abcabcabcabc": three literals, then one token copying 9 from 3 back; LZ11 reads it back.
        val raw = "abcabcabcabc".toByteArray()
        val recipe = java.io.ByteArrayOutputStream().apply {
            fun q(v: Long) = write(ByteArray(8).also { N3dsImage.put64(it, 0, v) })
            write("LZR2".toByteArray()); q(12); q(4 + 1 + 3 + 2); write(byteArrayOf(1, 0, 0, 0)); write(byteArrayOf(2, 0, 0, 0))
            write(0x10); write(0x80); write(0x02)
        }.toByteArray()
        val packed = XyLegacyPatch.lzr2(raw, recipe)
        assertEquals(10, packed.size)
        assertArrayEquals(raw, XyLegacyPatch.Lz11.unpack(packed))
    }
}
