package com.pokedaisy.app

import com.pokedaisy.app.companion.data.StateFiles
import com.pokedaisy.app.companion.data.StateResume
import com.pokedaisy.app.companion.data.writeTextAtomically
import com.pokedaisy.app.companion.data.writeAtomically
import com.pokedaisy.app.companion.i18n.tr
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import okio.*

/** Battery-save imports and exports. Call off the UI thread, with the game's core stopped. */
object GameSaves {
    /** Bigger than any GBA save (128 KB flash, plus mGBA's RTC footer) or a Pokémon DS game's (512 KB flash): at 256 KB,
     * SaveBackups skipped every DS save. */
    const val MAX_BYTES = 1024 * 1024

    /** Close the native source after reading at most one byte beyond the import limit.
     * The extra byte lets the confirmation flow reject oversized input without retaining the whole file.
     */
    fun readPicked(source: Source): ByteArray = source.buffer().use {
        val limit = MAX_BYTES + 1L
        it.request(limit)
        unwrap(it.buffer.readByteArray(minOf(it.buffer.size, limit)))
    }

    /** The DS save chips' sizes (EEPROM, FLASH; Boundless Black 2's 1 MB), smallest first. */
    private val DS_SIZES = listOf(512, 8192, 65536, 131072, 262144, 524288, 1048576)
    private const val DESMUME_SNIP = "|<--Snip above here to create a raw sav by excluding this DeSmuME savedata footer:"
    private const val DESMUME_END = "|-DESMUME SAVE-|"

    /** Another emulator's or a cheat device's wrapping taken off a DS save, so it loads like a plain `.sav`:
     *  DeSmuME's and DraStic's `.dsv` (the raw save, then a footer that starts with [DESMUME_SNIP] and ends with
     *  [DESMUME_END]) and the Action Replay's `.duc` (a header starting "ARDS", then the raw save: whatever is left
     *  after it is a DS chip's size). Anything else comes back as it was. */
    fun unwrap(bytes: ByteArray): ByteArray {
        if (bytes.size > DESMUME_END.length && bytes.copyOfRange(bytes.size - DESMUME_END.length, bytes.size)
                .decodeToString() == DESMUME_END) {
            val snip = indexOf(bytes, DESMUME_SNIP.encodeToByteArray())
            if (snip > 0) return bytes.copyOfRange(0, snip)
        }
        if (bytes.size > 4 && bytes.copyOfRange(0, 4).decodeToString() == "ARDS") {
            val size = DS_SIZES.lastOrNull { it < bytes.size && bytes.size - it <= 0x1000 }
            if (size != null) return bytes.copyOfRange(bytes.size - size, bytes.size)
        }
        return bytes
    }

    private fun indexOf(bytes: ByteArray, needle: ByteArray): Int {
        // The footer sits at the end: look from there back.
        outer@ for (i in bytes.size - needle.size downTo 0) {
            for (j in needle.indices) if (bytes[i + j] != needle[j]) continue@outer
            return i
        }
        return -1
    }

    /** What a save of [size] bytes is, by the GBA's save chips. */
    fun kind(size: Long): String? = when (size) {
        512L, 528L -> "EEPROM 4K"
        8192L, 8208L -> "EEPROM 64K"
        32768L, 32784L -> "SRAM 32K"
        65536L, 65552L -> "FLASH 64K"
        131072L, 131088L -> "FLASH 128K"
        else -> null
    }


    fun backupName(saveName: String, now: Long = Clock.System.now().toEpochMilliseconds(),
                   zone: TimeZone = TimeZone.currentSystemDefault()): String {
        val date = Instant.fromEpochMilliseconds(now).toLocalDateTime(zone)
        fun Int.digits(n: Int = 2) = toString().padStart(n, '0')
        val stamp = "${date.year.digits(4)}${date.month.number.digits()}${date.day.digits()}-${date.hour.digits()}${date.minute.digits()}${date.second.digits()}"
        return "${saveName.substringBeforeLast('.', saveName)}.backup-$stamp.${saveName.substringAfterLast('.', "")}"
    }

    fun backups(dir: Path, romBaseName: String): List<Path> = backups(dir, romBaseName, FileSystem.SYSTEM)

    private fun backups(dir: Path, romBaseName: String, fs: FileSystem): List<Path> {
        fun stamp(path: Path) = path.name.substringAfterLast(".backup-").take(15)
        fun index(path: Path) = path.name.substringAfterLast(".backup-").substringBeforeLast('.').drop(15)
            .removePrefix("-").toIntOrNull() ?: 1
        return fs.listOrNull(dir).orEmpty().filter {
            fs.metadataOrNull(it)?.isRegularFile == true && it.name.startsWith("$romBaseName.backup-")
        }.sortedWith(compareByDescending<Path>(::stamp).thenByDescending(::index).thenByDescending { it.name })
    }

    enum class RestoreBackupOrder {
        /** Dated Android snapshots and imports use the filename suffix, including same-second suffixes. */
        DATED_NAME,
        /** iOS mixes dated imports and content-keyed snapshots, so their common time is file modification. */
        MODIFIED_TIME,
    }

    /** The host supplies its existing snapshot sources and import basenames, in discovery order.
     * Paths identify entries, so two copies with the same name in separate folders remain selectable. */
    fun restoreBackups(
        directory: Path,
        romBaseNames: List<String>,
        snapshots: List<Path>,
        order: RestoreBackupOrder,
        fs: FileSystem = FileSystem.SYSTEM,
    ): List<Path> {
        val imports = romBaseNames.flatMap { backups(directory, it, fs) }
        // Kotlin's stable sort retains the host's existing source priority for equal sort keys.
        return when (order) {
            RestoreBackupOrder.DATED_NAME -> (snapshots + imports).distinct()
                .sortedByDescending { it.name.substringAfter(".backup-") }
            RestoreBackupOrder.MODIFIED_TIME -> (imports + snapshots).distinct()
                .map { it to (fs.metadataOrNull(it)?.lastModifiedAtMillis ?: 0L) }
                .sortedWith(compareByDescending<Pair<Path, Long>> { it.second }.thenByDescending { it.first.name })
                .map { it.first }
        }
    }

    sealed class Result {
        class Loaded(val save: Path, val backup: Path?) : Result()
        class Failed(val reason: String) : Result()
    }

    /** Stage bytes first, commit fresh-boot intent before replacement, and restore the old save on commit failure.
     * A second import in the same second gets a distinct backup, retaining the normal save extension. */
    fun load(current: Path, picked: ByteArray, states: () -> StateFiles, beforeReplace: () -> Unit = {},
             now: Long = Clock.System.now().toEpochMilliseconds(), fs: FileSystem = FileSystem.SYSTEM): Result {
        if (picked.isEmpty() || picked.size > MAX_BYTES) return Result.Failed(tr("That isn't a game save"))
        if (picked.size >= 6 && picked.copyOfRange(0, 6).decodeToString() == "#RZIPv") {
            return Result.Failed(tr("That save is compressed: turn off RetroArch's save compression and save again"))
        }
        val dir = current.parent ?: return Result.Failed(tr("Can't write the save"))
        val tmp = dir / "${current.name}.tmp"
        var backup: Path? = null
        var stateFiles: StateFiles? = null
        var markerBefore: ByteArray? = null
        var marked = false
        return try {
            fs.createDirectories(dir)
            fs.write(tmp) { write(picked) }
            beforeReplace()
            val state = states().also { stateFiles = it }
            markerBefore = if (fs.exists(state.freshBootFile)) fs.read(state.freshBootFile) { readByteArray() } else null
            state.freshBootFile.writeTextAtomically("fresh")
            marked = true
            if (fs.exists(current)) {
                val name = backupName(current.name, now)
                var target = dir / name
                var index = 2
                while (fs.exists(target)) {
                    target = dir / "${name.substringBeforeLast('.')}-${index++}.${name.substringAfterLast('.')}"
                }
                fs.atomicMove(current, target)
                backup = target
            }
            fs.atomicMove(tmp, current)
            // A failed import must retain its old automatic state. Discard it only after the battery commits;
            // the already committed marker still blocks it if this optional cleanup fails.
            runCatching { StateResume.startFresh(state) }
            Result.Loaded(current, backup)
        } catch (_: Exception) {
            runCatching { fs.delete(tmp) }
            val restored = runCatching {
                val old = backup
                if (old == null) true
                else if (fs.exists(current)) false
                else { fs.atomicMove(old, current); true }
            }.getOrDefault(false)
            if (restored && marked) stateFiles?.let { state ->
                runCatching {
                    val previous = markerBefore
                    if (previous == null) fs.delete(state.freshBootFile) else state.freshBootFile.writeAtomically(previous)
                }
            }
            if (!restored && backup != null) return Result.Failed(
                tr("Couldn't import the save. The previous save is kept as {0}", backup.name))
            Result.Failed(tr("Can't write the save to {0}", dir.toString()))
        }
    }

    sealed class ExportResult {
        class Exported(val fileName: String) : ExportResult()
        class Failed(val reason: String) : ExportResult()
    }

    sealed class ExportFileResult {
        class Ready(val file: Path) : ExportFileResult()
        class Failed(val reason: String) : ExportFileResult()
    }

    /** Why [current] can't be exported (missing, empty, or too big for a game save), else null. Only its metadata. */
    private fun exportProblem(current: Path, fs: FileSystem): String? {
        val meta = fs.metadataOrNull(current)
        val size = meta?.size ?: 0L
        return when {
            meta?.isRegularFile != true || size <= 0L -> tr("This game has no save yet")
            size > MAX_BYTES -> tr("That isn't a game save")
            else -> null
        }
    }

    /** Copy [current] to [destination] as it is (streamed, never touching [current]), always closing [destination]. */
    fun export(current: Path, destination: Sink, fs: FileSystem = FileSystem.SYSTEM): ExportResult = destination.use { sink ->
        exportProblem(current, fs)?.let { return@use ExportResult.Failed(it) }
        val source = runCatching { fs.source(current) }.getOrElse { return@use ExportResult.Failed(tr("Couldn't read {0}", current.name)) }
        try {
            source.use { src -> sink.buffer().use { it.writeAll(src) } }
            ExportResult.Exported(current.name)
        } catch (_: Exception) {
            ExportResult.Failed(tr("Can't write the file"))
        }
    }

    /** Stage a copy of [current] in [destinationDir] under [current]'s filename (for system export pickers). */
    fun exportTo(current: Path, destinationDir: Path, fs: FileSystem = FileSystem.SYSTEM): ExportFileResult {
        exportProblem(current, fs)?.let { return ExportFileResult.Failed(it) }
        val out = destinationDir / current.name
        return try {
            fs.createDirectories(destinationDir)
            fs.copy(current, out)
            ExportFileResult.Ready(out)
        } catch (_: Exception) {
            runCatching { fs.delete(out) }
            ExportFileResult.Failed(tr("Can't write the file"))
        }
    }
}
