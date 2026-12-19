package com.pokedaisy.app.n3ds

import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** [N3dsTexturePack]: a pack lands where Azahar looks, only its pictures and pack.json, and hostile zips are turned away. */
class N3dsTexturePackTest {
    private val dir = Files.createTempDirectory("texpack").toFile().apply { deleteOnExit() }
    private val root = File(dir, "user")
    private val title = 0x0004000000055D00L

    private fun zip(name: String, vararg entries: Pair<String, ByteArray>): File = File(dir, name).also { f ->
        ZipOutputStream(f.outputStream()).use { z ->
            for ((path, bytes) in entries) { z.putNextEntry(ZipEntry(path)); z.write(bytes); z.closeEntry() }
        }
    }

    private val json = """{"author":"someone","version":"1.0.0","description":"A pack","options":{"skip_mipmap":true,"flip_png_files":true,"use_new_hash":false}}"""

    @Test fun unpacksPicturesAndItsSettingsOnly() {
        val pack = zip("pack.zip",
            "0004000000055D00.ini" to "[Renderer]".toByteArray(),
            "pack.json" to json.toByteArray(),
            "My Pack/bag/tex1_32x32_0EF07A46C9ABE85B_4_mip0.png" to ByteArray(10),
            "My Pack/vs/tex1_64x64_F2F4DF5442E81D94_13_mip0.png" to ByteArray(20),
            "My Pack/readme.txt" to "hi".toByteArray(),
            "My Pack/run.sh" to "rm -rf".toByteArray(),
        )
        assertTrue(N3dsTexturePack.looksLikePack(pack))
        assertNull(N3dsTexturePack.installed(root, title))
        val info = N3dsTexturePack.install(pack, root, title)
        assertEquals(2, info.textures)
        assertEquals(30L, info.bytes)
        assertEquals("someone", info.author)
        val folder = File(root, "load/textures/0004000000055D00")
        assertEquals(folder, N3dsTexturePack.folder(root, title))
        assertTrue(File(folder, "My Pack/bag/tex1_32x32_0EF07A46C9ABE85B_4_mip0.png").isFile)
        assertTrue(File(folder, "pack.json").isFile)
        assertFalse(File(folder, "0004000000055D00.ini").exists())
        assertFalse(File(folder, "My Pack/run.sh").exists())
        assertEquals(2, N3dsTexturePack.installed(root, title)?.textures)
        // Another pack replaces it whole; removing it leaves nothing.
        N3dsTexturePack.install(zip("two.zip", "tex1_8x8_328DCAE0DE364B0B_0_mip0.png" to ByteArray(4)), root, title)
        assertFalse(File(folder, "My Pack").exists())
        assertEquals(1, N3dsTexturePack.installed(root, title)?.textures)
        N3dsTexturePack.remove(root, title)
        assertNull(N3dsTexturePack.installed(root, title))
    }

    /** A zip from Windows' own zipper keeps names in the DOS code page with no UTF-8 mark: "Pokémon" then isn't UTF-8, and
     * the pack failed with "check there's free space" (Discord, 1.7.1-beta.2: an Alpha Sapphire pack on a Thor Max). */
    @Test fun unpacksAZipWithDosNames() {
        val pack = File(dir, "dos.zip").also { f ->
            ZipOutputStream(f.outputStream(), charset("IBM437")).use { z ->
                for ((path, bytes) in listOf("Pokémon AS HD/pack.json" to json.toByteArray(),
                        "Pokémon AS HD/bag/tex1_32x32_0EF07A46C9ABE85B_4_mip0.png" to ByteArray(10))) {
                    z.putNextEntry(ZipEntry(path)); z.write(bytes); z.closeEntry()
                }
            }
        }
        assertTrue(N3dsTexturePack.looksLikePack(pack))
        val info = N3dsTexturePack.install(pack, root, title)
        assertEquals(1, info.textures)
        assertEquals("someone", info.author)
        assertTrue(File(N3dsTexturePack.folder(root, title), "Pokémon AS HD/bag/tex1_32x32_0EF07A46C9ABE85B_4_mip0.png").isFile)
    }

    @Test fun refusesWhatIsNotAPackAndKeepsTheOldOne() {
        N3dsTexturePack.install(zip("ok.zip", "tex1_8x8_328DCAE0DE364B0B_0_mip0.png" to ByteArray(4)), root, title)
        val rom = zip("rom.zip", "game.gba" to ByteArray(100))
        assertFalse(N3dsTexturePack.looksLikePack(rom))
        assertEquals(N3dsTexturePack.Reason.NOT_A_PACK,
            assertThrows(N3dsTexturePack.Refused::class.java) { N3dsTexturePack.install(rom, root, title) }.reason)
        // A picture that would climb out of the folder.
        val climbing = zip("climb.zip", "a/../../../tex1_8x8_328DCAE0DE364B0B_0_mip0.png" to ByteArray(4))
        assertEquals(N3dsTexturePack.Reason.DAMAGED,
            assertThrows(N3dsTexturePack.Refused::class.java) { N3dsTexturePack.install(climbing, root, title) }.reason)
        assertFalse(File(root, "tex1_8x8_328DCAE0DE364B0B_0_mip0.png").exists())
        assertEquals(1, N3dsTexturePack.installed(root, title)?.textures)
        // A pack.json that isn't one is left out rather than handed to the emulator.
        val badJson = zip("bad.zip", "pack.json" to "{nope".toByteArray(), "tex1_8x8_328DCAE0DE364B0B_0_mip0.png" to ByteArray(4))
        N3dsTexturePack.install(badJson, root, title)
        assertFalse(File(N3dsTexturePack.folder(root, title), "pack.json").exists())
    }

    /** The player's own pack, when it's here. */
    @Test fun aRealPack() {
        val pack = File(System.getProperty("user.home"), "Downloads/roms 2026-11-28/XY_Legacy_Texture_Pack.zip")
        assumeTrue(pack.isFile)
        assertTrue(N3dsTexturePack.looksLikePack(pack))
        val info = N3dsTexturePack.install(pack, root, title)
        assertTrue(info.textures > 2000)
        assertEquals("citra", info.author)
        assertNotNull(N3dsTexturePack.installed(root, title))
    }
}
