package com.pokedaisy.app

import com.pokedaisy.app.companion.data.StateFiles
import com.pokedaisy.app.companion.data.SnapshotCache
import kotlin.random.Random
import kotlin.test.*
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import okio.*

class GameSavesTest {
    @Test fun pickedReadsRetainOnlyBoundedBytesAndCloseTheirSource() {
        for (size in listOf(0, 512, GameSaves.MAX_BYTES, GameSaves.MAX_BYTES * 3)) {
            var closed = false
            val buffer = Buffer().write(ByteArray(size) { (it % 251).toByte() })
            val source = object : ForwardingSource(buffer) {
                override fun close() { closed = true; super.close() }
            }
            val picked = GameSaves.readPicked(source)
            assertTrue(closed)
            assertEquals(minOf(size, GameSaves.MAX_BYTES + 1), picked.size)
            assertTrue(picked.indices.all { picked[it] == (it % 251).toByte() })
        }
    }

    /** DeSmuME / DraStic's .dsv footer and the Action Replay's .duc header come off; a plain save stays as it is. */
    @Test fun otherDsSaveWrappingsComeOff() {
        val raw = ByteArray(524288) { (it * 7).toByte() }
        val footer = "|<--Snip above here to create a raw sav by excluding this DeSmuME savedata footer:".encodeToByteArray() +
            ByteArray(20) { 1 } + "|-DESMUME SAVE-|".encodeToByteArray()
        assertContentEquals(raw, GameSaves.unwrap(raw + footer))
        val header = "ARDS000000000001".encodeToByteArray() + ByteArray(0xA4 - 16)
        assertContentEquals(raw, GameSaves.unwrap(header + raw))
        assertContentEquals(raw, GameSaves.readPicked(Buffer().write(header + raw)))
        assertContentEquals(raw, GameSaves.unwrap(raw))
        val gba = ByteArray(131088) { 3 }
        assertContentEquals(gba, GameSaves.unwrap(gba))
    }

    @Test fun failedPickedReadStillClosesTheNativeSource() {
        var closed = false
        val source = object : Source {
            override fun read(sink: Buffer, byteCount: Long): Long = throw IOException("unreadable")
            override fun timeout() = Timeout.NONE
            override fun close() { closed = true }
        }
        assertFailsWith<IOException> { GameSaves.readPicked(source) }
        assertTrue(closed)
    }

    private val fs = FileSystem.SYSTEM
    private inline fun temporary(test: (Path, StateFiles) -> Unit) {
        val dir = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "pokedaisy-save-import-${Random.nextLong().toULong()}"
        fs.createDirectories(dir)
        try { test(dir, StateFiles(dir / "states")) } finally { fs.deleteRecursively(dir) }
    }
    private fun bytes(path: Path) = fs.read(path) { readByteArray() }
    private fun put(path: Path, value: String) = fs.write(path) { writeUtf8(value) }

    @Test fun replacementKeepsPreviousBatteryAndCommitsFreshBootBeforeTheSave() = temporary { dir, states ->
        val save = dir / "Diagnostic.sav"
        put(save, "old battery"); put(states.resumeFile, "old resume"); put(SnapshotCache.fileFor(states.resumeFile), "old cache")
        val result = assertIs<GameSaves.Result.Loaded>(GameSaves.load(save, "new battery".encodeToByteArray(), { states }))
        assertContentEquals("new battery".encodeToByteArray(), bytes(save))
        assertContentEquals("old battery".encodeToByteArray(), bytes(assertNotNull(result.backup)))
        assertTrue(fs.exists(states.freshBootFile)); assertFalse(fs.exists(states.resumeFile))
        assertFalse(fs.exists(SnapshotCache.fileFor(states.resumeFile)))
    }

    @Test fun rejectedInputNeverOpensStateStorageOrTouchesTheExistingSave() = temporary { dir, states ->
        val save = dir / "Diagnostic.sav"; put(save, "keep")
        for (picked in listOf(byteArrayOf(), ByteArray(GameSaves.MAX_BYTES + 1), "#RZIPv1#".encodeToByteArray())) {
            assertIs<GameSaves.Result.Failed>(GameSaves.load(save, picked, { error("invalid input requested state storage") }))
            assertContentEquals("keep".encodeToByteArray(), bytes(save))
        }
        assertFalse(fs.exists(states.freshBootFile)); assertTrue(GameSaves.backups(dir, "Diagnostic").isEmpty())
    }

    @Test fun failedCommitRestoresTheOldBatteryAndLeavesNoStagedFile() = temporary { dir, states ->
        val save = dir / "Diagnostic.sav"; put(save, "keep")
        put(states.resumeFile, "keep resume"); put(SnapshotCache.fileFor(states.resumeFile), "keep cache")
        val failing = object : ForwardingFileSystem(fs) {
            override fun atomicMove(source: Path, target: Path) {
                if (source.name == "Diagnostic.sav.tmp" && target == save) throw IOException("injected commit failure")
                super.atomicMove(source, target)
            }
        }
        for (marker in listOf(null, "previous marker")) {
            if (marker != null) put(states.freshBootFile, marker)
            assertIs<GameSaves.Result.Failed>(GameSaves.load(save, "replace".encodeToByteArray(), { states }, fs = failing))
            assertContentEquals("keep".encodeToByteArray(), bytes(save))
            assertContentEquals("keep resume".encodeToByteArray(), bytes(states.resumeFile))
            assertContentEquals("keep cache".encodeToByteArray(), bytes(SnapshotCache.fileFor(states.resumeFile)))
            assertFalse(fs.exists(dir / "Diagnostic.sav.tmp"))
            if (marker == null) assertFalse(fs.exists(states.freshBootFile))
            else assertContentEquals(marker.encodeToByteArray(), bytes(states.freshBootFile))
        }
    }

    @Test fun failedRestorationKeepsTheBackupAndReportsItsName() = temporary { dir, states ->
        val save = dir / "Diagnostic.sav"; put(save, "keep")
        val failing = object : ForwardingFileSystem(fs) {
            override fun atomicMove(source: Path, target: Path) {
                if (target == save) throw IOException("injected publication/restoration failure")
                super.atomicMove(source, target)
            }
        }
        val result = assertIs<GameSaves.Result.Failed>(GameSaves.load(save, "replace".encodeToByteArray(), { states }, fs = failing))
        val kept = GameSaves.backups(dir, "Diagnostic").single()
        assertContentEquals("keep".encodeToByteArray(), bytes(kept))
        assertTrue(result.reason.contains(kept.name)); assertTrue(fs.exists(states.freshBootFile))
    }

    @Test fun datedRestoreBackupsKeepFolderCopiesAndFilenameOrdering() = temporary { dir, _ ->
        val snapshots = dir / "snapshots"
        val custom = dir / "custom"
        fs.createDirectories(snapshots)
        fs.createDirectories(custom)
        val import = dir / "Game.backup-20261006-113012.sav"
        val sameSecond = dir / "Game.backup-20261006-113012-2.sav"
        val archived = dir / "Archive.backup-20261005-100000.srm"
        val inSnapshots = snapshots / import.name
        val inCustom = custom / import.name
        listOf(import, sameSecond, archived, inSnapshots, inCustom, dir / "Other.backup-20261007-100000.sav")
            .forEach { put(it, "battery") }
        fs.createDirectories(dir / "Game.backup-20261007-100000.sav")

        assertEquals(listOf(inSnapshots, inCustom, import, sameSecond, archived), GameSaves.restoreBackups(
            dir, listOf("Game", "Archive", "Game"), listOf(inSnapshots, inCustom, inSnapshots),
            GameSaves.RestoreBackupOrder.DATED_NAME,
        ))
    }

    @Test fun modifiedRestoreBackupsUseMtimeThenNameAndRetainDiscoveryTies() = temporary { dir, _ ->
        val snapshots = dir / "snapshots"
        fs.createDirectories(snapshots)
        val imported = dir / "Game.backup-20261007-113012.sav"
        val sameName = snapshots / imported.name
        val sameTime = snapshots / "Game.sav.content-key.sav"
        val newer = snapshots / "Game.sav.newer-content-key.sav"
        val older = dir / "Game.backup-20261008-113012.sav"
        val times = mapOf(imported to 2L, sameName to 2L, sameTime to 2L, newer to 3L, older to 1L)
        times.keys.forEach { put(it, "battery") }
        val disk = object : ForwardingFileSystem(fs) {
            override fun metadataOrNull(path: Path): FileMetadata? =
                times[path]?.let { FileMetadata(isRegularFile = true, lastModifiedAtMillis = it) }
                    ?: super.metadataOrNull(path)
        }

        assertEquals(listOf(newer, sameTime, imported, sameName, older), GameSaves.restoreBackups(
            dir, listOf("Game"), listOf(sameName, newer, sameTime, sameName),
            GameSaves.RestoreBackupOrder.MODIFIED_TIME, disk,
        ))
    }

    @Test fun importsInTheSameSecondKeepDistinctReadableBackupsInOrder() = temporary { dir, states ->
        val save = dir / "Diagnostic.sav"; put(save, "first")
        val first = assertIs<GameSaves.Result.Loaded>(GameSaves.load(save, "second".encodeToByteArray(), { states }, now = 1_000L))
        val second = assertIs<GameSaves.Result.Loaded>(GameSaves.load(save, "third".encodeToByteArray(), { states }, now = 1_000L))
        assertNotEquals(first.backup, second.backup)
        assertTrue(assertNotNull(second.backup).name.endsWith(".sav"))
        assertEquals(listOf(second.backup, first.backup), GameSaves.backups(dir, "Diagnostic"))
        assertContentEquals("first".encodeToByteArray(), bytes(assertNotNull(first.backup)))
        assertContentEquals("second".encodeToByteArray(), bytes(second.backup))
        assertContentEquals("third".encodeToByteArray(), bytes(save))
        assertEquals("Diagnostic.backup-20261006-113012.sav", GameSaves.backupName("Diagnostic.sav",
            Instant.parse("2026-10-06T11:30:12Z").toEpochMilliseconds(), TimeZone.UTC))
    }

    @Test fun exportWritesExactBytesAndClosesDestination() = temporary { dir, _ ->
        val save = dir / "Diagnostic.sav"
        val payload = ByteArray(131072) { (it * 31 % 251).toByte() }
        fs.write(save) { write(payload) }
        val buffer = Buffer()
        var closed = false
        val sink = ClosingSink(buffer) { closed = true }
        val exported = assertIs<GameSaves.ExportResult.Exported>(GameSaves.export(save, sink))
        assertTrue(closed)
        assertEquals("Diagnostic.sav", exported.fileName)
        assertContentEquals(payload, buffer.readByteArray())
        assertContentEquals(payload, bytes(save))
    }

    @Test fun exportRejectsMissingEmptyOrOversizedSaveAndClosesSink() = temporary { dir, _ ->
        val missing = dir / "Missing.sav"
        val empty = dir / "Empty.sav"; fs.write(empty) {}
        val huge = dir / "Huge.sav"; fs.write(huge) { write(ByteArray(GameSaves.MAX_BYTES + 1)) }
        for (path in listOf(missing, empty, huge)) {
            var closed = false
            val sink = ClosingSink(Buffer()) { closed = true }
            assertIs<GameSaves.ExportResult.Failed>(GameSaves.export(path, sink))
            assertTrue(closed)
        }
    }

    @Test fun exportWriteFailureClosesSinkWithoutTouchingSource() = temporary { dir, _ ->
        val save = dir / "Diagnostic.sav"; put(save, "keep me")
        var closed = false
        val failingSink = object : Sink {
            override fun write(source: Buffer, byteCount: Long) = throw IOException("disk full")
            override fun flush() {}
            override fun timeout() = Timeout.NONE
            override fun close() { closed = true }
        }
        assertIs<GameSaves.ExportResult.Failed>(GameSaves.export(save, failingSink))
        assertTrue(closed)
        assertContentEquals("keep me".encodeToByteArray(), bytes(save))
    }

    @Test fun exportToStagesCopyWithOriginalNameWithoutTouchingSource() = temporary { dir, _ ->
        val save = dir / "Diagnostic.sav"; put(save, "battery bytes")
        val staging = dir / "stage"
        val ready = assertIs<GameSaves.ExportFileResult.Ready>(GameSaves.exportTo(save, staging))
        assertEquals(staging / "Diagnostic.sav", ready.file)
        assertContentEquals("battery bytes".encodeToByteArray(), bytes(ready.file))
        assertContentEquals("battery bytes".encodeToByteArray(), bytes(save))
        assertFalse(fs.exists(staging / "Diagnostic.sav.tmp"))
        assertIs<GameSaves.ExportFileResult.Failed>(GameSaves.exportTo(dir / "None.sav", staging))
    }
}

/** A sink that says when it's closed (okio's ForwardingSink is JVM only: these tests run on iOS too). */
private class ClosingSink(private val delegate: Sink, private val onClose: () -> Unit) : Sink by delegate {
    override fun close() { onClose(); delegate.close() }
}
