package com.pokedaisy.app

import com.pokedaisy.app.companion.data.StateFiles
import com.pokedaisy.app.companion.data.listFiles
import com.pokedaisy.app.companion.data.readBytes
import com.pokedaisy.app.companion.data.writeBytes
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import okio.FileSystem
import okio.Path

class NamedBackupsTest {
    private val root: Path = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "named-backups-${Random.nextLong().toULong()}"
    private val folder = root / "pokedaisy-backups"
    private val save = byteArrayOf(1, 2, 3)

    @AfterTest fun clean() = FileSystem.SYSTEM.deleteRecursively(root)

    private fun keep(name: String, stem: String = "Emerald", stamp: String = "20261224-091200") =
        NamedBackups.keep(folder, stem, "sav", stamp, name, save)
    private fun names(vararg stems: String) = NamedBackups.list(listOf(folder), stems.toList()).map { it.name }

    @Test fun aNameSurvivesInTheFilesOwn() {
        val path = keep("Before v1.2 - the last gym")
        assertEquals("Emerald.backup-20261224-091200 - Before v1.2 - the last gym.sav", path.name)
        assertContentEquals(save, path.readBytes())
        val kept = NamedBackups.list(listOf(folder, folder), listOf("Emerald")).single()
        assertEquals("Before v1.2 - the last gym", kept.name)
        assertEquals("20261224-091200", kept.stamp)
    }

    @Test fun whatAFileNameCantHoldNeverGetsIn() {
        assertEquals("ab c", NamedBackups.typed("a/b\\ c:*?\"<>|\n"))
        assertEquals("etcpasswd", NamedBackups.cleaned("../etc/passwd"))
        assertEquals("", NamedBackups.cleaned(" .. "))
        assertEquals("x", NamedBackups.cleaned("x . "))
        assertEquals(NamedBackups.MAX_NAME, NamedBackups.typed("a".repeat(90)).length)
        // An emoji on the cut goes whole.
        assertEquals("a".repeat(NamedBackups.MAX_NAME - 1), NamedBackups.typed("a".repeat(NamedBackups.MAX_NAME - 1) + "\uD83D\uDE00"))
        assertFailsWith<Exception> { keep("...") }
    }

    @Test fun aLongRomNameKeepsItsPlaceAndTheNameGivesWay() {
        val path = keep("ぼうけん".repeat(8), stem = "R".repeat(180))
        assertTrue(path.name.encodeToByteArray().size <= 250)
        assertTrue(NamedBackups.list(listOf(folder), listOf("R".repeat(180))).single().name.startsWith("ぼうけん"))
    }

    @Test fun nothingIsWrittenOver() {
        val a = keep("Same")
        val b = keep("Same")
        assertTrue(a != b)
        assertEquals(listOf("Same", "Same"), names("Emerald"))
        val other = keep("Other")
        val kept = NamedBackups.list(listOf(folder), listOf("Emerald")).single { it.path == other }
        NamedBackups.rename(kept, "Emerald", "Same")
        assertEquals(listOf("Same", "Same", "Same"), names("Emerald"))
        assertEquals(3, (folder / NamedBackups.FOLDER).listFiles().size)
    }

    @Test fun listedNewestFirstAndOnlyForTheirGame() {
        keep("Old", stamp = "20260101-000000")
        keep("New", stamp = "20261231-000000")
        keep("Kaizo", stem = "Emerald Kaizo")
        (folder / NamedBackups.FOLDER / "Emerald.backup-notadate - X.sav").writeBytes(save)
        assertEquals(listOf("New", "Old"), names("Emerald"))
        assertEquals(listOf("Kaizo"), names("Emerald Kaizo"))
    }

    /** iOS's own rotation keeps the newest few files in the same backups folder. */
    @Test fun theStateFilesRotationLeavesThemAlone() {
        val battery = (root / "Emerald.sav").also { it.writeBytes(save) }
        keep("Kept")
        repeat(6) { battery.writeBytes(byteArrayOf(9, it.toByte())); StateFiles.backupBattery(battery, keep = 2) }
        assertEquals(2, StateFiles.batteryBackups(battery).size)
        assertEquals(listOf("Kept"), names("Emerald"))
    }

    @Test fun onlyWhatsInTheNamedFolderIsDeleted() {
        val dated = (folder / "Emerald.backup-20261224-091200.sav").also { it.writeBytes(save) }
        assertFailsWith<Exception> { NamedBackups.delete(NamedBackups.Kept(dated, "20261224-091200", "X")) }
        assertTrue(FileSystem.SYSTEM.exists(dated))
    }

    @Test fun aHalfWrittenCopyIsNeverListed() {
        (folder / NamedBackups.FOLDER / ".tmp-Emerald.backup-20261224-091200 - Half.sav").writeBytes(save)
        assertEquals(emptyList(), names("Emerald"))
        NamedBackups.keepFolder(root / "3ds", "20261224-091200", "Whole", listOf((root / "main").also { it.writeBytes(save) }))
        FileSystem.SYSTEM.createDirectory(root / "3ds" / ".tmp-20261224-091200 - Half")
        assertEquals(listOf("Whole"), NamedBackups.listFolders(root / "3ds").map { it.name })
    }
}
