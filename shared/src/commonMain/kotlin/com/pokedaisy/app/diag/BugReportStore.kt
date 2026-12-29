package com.pokedaisy.app.diag

import com.pokedaisy.app.companion.data.copyTo
import com.pokedaisy.app.companion.data.delete
import com.pokedaisy.app.companion.data.isFile
import com.pokedaisy.app.companion.data.length
import com.pokedaisy.app.companion.data.listFiles
import com.pokedaisy.app.companion.data.mkdirs
import com.pokedaisy.app.companion.data.readLines
import com.pokedaisy.app.companion.data.writeText
import com.pokedaisy.app.companion.i18n.tr
import okio.Path

/** Result of uploading a built bug report archive. */
sealed interface BugReportSendResult {
    data class Done(val code: String) : BugReportSendResult
    /** Couldn't reach the server: kept and retried on a later start. */
    data class Queued(val reason: String) : BugReportSendResult
    /** The server said no (too big, rate limited, etc.). */
    data class Refused(val reason: String) : BugReportSendResult
}

/** One report sent from this device: its code, epoch millis, kind, and game name. */
data class BugReportPast(val code: String, val at: Long, val kind: BugKind, val game: String)

/** Shared user-facing error messages for SEND A BUG REPORT. */
object BugReportMessages {
    fun refusal(reason: String): String = when (reason) {
        "rate_limited" -> tr("Too many reports from here for now. Try again in an hour.")
        "too_large" -> tr("The report came out too big to send. Use SHARE FILE instead.")
        else -> tr("The report wasn't taken ({0}). Use SHARE FILE instead.", reason)
    }

    fun buildFailed(detail: String): String = tr("The report couldn't be made: {0}", detail)

    fun shareFailed(): String = tr("No app here can take the file")
}

/** Platform-neutral HTTP response handling for [BugReport.ENDPOINT]. */
object BugReportUpload {
    fun parseResponse(status: Int, body: String): BugReportSendResult = when {
        status in 200..299 -> extractJsonString(body, "code")
            ?.let(BugReportCode::normalize)
            ?.let { BugReportSendResult.Done(it) }
            ?: BugReportSendResult.Refused("unexpected answer")
        status == 429 -> BugReportSendResult.Refused("rate_limited")
        // No endpoint (yet, or temporarily): keep and retry later, like offline.
        status == 404 || status == 405 -> BugReportSendResult.Queued("HTTP $status")
        status in 400..499 -> BugReportSendResult.Refused(
            extractJsonString(body, "error")?.ifEmpty { null } ?: "HTTP $status",
        )
        else -> BugReportSendResult.Queued("HTTP $status")
    }

    /** Extracts a top-level string field [key] from a small JSON object response without platform JSON deps. */
    internal fun extractJsonString(json: String, key: String): String? {
        val needle = "\"$key\""
        var i = 0
        while (i < json.length) {
            val pos = json.indexOf(needle, i)
            if (pos < 0) return null
            var j = pos + needle.length
            while (j < json.length && json[j].isWhitespace()) j++
            if (j >= json.length || json[j] != ':') { i = pos + 1; continue }
            j++
            while (j < json.length && json[j].isWhitespace()) j++
            if (j >= json.length || json[j] != '"') return null
            j++
            val sb = StringBuilder()
            while (j < json.length) {
                val c = json[j++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (j >= json.length) return null
                        when (val esc = json[j++]) {
                            '"', '\\', '/' -> sb.append(esc)
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (j + 4 > json.length) return null
                                val code = json.substring(j, j + 4).toIntOrNull(16) ?: return null
                                sb.append(code.toChar())
                                j += 4
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(c)
                }
            }
            return null
        }
        return null
    }
}

/** Shared TSV history persistence (`sent.tsv`) for sent bug reports. */
object BugReportHistory {
    const val MAX_ENTRIES = 20

    /** Parses TSV lines into [BugReportPast] rows, newest first. */
    fun parse(lines: List<String>): List<BugReportPast> = lines.mapNotNull { line ->
        val f = line.split('\t')
        val code = f.getOrNull(0)?.let(BugReportCode::normalize) ?: return@mapNotNull null
        BugReportPast(
            code = code,
            at = f.getOrNull(1)?.toLongOrNull() ?: 0L,
            kind = BugKind.of(f.getOrNull(2)),
            game = f.getOrNull(3).orEmpty(),
        )
    }.reversed()

    /** Formats the updated TSV contents with [past] appended and capped to [maxEntries]. */
    fun formatAppend(existingLines: List<String>, past: BugReportPast, maxEntries: Int = MAX_ENTRIES): String {
        val kept = existingLines.filter { it.isNotEmpty() }.takeLast((maxEntries - 1).coerceAtLeast(0))
        val cleanGame = past.game.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')
        val line = "${past.code}\t${past.at}\t${past.kind.id}\t$cleanGame"
        return (kept + line).joinToString("\n", postfix = "\n")
    }

    fun read(file: Path): List<BugReportPast> = runCatching { parse(file.readLines()) }.getOrDefault(emptyList())

    fun remember(file: Path, past: BugReportPast) = runCatching {
        file.parent?.mkdirs()
        val existing = runCatching { file.readLines() }.getOrDefault(emptyList())
        file.writeText(formatAppend(existing, past))
    }
}

/** Shared offline queue bookkeeping (`queue/report-<stamp>.{zip,meta}`) for pending bug reports. */
object BugReportQueue {
    const val MAX_QUEUED = 5

    data class QueuedMeta(val header: String, val kind: BugKind, val game: String)

    fun formatMeta(meta: BugReportMeta): String =
        "${meta.header()}\n${meta.kind.id}\n${meta.game.replace('\n', ' ').replace('\r', ' ')}"

    fun parseMeta(lines: List<String>): QueuedMeta? {
        val header = lines.getOrNull(0)?.takeIf { it.isNotBlank() } ?: return null
        return QueuedMeta(header, BugKind.of(lines.getOrNull(1)), lines.getOrNull(2).orEmpty())
    }

    /** Copies [zipFile] and writes its `.meta` sidecar into [queueDir], pruning oldest beyond [MAX_QUEUED]. */
    fun enqueue(queueDir: Path, zipFile: Path, stamp: String, meta: BugReportMeta) {
        runCatching {
            queueDir.mkdirs()
            val name = "report-$stamp"
            zipFile.copyTo(queueDir / "$name.zip")
            (queueDir / "$name.meta").writeText(formatMeta(meta))
            // Keep only the newest few so a long-offline device doesn't accumulate unbounded zips.
            queueDir.listFiles()
                .filter { it.name.endsWith(".zip") }
                .sortedByDescending { it.name }
                .drop(MAX_QUEUED)
                .forEach { oldZip ->
                    oldZip.delete()
                    metaFor(oldZip).delete()
                }
        }
    }

    fun count(queueDir: Path): Int = queueDir.listFiles().count { it.name.endsWith(".zip") }

    /** Attempts to upload all queued zips oldest-first; stops early if still offline. */
    fun flush(
        queueDir: Path,
        historyFile: Path,
        nowMillis: () -> Long,
        upload: (zipFile: Path, metaHeader: String) -> BugReportSendResult,
        onSent: (String) -> Unit = {},
    ) {
        val queued = queueDir.listFiles().filter { it.name.endsWith(".zip") }.sortedBy { it.name }
        for (zip in queued) {
            val metaFile = metaFor(zip)
            val meta = runCatching { parseMeta(metaFile.readLines()) }.getOrNull()
            if (meta == null) {
                zip.delete()
                metaFile.delete()
                continue
            }
            when (val r = upload(zip, meta.header)) {
                is BugReportSendResult.Done -> {
                    BugReportHistory.remember(historyFile, BugReportPast(r.code, nowMillis(), meta.kind, meta.game))
                    onSent(r.code)
                    zip.delete()
                    metaFile.delete()
                }
                is BugReportSendResult.Refused -> {
                    zip.delete()
                    metaFile.delete()
                }
                is BugReportSendResult.Queued -> return
            }
        }
    }

    private fun metaFor(zip: Path): Path {
        val base = zip.name.removeSuffix(".zip") + ".meta"
        return zip.parent?.div(base) ?: zip
    }
}

/** Shared log file selection across session directories, newest session and newest log part first. */
object BugReportLogs {
    /** Android's Diagnostics.DIAG_LOG: the session's own copy of the lines the system wouldn't keep. */
    const val DIAG_LOG = "diag.log"
    /** The lines app.log lost as its session ended ([missingTail]), read back by the next one. */
    const val TAIL_LOG = "tail.log"

    /**
     * What [dump] (the system's own copy of a closed session's log) has past the end of that session's app.log, whose last
     * lines are [kept]: logcat writes the file a few KB at a time, so a session closed by the system or the player loses the
     * seconds that matter. Its last line is often cut in half: the last one [dump] has whole is where it goes on, else the
     * first line with a later time (both start with logcat's threadtime stamp). The newest [max] characters.
     */
    fun missingTail(kept: List<String>, dump: List<String>, max: Int = 256 * 1024): List<String> {
        val lines = dump.filter { STAMP.containsMatchIn(it) }
        var from = 0
        val ends = kept.filter { STAMP.containsMatchIn(it) }.takeLast(4)
        val at = ends.asReversed().firstNotNullOfOrNull { k -> lines.lastIndexOf(k).takeIf { it >= 0 } }
        if (at != null) from = at + 1
        else if (ends.isNotEmpty()) {
            // Not there any more (the system's copy starts later), or only its cut half is: by the time, that half said again
            val last = ends.last().take(STAMP_CHARS)
            from = lines.indexOfFirst { it.take(STAMP_CHARS) >= last }.takeIf { it >= 0 } ?: return emptyList()
        }
        var size = 0
        val out = lines.drop(from).takeLastWhile { size += it.length + 1; size <= max }
        return out
    }

    /** logcat's threadtime stamp, `12-27 17:40:57.495`. */
    private val STAMP = Regex("^\\d\\d-\\d\\d \\d\\d:\\d\\d:\\d\\d\\.\\d{3} ")
    private const val STAMP_CHARS = 18

    fun select(sessions: List<Path>, budget: Long = BugReport.MAX_LOG_BYTES.toLong()): List<Pair<String, Path>> {
        val out = mutableListOf<Pair<String, Path>>()
        var left = budget
        for (session in sessions) {
            // diag.log first (the app's own lines where the system keeps only errors: small, and what a report needs), and
            // tail.log (the session's last seconds), then app.log, the newest part, then app.log.1, app.log.2...
            val parts = session.listFiles().filter { it.isFile && (it.name == DIAG_LOG || it.name == TAIL_LOG) }.sortedBy { it.name } + session.listFiles()
                .filter { it.isFile && it.name.startsWith("app.log") }
                .sortedBy { it.name.substringAfter("app.log").removePrefix(".").toIntOrNull() ?: 0 }
            for (f in parts) {
                val size = f.length
                if (size <= 0L) continue
                if (size > left && out.isNotEmpty()) return out
                out += "logs/${session.name}/${f.name}" to f
                left -= size
                if (left <= 0L) return out
            }
        }
        return out
    }

    fun names(sessions: List<Path>, budget: Long = BugReport.MAX_LOG_BYTES.toLong()): List<String> =
        select(sessions, budget).map { it.first }
}

/** Shared settings-row filtering and value clipping for diagnostic snapshots. */
object BugReportSettings {
    /** Preferences written as the app runs, not settings the player picks. */
    val NOISY_PREFS = setOf("play_millis", "recent_roms", "recent", "resume", "rom_last_played")

    /** Counts the app keeps as a game runs, under a key a game each: in a report's table of settings (as they are then), not
     * a line of the log each time (a hunt and the tips' clock alone were one every 3 seconds, pushing the rest out). */
    private val COUNTER_PREFIXES = listOf("hunts_", "shiny_hunt_", "spoiler_seen_", "played_", "tip_field_ms", "tip_records")

    /** Whether a change of [key] is worth a line in the log: something the player picked. */
    fun logsChange(key: String): Boolean = key !in NOISY_PREFS && COUNTER_PREFIXES.none { key.startsWith(it) }

    fun clip(v: Any?): String {
        val s = v?.toString() ?: "null"
        return if (s.length > 160) s.take(160) + "... (${s.length} chars)" else s
    }

    fun rows(allPrefs: Map<String, Any?>, exportable: (String) -> Boolean): List<Pair<String, String>> =
        allPrefs.entries
            .filter { exportable(it.key) && it.key !in NOISY_PREFS }
            .sortedBy { it.key }
            .map { (k, v) -> k to clip(v) }
}
