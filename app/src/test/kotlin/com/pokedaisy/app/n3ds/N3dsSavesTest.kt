package com.pokedaisy.app.n3ds

import com.pokedaisy.app.GameSaves
import com.pokedaisy.app.exportFile
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** LOAD SAVE on a 3DS game: the picked `main` goes into Azahar's folder, never beside the GBA saves. */
class N3dsSavesTest {
    @get:Rule val tmp = TemporaryFolder()

    private val xy = 0x65600

    /** 3DS DATA's CHANGE FOLDER: what the new folder lacks is copied, nothing there is written over, a save in both is
     * reported, and the shader caches stay behind. */
    @Test fun changingTheFolderCopiesOnlyWhatIsMissing() {
        val from = tmp.newFolder("old")
        val to = tmp.newFolder("azahar")
        fun main(root: File, id: Long, b: Byte) = File(N3dsSaves.saveFolder(root, id), "main").apply { parentFile.mkdirs(); writeBytes(ByteArray(64) { b }) }
        main(from, N3dsCart.POKEMON_X_USA, 1)
        main(from, N3dsCart.POKEMON_Y_USA, 2)
        File(from, "shaders/vulkan/cache.bin").apply { parentFile.mkdirs(); writeBytes(ByteArray(8)) }
        main(to, N3dsCart.POKEMON_Y_USA, 9)   // Azahar's own Y save
        val done = N3dsSaves.copyInto(from, to)
        assertEquals(1, done.copied)
        assertEquals(1, done.kept)
        assertEquals(0, done.failed)
        assertEquals(listOf(N3dsCart.POKEMON_Y_USA), done.savesInBoth)
        assertArrayEquals(ByteArray(64) { 1 }, File(N3dsSaves.saveFolder(to, N3dsCart.POKEMON_X_USA), "main").readBytes())
        assertArrayEquals(ByteArray(64) { 9 }, File(N3dsSaves.saveFolder(to, N3dsCart.POKEMON_Y_USA), "main").readBytes())
        assertArrayEquals(ByteArray(64) { 2 }, File(N3dsSaves.saveFolder(from, N3dsCart.POKEMON_Y_USA), "main").readBytes())
        assertFalse(File(to, "shaders").exists())
        assertTrue(to.walkTopDown().none { it.name.endsWith(".pokedaisy-copy") })
    }

    /** A player picked `Azahar` (a desktop Azahar's portable folder, its files in `Azahar/User`), so PokeDaisy made an
     * `sdmc` of its own beside `User`. Picking again lands on `User`, which is inside the folder in use: PokeDaisy's saves
     * go there, Azahar's stay, and nothing of `User` is copied into itself. */
    @Test fun azaharsUserFolderInsideTheFolderInUse() {
        val azahar = tmp.newFolder("Azahar")
        fun main(root: File, id: Long, b: Byte) = File(N3dsSaves.saveFolder(root, id), "main").apply { parentFile.mkdirs(); writeBytes(ByteArray(64) { b }) }
        val user = File(azahar, "User")
        main(user, N3dsCart.POKEMON_Y_USA, 9)   // Azahar's own Y save
        File(user, "nand/data/sys.bin").apply { parentFile.mkdirs(); writeBytes(ByteArray(8)) }
        main(azahar, N3dsCart.POKEMON_X_USA, 1) // made by PokeDaisy
        assertEquals(user, N3dsSaves.azaharFolder(azahar))
        assertEquals(user, N3dsSaves.azaharFolder(user))
        val plain = tmp.newFolder("plain")
        assertEquals(plain, N3dsSaves.azaharFolder(plain))

        val done = N3dsSaves.copyInto(azahar, user)
        assertEquals(1, done.copied)
        assertEquals(0, done.failed)
        assertArrayEquals(ByteArray(64) { 1 }, File(N3dsSaves.saveFolder(user, N3dsCart.POKEMON_X_USA), "main").readBytes())
        assertArrayEquals(ByteArray(64) { 9 }, File(N3dsSaves.saveFolder(user, N3dsCart.POKEMON_Y_USA), "main").readBytes())
        assertFalse(File(user, "User").exists())

        // And back: the folder in use inside the one picked.
        val back = N3dsSaves.copyInto(user, azahar)
        assertEquals(0, back.failed)
        assertArrayEquals(ByteArray(64) { 9 }, File(N3dsSaves.saveFolder(azahar, N3dsCart.POKEMON_Y_USA), "main").readBytes())
        assertFalse(File(user, "User").exists())
    }

    @Test fun aNewSaveGetsItsFormatFile() {
        val root = tmp.newFolder("n3ds")
        val picked = ByteArray(xy) { (it * 7).toByte() }
        val result = N3dsSaves.load(root, N3dsCart.POKEMON_Y_LEGACY, picked)
        assertTrue(result is GameSaves.Result.Loaded)
        val folder = N3dsSaves.saveFolder(root, N3dsCart.POKEMON_Y_LEGACY)
        assertTrue(folder.path.endsWith("title/00040000/0e4c3200/data/00000001"))
        assertArrayEquals(picked, File(folder, "main").readBytes())
        // Without its format file the game would format the save away at boot (N3dsSaves' doc).
        assertEquals(16, File(folder.parentFile, "00000001.metadata").length())
        // Nothing but the save's own file in the archive's folder.
        assertEquals(listOf("main"), folder.list()!!.toList())
    }

    @Test fun theCurrentSaveIsBackedUpFirst() {
        val root = tmp.newFolder("n3ds")
        val folder = N3dsSaves.saveFolder(root, N3dsCart.POKEMON_X_USA).apply { mkdirs() }
        val old = ByteArray(xy) { 1 }
        File(folder, "main").writeBytes(old)
        val picked = ByteArray(xy) { 2 }
        assertTrue(N3dsSaves.load(root, N3dsCart.POKEMON_X_USA, picked) is GameSaves.Result.Loaded)
        assertArrayEquals(picked, File(folder, "main").readBytes())
        val backups = File(root, "backups/" + java.lang.Long.toHexString(N3dsCart.POKEMON_X_USA)).listFiles()!!
        assertEquals(1, backups.size)
        assertArrayEquals(old, File(backups[0], "main").readBytes())
    }

    /** RESTORE BACKUP's list: the copy LOAD SAVE took of the save it replaced, and restoring it brings that save back. */
    @Test fun aBackupIsListedAndRestores() {
        val root = tmp.newFolder("n3ds")
        val folder = N3dsSaves.saveFolder(root, N3dsCart.POKEMON_X_USA).apply { mkdirs() }
        val old = ByteArray(xy) { 1 }
        File(folder, "main").writeBytes(old)
        assertTrue(N3dsSaves.backups(root, N3dsCart.POKEMON_X_USA).isEmpty())
        assertTrue(N3dsSaves.load(root, N3dsCart.POKEMON_X_USA, ByteArray(xy) { 2 }) is GameSaves.Result.Loaded)
        val kept = N3dsSaves.backups(root, N3dsCart.POKEMON_X_USA).single()
        assertEquals("main", kept.name)
        assertArrayEquals(old, kept.readBytes())
        assertTrue(N3dsSaves.load(root, N3dsCart.POKEMON_X_USA, kept.readBytes()) is GameSaves.Result.Loaded)
        assertArrayEquals(old, File(folder, "main").readBytes())
        assertTrue(N3dsSaves.backups(root, N3dsCart.POKEMON_Y_USA).isEmpty())
    }

    @Test fun anotherGamesSaveIsRefusedAndNothingChanges() {
        val root = tmp.newFolder("n3ds")
        val folder = N3dsSaves.saveFolder(root, N3dsCart.POKEMON_SUN_USA).apply { mkdirs() }
        val old = ByteArray(0x6BE00) { 3 }
        File(folder, "main").writeBytes(old)
        // An X / Y save picked for Sun, and a GBA one.
        for (wrong in listOf(ByteArray(xy), ByteArray(0x20000))) {
            assertTrue(N3dsSaves.load(root, N3dsCart.POKEMON_SUN_USA, wrong) is GameSaves.Result.Failed)
        }
        assertArrayEquals(old, File(folder, "main").readBytes())
        assertFalse(File(folder.parentFile, "main.tmp").exists())
    }

    /** EXPORT SAVE on a 3DS game copies Azahar's `main` out, even with a same-name battery file beside the ROM. */
    @Test fun exportPicksAzaharsMainNotABatteryFile() {
        val root = tmp.newFolder("n3ds")
        val roms = tmp.newFolder("roms")
        val rom = File(roms, "Pokemon X.3ds").apply {
            val b = ByteArray(0x4200)
            "NCSD".toByteArray().copyInto(b, 0x100)
            for (i in 0 until 8) b[0x108 + i] = (N3dsCart.POKEMON_X_USA ushr (8 * i)).toByte()
            b[0x120] = 0x20
            "NCCH".toByteArray().copyInto(b, 0x4100)
            b[0x4000 + 0x18F] = 0x04
            writeBytes(b)
        }
        val battery = File(roms, "Pokemon X.sav").apply { writeBytes(ByteArray(0x20000) { 9 }) }
        val main = N3dsSaves.mainFile(root, N3dsCart.POKEMON_X_USA).apply { parentFile.mkdirs(); writeBytes(ByteArray(xy) { 5 }) }
        var askedBattery = false
        assertEquals(main, GameSaves.exportFile(rom, root) { askedBattery = true; battery })
        assertFalse(askedBattery)
        // 0x76000 (Omega Ruby / Alpha Sapphire), the biggest `main`, is under the export's size limit.
        assertTrue(0x76000 <= GameSaves.MAX_BYTES)

        // A GBA game still exports its battery save.
        val gba = File(roms, "Pokemon Emerald.gba").apply { writeBytes(ByteArray(0x200)) }
        assertEquals(battery, GameSaves.exportFile(gba, root) { battery })
    }

    // ---- the copy with the player's saves (copyFor / exportTo / importIfNewer) ------------------------------------

    private fun game(root: File, bytes: ByteArray, time: Long): File {
        val folder = N3dsSaves.saveFolder(root, N3dsCart.POKEMON_X_USA).apply { mkdirs() }
        return File(folder, "main").apply { writeBytes(bytes); setLastModified(time) }
    }

    @Test fun theSaveIsCopiedOutWithItsTime() {
        val root = tmp.newFolder("n3ds")
        val main = game(root, ByteArray(xy) { 4 }, 1_000_000_000_000)
        val copy = File(tmp.newFolder("saves"), "Pokemon X.sav")
        assertTrue(N3dsSaves.exportTo(root, N3dsCart.POKEMON_X_USA, copy))
        assertArrayEquals(main.readBytes(), copy.readBytes())
        assertEquals(main.lastModified(), copy.lastModified())
        assertFalse(File(copy.parentFile, "Pokemon X.sav.tmp").exists())
        // Copied out and nothing changed since: nothing comes back in at the next boot.
        assertEquals(null, N3dsSaves.importIfNewer(root, N3dsCart.POKEMON_X_USA, copy))
    }

    @Test fun anEditedCopyComesInBeforeTheBootAndTheGamesSaveIsBackedUp() {
        val root = tmp.newFolder("n3ds")
        val old = ByteArray(xy) { 5 }
        val main = game(root, old, 1_000_000_000_000)
        val copy = File(tmp.newFolder("saves"), "Pokemon X.sav")
        assertTrue(N3dsSaves.exportTo(root, N3dsCart.POKEMON_X_USA, copy))
        val edited = ByteArray(xy) { 6 }
        copy.writeBytes(edited)
        copy.setLastModified(1_000_000_060_000)
        // A close in between doesn't write the game's older save over the edit.
        assertFalse(N3dsSaves.exportTo(root, N3dsCart.POKEMON_X_USA, copy))
        assertArrayEquals(edited, copy.readBytes())
        assertTrue(N3dsSaves.importIfNewer(root, N3dsCart.POKEMON_X_USA, copy) is GameSaves.Result.Loaded)
        assertArrayEquals(edited, main.readBytes())
        val backups = File(root, "backups/" + java.lang.Long.toHexString(N3dsCart.POKEMON_X_USA)).listFiles()!!
        assertArrayEquals(old, File(backups.single(), "main").readBytes())
    }

    @Test fun aNewerGameSaveReplacesAnOlderCopy() {
        val root = tmp.newFolder("n3ds")
        val copy = File(tmp.newFolder("saves"), "Pokemon X.sav").apply { writeBytes(ByteArray(xy) { 7 }); setLastModified(1_000_000_000_000) }
        val main = game(root, ByteArray(xy) { 8 }, 1_000_000_060_000)
        assertEquals(null, N3dsSaves.importIfNewer(root, N3dsCart.POKEMON_X_USA, copy))
        assertTrue(N3dsSaves.exportTo(root, N3dsCart.POKEMON_X_USA, copy))
        assertArrayEquals(main.readBytes(), copy.readBytes())
    }

    @Test fun aCopyOfTheWrongSizeIsLeftAlone() {
        val root = tmp.newFolder("n3ds")
        val main = game(root, ByteArray(xy) { 9 }, 1_000_000_000_000)
        // A GBA game's save under the same name.
        val copy = File(tmp.newFolder("saves"), "Pokemon X.sav").apply { writeBytes(ByteArray(0x20000)); setLastModified(1_000_000_060_000) }
        assertEquals(null, N3dsSaves.importIfNewer(root, N3dsCart.POKEMON_X_USA, copy))
        assertArrayEquals(ByteArray(xy) { 9 }, main.readBytes())
    }

    @Test fun aSaveInTheCopysPlaceWithNoGameSaveYetComesIn() {
        val root = tmp.newFolder("n3ds")
        val copy = File(tmp.newFolder("saves"), "Pokemon X.sav").apply { writeBytes(ByteArray(xy) { 10 }) }
        assertTrue(N3dsSaves.importIfNewer(root, N3dsCart.POKEMON_X_USA, copy) is GameSaves.Result.Loaded)
        assertArrayEquals(copy.readBytes(), File(N3dsSaves.saveFolder(root, N3dsCart.POKEMON_X_USA), "main").readBytes())
    }
}
