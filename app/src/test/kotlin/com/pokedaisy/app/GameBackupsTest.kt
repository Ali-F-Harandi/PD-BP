package com.pokedaisy.app

import com.pokedaisy.app.n3ds.N3dsCart
import com.pokedaisy.app.n3ds.N3dsSaves
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** RESTORE BACKUP's named backups: kept through every rotation, never a save or a dated backup changed. */
class GameBackupsTest {
    @get:Rule val tmp = TemporaryFolder()

    private val settings = SaveBackups.Settings(keep = 3)
    private fun bytes(n: Int, size: Int = 1024) = ByteArray(size) { n.toByte() }
    private fun File.with(n: Int) = also { it.parentFile!!.mkdirs(); it.writeBytes(bytes(n)) }
    private fun backups(save: File, s: SaveBackups.Settings = settings) = GameBackups.ofSave(save, listOf(save.nameWithoutExtension), s)
    private fun GameBackups.named() = list().backups.filter { it.name != null }

    @Test fun aNamedBackupOutlivesTheRotation() {
        val save = File(tmp.root, "Emerald.sav").with(1)
        SaveBackups.snapshot(save, now = 1_000_000L, settings = settings)
        val b = backups(save)
        b.keep(b.list().backups.single().source, "Before the gym")
        repeat(30) { i -> save.with(i + 2); SaveBackups.snapshot(save, now = 10_000_000L * (i + 1), settings = settings) }
        assertEquals(3, SaveBackups.list(save, settings).size)
        val kept = b.named().single()
        assertEquals("Before the gym", kept.name)
        assertArrayEquals(bytes(1), kept.source.readBytes())
        assertEquals(4, b.list().backups.size)
        assertEquals("the named one leads the list", kept.source, b.list().backups.first().source)
    }

    @Test fun namingADatedBackupShowsItOnceAndLeavesItInPlace() {
        val save = File(tmp.root, "Emerald.sav").with(1)
        val dated = SaveBackups.snapshot(save, now = 1_000_000L, settings = settings)!!
        val b = backups(save)
        val before = b.list().backups.single().date
        b.keep(dated, "One")
        val row = b.list().backups.single()
        assertEquals("One", row.name)
        assertEquals("its own date, not the day it was named", before, row.date)
        assertTrue(dated.isFile)
        b.delete(row.source)
        assertEquals("the dated copy is back once its named one is deleted", listOf(dated.absoluteFile), b.list().backups.map { it.source.absoluteFile })
    }

    @Test fun theSaveItselfCanBeNamedAndIsNeverTouched() {
        val save = File(tmp.root, "Emerald.srm").with(7)
        val stamp = save.lastModified()
        val b = backups(save)
        assertTrue(b.list().hasSave)
        b.keep(null, "Now")
        b.keep(null, "Now")
        assertEquals("the same name twice keeps both", 2, b.named().size)
        b.rename(b.named().first().source, "Later")
        assertEquals(setOf("Now", "Later"), b.named().map { it.name }.toSet())
        assertTrue(b.named().all { it.source.extension == "srm" })
        assertArrayEquals(bytes(7), save.readBytes())
        assertEquals(stamp, save.lastModified())
        b.named().forEach { b.delete(it.source) }
        assertTrue(save.isFile)
        assertTrue(b.list().backups.isEmpty())
    }

    @Test fun onlyANamedBackupIsRenamedOrDeleted() {
        val save = File(tmp.root, "Emerald.sav").with(1)
        val dated = SaveBackups.snapshot(save, now = 1_000_000L, settings = settings)!!
        val b = backups(save)
        for (f in listOf(save, dated)) {
            assertThrows(Exception::class.java) { b.delete(f) }
            assertThrows(Exception::class.java) { b.rename(f, "X") }
            assertTrue(f.isFile)
        }
    }

    @Test fun anotherGamesNamedBackupsStayOutAndAPickedFolderIsUsed() {
        val folder = tmp.newFolder("backups")
        val custom = SaveBackups.Settings(folder = folder)
        val a = File(tmp.root, "saves/Emerald.sav").with(1)
        val k = File(tmp.root, "saves/Emerald Kaizo.sav").with(2)
        backups(a).keep(null, "Old place")
        backups(a, custom).keep(null, "New place")
        backups(k, custom).keep(null, "Kaizo")
        assertTrue(File(folder, NamedBackups.FOLDER).listFiles()!!.isNotEmpty())
        assertEquals(setOf("Old place", "New place"), backups(a, custom).named().map { it.name }.toSet())
        assertEquals(listOf("Kaizo"), backups(k, custom).named().map { it.name })
    }

    @Test fun nothingToListWithoutASave() {
        val b = backups(File(tmp.root, "None.sav"))
        assertFalse(b.list().hasSave)
        assertTrue(b.list().backups.isEmpty())
        assertThrows(Exception::class.java) { b.keep(null, "X") }
        assertFalse(File(tmp.root, SaveBackups.DIR_NAME + "/" + NamedBackups.FOLDER).listFiles().orEmpty().isNotEmpty())
    }

    @Test fun a3dsGamesNamedBackupKeepsEveryFileAndOutlivesTheRotation() {
        val root = tmp.newFolder("n3ds")
        val x = N3dsCart.POKEMON_X_USA
        val size = 0x65600
        assertTrue(N3dsSaves.load(root, x, ByteArray(size) { 1 }) is GameSaves.Result.Loaded)
        val folder = N3dsSaves.saveFolder(root, x)
        File(folder, "extra").writeBytes(bytes(9))
        val b = GameBackups.ofN3ds(root, x)
        assertTrue(b.list().hasSave)
        b.keep(null, "Champion")
        // Every load copies the save there first and keeps the newest ten.
        repeat(14) { i -> File(root, "backups/${java.lang.Long.toHexString(x)}/202601%02d-120000/main".format(i + 1)).with(i) }
        assertTrue(N3dsSaves.load(root, x, ByteArray(size) { 2 }) is GameSaves.Result.Loaded)
        assertEquals(10, N3dsSaves.backups(root, x).size)
        val kept = b.named().single()
        assertEquals("main", kept.source.name)
        assertEquals("Champion", kept.name)
        assertArrayEquals(ByteArray(size) { 1 }, kept.source.readBytes())
        assertArrayEquals(bytes(9), File(kept.source.parentFile, "extra").readBytes())
        assertTrue("the start's own backups don't take it for one of theirs", N3dsSaves.backups(root, x).none { it.path.contains("Champion") })
        b.rename(kept.source, "Hall of Fame")
        assertTrue(N3dsSaves.load(root, x, b.named().single().source.readBytes()) is GameSaves.Result.Loaded)
        assertArrayEquals(ByteArray(size) { 1 }, N3dsSaves.mainFile(root, x).readBytes())
        b.delete(b.named().single().source)
        assertNull(b.named().firstOrNull())
        assertTrue(N3dsSaves.mainFile(root, x).isFile)
    }
}
