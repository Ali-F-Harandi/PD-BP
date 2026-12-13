package com.pokedaisy.app.n3ds

import com.pokedaisy.app.GameSaves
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
}
