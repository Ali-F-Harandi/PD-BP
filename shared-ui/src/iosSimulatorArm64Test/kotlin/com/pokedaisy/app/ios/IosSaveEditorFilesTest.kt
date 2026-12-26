package com.pokedaisy.app.ios

import com.pokedaisy.app.SaveEditFiles
import com.pokedaisy.app.SaveTradeJournal
import com.pokedaisy.app.VaultFiles
import com.pokedaisy.app.companion.data.StateFiles
import com.pokedaisy.app.companion.data.readBytes
import com.pokedaisy.app.companion.data.save.CloudTradeSave
import com.pokedaisy.app.companion.data.save.Gen3Gender
import com.pokedaisy.app.companion.data.save.VaultBook
import com.pokedaisy.app.companion.data.save.VaultCard
import com.pokedaisy.app.companion.data.save.VaultMon
import com.pokedaisy.app.companion.data.save.VaultSource
import com.pokedaisy.app.companion.data.writeBytes
import com.pokedaisy.app.companion.data.writeText
import com.pokedaisy.app.game.RomPicker
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.SYSTEM

class IosSaveEditorFilesTest {
    @Test fun committedEditsKeepTheOriginalBatteryAndClearOnlyAutomaticResume() = isolated { base ->
        val battery = base / "game.sav"
        val states = StateFiles(base / "states")
        battery.writeText("before")
        states.resumeFile.writeText("old automatic resume")
        states.stateFile(4).writeText("manual")
        val expected = battery.readBytes()
        val edited = "after".encodeToByteArray()

        val result = assertIs<SaveEditFiles.Result.Written>(commitIosSaveEdit(battery, states, expected, edited))

        assertContentEquals(expected, result.backup.readBytes())
        assertContentEquals(edited, battery.readBytes())
        assertContentEquals("manual".encodeToByteArray(), states.stateFile(4).readBytes())
        assertContentEquals("fresh".encodeToByteArray(), states.freshBootFile.readBytes())
        assertFalse(FileSystem.SYSTEM.exists(states.resumeFile))
    }

    @Test fun aStaleEditDoesNotSetFreshBootOrCreateABackup() = isolated { base ->
        val battery = base / "game.sav"
        val states = StateFiles(base / "states")
        battery.writeText("other editor")
        states.resumeFile.writeText("automatic")
        val expected = "old".encodeToByteArray()

        assertIs<SaveEditFiles.Result.Failed>(commitIosSaveEdit(battery, states, expected, "new".encodeToByteArray()))
        assertContentEquals("other editor".encodeToByteArray(), battery.readBytes())
        assertTrue(FileSystem.SYSTEM.exists(states.resumeFile))
        assertFalse(FileSystem.SYSTEM.exists(states.freshBootFile))
        assertTrue(StateFiles.batteryBackups(battery).isEmpty())
    }

    /** The Vault beside the saves, written with the save it took from; an interrupted one is put right as the next thing opens. */
    @Test fun theVaultAndASaveAreWrittenTogether() {
        val fs = FileSystem.SYSTEM
        val saves = RomPicker.savesDir.toPath(normalize = true)
        fs.createDirectories(saves)
        fs.deleteRecursively(IosVault.dir())
        val battery = saves / "vault-test-${Random.nextLong().toULong()}.sav"
        val key = Random.nextBytes(32).joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
        val today = LocalDate(2026, 12, 24)
        val mon = VaultMon(
            ByteArray(80) { it.toByte() }, VaultSource("red", "Red", "BPRE", 2, CloudTradeSave.Facts("FRLG", national = true, linkRs = false, english = true, maxItem = 376)),
            VaultCard(7, 1, 2, "DAISY", 1, 0, "EMBERPUP", "A", 36, Gen3Gender.FEMALE, 7, false, false, listOf("SPARK")),
        )
        try {
            battery.writeText("save:A,B")
            val files = IosVault.files()
            val open = assertIs<VaultFiles.Opened.Ready>(files.open(known = false))
            val book = assertIs<VaultBook.Parsed.Ok>(VaultBook.parse(open.bytes)).book.apply { put(mon, today) }
            val side = SaveTradeJournal.Side(SaveEditFiles.Edit(battery, battery.readBytes(), "save:B".encodeToByteArray()), key)
            assertIs<SaveEditFiles.Result.Written>(commitIosVault(files, open, book, listOf(side)))
            assertContentEquals("save:B".encodeToByteArray(), battery.readBytes())
            assertTrue(StateFiles.batteryBackups(battery).isNotEmpty())
            assertTrue(fs.exists(iosStateFiles(key).freshBootFile))
            val after = assertIs<VaultFiles.Opened.Ready>(files.open(known = true))
            assertTrue(after.book.size == 1 && !after.restored)

            // Stopped with the Vault written and the save not: undone, both as they were.
            val more = assertIs<VaultBook.Parsed.Ok>(VaultBook.parse(after.bytes)).book.apply { put(mon, today) }.encode()
            SaveTradeJournal(appFilesDir() / "save-trade.pending", Path::writeBytes).write(listOf(
                SaveTradeJournal.Side(SaveEditFiles.Edit(files.file, after.bytes, more), SaveTradeJournal.VAULT),
                SaveTradeJournal.Side(SaveEditFiles.Edit(battery, battery.readBytes(), "save:".encodeToByteArray()), key),
            ))
            files.file.writeBytes(more)
            assertTrue(recoverIosSaveTrades())
            assertContentEquals(after.bytes, files.file.readBytes())
            assertContentEquals("save:B".encodeToByteArray(), battery.readBytes())
            assertFalse(fs.exists(appFilesDir() / "save-trade.pending"))
        } finally {
            fs.delete(battery)
            StateFiles.batteryBackups(battery).forEach { runCatching { fs.delete(it) } }
            fs.deleteRecursively(IosVault.dir())
            runCatching { fs.deleteRecursively(iosStateFiles(key).directory) }
        }
    }

    private fun isolated(action: (Path) -> Unit) {
        val directory = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "pokedaisy-ios-save-edit-${Random.nextLong().toULong()}"
        FileSystem.SYSTEM.createDirectories(directory)
        try { action(directory) } finally { FileSystem.SYSTEM.deleteRecursively(directory) }
    }
}
