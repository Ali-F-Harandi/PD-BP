package com.pokedaisy.app.n3ds

import com.pokedaisy.app.SaveFileEdits
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** A 3DS game's closed save, read and written by the save tools: which file, and never without its backup. */
class N3dsClosedSaveTest {
    @get:Rule val tmp = TemporaryFolder()
    private val x = N3dsCart.POKEMON_X_USA
    private fun save(fill: Int) = ByteArray(0x65600) { fill.toByte() }

    private fun setUp(): Triple<File, File, File> {
        val root = tmp.newFolder("n3ds").canonicalFile
        val main = N3dsSaves.mainFile(root, x).apply { parentFile!!.mkdirs(); writeBytes(save(1)) }
        val copy = File(tmp.root, "X.sav").apply { writeBytes(save(1)) }
        return Triple(root, main, copy)
    }

    @Test
    fun theFileIsTheOneTheGameStartsFrom() {
        val (root, main, copy) = setUp()
        main.setLastModified(1_000_000); copy.setLastModified(2_000_000)
        assertEquals("the same save in both", main, N3dsSaves.current(root, x, copy))
        copy.writeBytes(save(2)); copy.setLastModified(2_000_000)
        assertEquals("an edit waiting", copy, N3dsSaves.current(root, x, copy))
        copy.setLastModified(500_000)
        assertEquals("an old copy", main, N3dsSaves.current(root, x, copy))
        copy.writeBytes(ByteArray(10)); copy.setLastModified(2_000_000)
        assertEquals("another game's", main, N3dsSaves.current(root, x, copy))
        assertEquals(main, N3dsSaves.current(root, x, null))
    }

    @Test
    fun anEditBacksUpTheGamesOwnSaveFirst() {
        val (root, main, _) = setUp()
        val r = SaveFileEdits.write(main, save(1), save(3)) { error("the .sav backups aren't for a main") }
        assertTrue("$r", r is SaveFileEdits.Result.Written)
        assertArrayEquals(save(3), main.readBytes())
        assertArrayEquals(save(1), (r as SaveFileEdits.Result.Written).backup.readBytes())
        assertEquals("nothing left among the game's files", listOf("main"), main.parentFile!!.list()!!.toList())
        // Again within the second: both older saves stay.
        assertTrue(SaveFileEdits.write(main, save(3), save(4)) { null } is SaveFileEdits.Result.Written)
        assertEquals(listOf(3, 1), N3dsSaves.backups(root, x).map { it.readBytes()[0].toInt() })
    }

    @Test
    fun aSaveChangedSinceIsLeftAlone() {
        val (root, main, _) = setUp()
        assertTrue(SaveFileEdits.write(main, save(9), save(3)) { null } is SaveFileEdits.Result.Failed)
        assertArrayEquals(save(1), main.readBytes())
        assertEquals(0, N3dsSaves.backups(root, x).size)
    }

    @Test
    fun aMainOutsideTheGamesFoldersIsNotWritten() {
        val stray = File(tmp.newFolder("elsewhere"), "main").apply { writeBytes(save(1)) }
        assertTrue(SaveFileEdits.write(stray, save(1), save(3)) { null } is SaveFileEdits.Result.Failed)
        assertArrayEquals(save(1), stray.readBytes())
    }
}
