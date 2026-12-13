package com.pokedaisy.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.content.FileProvider
import com.pokedaisy.app.diag.BugKind
import com.pokedaisy.app.diag.BugReport
import com.pokedaisy.app.diag.BugReportCode
import com.pokedaisy.app.diag.BugReportContent
import com.pokedaisy.app.diag.BugReportMeta
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * SEND A BUG REPORT on Android (docs/plans/bug-reports.md): the report's zip ([build]: [BugReport]'s layout, every line
 * redacted), its upload to the website's function ([send]: the answer is a code the player pastes in Discord or the
 * feedback form), Android's share sheet ([share]: SHARE, no server) and the reports sent so far ([history]).
 * Blocking: off the UI thread.
 */
object BugReports {
    /** A report made and ready to go: its zip and what it says. */
    class Built(val file: File, val content: BugReportContent, val meta: BugReportMeta)

    sealed interface Sent {
        data class Done(val code: String) : Sent
        /** Couldn't reach the server: kept, and sent on a later start ([flushQueued]). */
        data class Queued(val reason: String) : Sent
        /** The server said no (too big, too many today...). */
        data class Refused(val reason: String) : Sent
    }

    /** One report sent: its code, when, and what it was about. */
    data class Past(val code: String, val at: Long, val kind: BugKind, val game: String)

    private const val MAX_QUEUED = 5

    private fun dir(context: Context) = File(context.filesDir, "bug-reports").apply { mkdirs() }
    private fun queueDir(context: Context) = File(dir(context), "queue").apply { mkdirs() }
    private fun outDir(context: Context) = File(context.cacheDir, "bug-reports").apply { mkdirs() }
    private fun historyFile(context: Context) = File(dir(context), "sent.tsv")

    private val stamp get() = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())

    /** What the report says, without its logs' text: the preview the player reads before SEND. */
    fun content(context: Context, kind: BugKind, note: String, logs: List<String> = logNames(context)): BugReportContent {
        val r = Diagnostics.redactor(context)
        val clean = { rows: List<Pair<String, String>> -> rows.map { (k, v) -> k to r.line(v) } }
        val extras = mutableListOf<Pair<String, String>>()
        Diagnostics.problems().takeIf { it.isNotEmpty() }?.let { extras += "Watchdog" to r.text(it.joinToString("\n")) }
        extras += "Last exits" to r.text(Diagnostics.exits(context))
        return BugReportContent(
            app = BuildConfig.VERSION_NAME, build = BuildConfig.VERSION_CODE, platform = "android",
            createdAt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date()),
            kind = kind, note = r.text(note.take(BugReport.MAX_NOTE_CHARS)),
            device = clean(Diagnostics.deviceRows(context)),
            game = clean(Diagnostics.game),
            settings = clean(Diagnostics.settingsRows(context)),
            logs = logs, extras = extras,
        )
    }

    /** The logs a report would carry, by their name in the zip, newest session first, within [budget] bytes. */
    private fun logFiles(context: Context, budget: Long): List<Pair<String, File>> {
        val out = mutableListOf<Pair<String, File>>()
        var left = budget
        for (session in Diagnostics.sessions(context)) {
            // app.log is the newest part, then app.log.1, .2...
            val parts = session.listFiles { f -> f.isFile && f.name.startsWith("app.log") }.orEmpty()
                .sortedBy { it.name.substringAfter("app.log").removePrefix(".").toIntOrNull() ?: 0 }
            for (f in parts) {
                if (f.length() == 0L) continue
                if (f.length() > left && out.isNotEmpty()) return out
                out += "logs/${session.name}/${f.name}" to f
                left -= f.length()
                if (left <= 0) return out
            }
        }
        return out
    }

    fun logNames(context: Context): List<String> = logFiles(context, BugReport.MAX_LOG_BYTES.toLong()).map { it.first }

    /**
     * The report's zip in the cache: report.txt, report.json, the logs (redacted line by line) and [screenshots] (name ->
     * PNG). Made smaller (fewer logs) until it fits [BugReport.MAX_UPLOAD_BYTES].
     */
    fun build(context: Context, kind: BugKind, note: String, screenshots: List<Pair<String, ByteArray>> = emptyList()): Built {
        outDir(context).listFiles()?.forEach { it.delete() }   // the last report's, shared or sent already
        val r = Diagnostics.redactor(context)
        var budget = BugReport.MAX_LOG_BYTES.toLong()
        while (true) {
            val logs = logFiles(context, budget)
            val content = content(context, kind, note, logs.map { it.first })
            val file = File(outDir(context), "pokedaisy-report-$stamp.zip")
            ZipOutputStream(file.outputStream().buffered()).use { zip ->
                zip.putNextEntry(ZipEntry("report.txt")); zip.write(content.text().toByteArray()); zip.closeEntry()
                zip.putNextEntry(ZipEntry("report.json")); zip.write(content.json().toByteArray()); zip.closeEntry()
                for ((name, f) in logs) {
                    zip.putNextEntry(ZipEntry(name))
                    runCatching {
                        f.bufferedReader().useLines { lines ->
                            val w = zip.bufferedWriter()
                            for (line in lines) { w.write(r.line(line)); w.write("\n") }
                            w.flush()
                        }
                    }
                    zip.closeEntry()
                }
                for ((name, png) in screenshots) {
                    zip.putNextEntry(ZipEntry("screenshots/$name.png")); zip.write(png); zip.closeEntry()
                }
            }
            if (file.length() <= BugReport.MAX_UPLOAD_BYTES || budget < 256 * 1024) {
                val meta = BugReportMeta(
                    app = BuildConfig.VERSION_NAME, build = BuildConfig.VERSION_CODE, platform = "android",
                    device = "${Build.MANUFACTURER} ${Build.MODEL}", os = "Android ${Build.VERSION.RELEASE}",
                    game = Diagnostics.game.firstOrNull { it.first == "name" }?.second.orEmpty(), kind = kind,
                    core = Diagnostics.game.firstOrNull { it.first == "platform" }?.second.orEmpty(),
                )
                return Built(file, content, meta)
            }
            file.delete()
            budget /= 2
        }
    }

    /** Uploads [built]; on no network it's queued for the next start. */
    fun send(context: Context, built: Built): Sent {
        val result = post(built.file, built.meta.header())
        return when (result) {
            is Sent.Done -> { remember(context, Past(result.code, System.currentTimeMillis(), built.meta.kind, built.meta.game)); result }
            is Sent.Queued -> {
                runCatching {
                    val name = "report-$stamp"
                    built.file.copyTo(File(queueDir(context), "$name.zip"), overwrite = true)
                    File(queueDir(context), "$name.meta").writeText(built.meta.header() + "\n" + built.meta.kind.id + "\n" + built.meta.game)
                    // The newest few wait; older ones go (a device offline for weeks shouldn't fill up with them).
                    queueDir(context).listFiles { f -> f.name.endsWith(".zip") }.orEmpty().sortedByDescending { it.name }.drop(MAX_QUEUED)
                        .forEach { it.delete(); File(it.path.removeSuffix(".zip") + ".meta").delete() }
                }
                result
            }
            is Sent.Refused -> result
        }
    }

    /** Reports that couldn't go out before: sent now (a process start, after a short wait). */
    fun flushQueued(context: Context) {
        val app = context.applicationContext
        val queued = queueDir(app).listFiles { f -> f.name.endsWith(".zip") }.orEmpty()
        if (queued.isEmpty()) return
        Thread({
            Thread.sleep(15_000)
            for (zip in queued.sortedBy { it.name }) {
                val meta = File(zip.path.removeSuffix(".zip") + ".meta")
                val lines = runCatching { meta.readLines() }.getOrNull() ?: run { zip.delete(); continue }
                when (val r = post(zip, lines.getOrNull(0).orEmpty())) {
                    is Sent.Done -> {
                        remember(app, Past(r.code, System.currentTimeMillis(), BugKind.of(lines.getOrNull(1)), lines.getOrNull(2).orEmpty()))
                        Log.i(Diagnostics.TAG, "queued bug report sent: ${r.code}")
                        zip.delete(); meta.delete()
                    }
                    is Sent.Refused -> { zip.delete(); meta.delete() }
                    is Sent.Queued -> return@Thread
                }
            }
        }, "pokedaisy-bug-report-queue").apply { isDaemon = true; start() }
    }

    /** Reports waiting for the network. */
    fun queuedCount(context: Context): Int = queueDir(context).listFiles { f -> f.name.endsWith(".zip") }?.size ?: 0

    private fun post(file: File, metaHeader: String): Sent = try {
        val c = URL(BugReport.ENDPOINT).openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        c.doOutput = true
        c.setFixedLengthStreamingMode(file.length())
        c.setRequestProperty("Content-Type", "application/zip")
        c.setRequestProperty(BugReport.META_HEADER, metaHeader)
        c.setRequestProperty("User-Agent", "PokeDaisy/${BuildConfig.VERSION_NAME} (Android ${Build.VERSION.RELEASE})")
        c.outputStream.use { out -> file.inputStream().use { it.copyTo(out) } }
        val status = c.responseCode
        val body = runCatching { (if (status < 400) c.inputStream else c.errorStream)?.bufferedReader()?.readText() }.getOrNull().orEmpty()
        c.disconnect()
        val json = runCatching { org.json.JSONObject(body) }.getOrNull()
        when {
            status in 200..299 -> json?.optString("code")?.let(BugReportCode::normalize)?.let { Sent.Done(it) }
                ?: Sent.Refused("unexpected answer")
            status == 429 -> Sent.Refused("rate_limited")
            // No endpoint (yet, or for now): kept and sent later, like no connection.
            status == 404 || status == 405 -> Sent.Queued("HTTP $status")
            status in 400..499 -> Sent.Refused(json?.optString("error")?.ifEmpty { null } ?: "HTTP $status")
            else -> Sent.Queued("HTTP $status")
        }
    } catch (e: Exception) {
        Sent.Queued(e.message ?: "offline")
    }

    /** Android's share sheet with [built]'s zip (a chat app, e-mail, Files). */
    fun share(activity: Activity, built: Built) {
        val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.updates", built.file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "PokeDaisy bug report")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        activity.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }

    /** The reports sent from this device, newest first. */
    fun history(context: Context): List<Past> = runCatching {
        historyFile(context).readLines().mapNotNull { line ->
            val f = line.split('\t')
            val code = f.getOrNull(0)?.let(BugReportCode::normalize) ?: return@mapNotNull null
            Past(code, f.getOrNull(1)?.toLongOrNull() ?: 0L, BugKind.of(f.getOrNull(2)), f.getOrNull(3).orEmpty())
        }.reversed()
    }.getOrDefault(emptyList())

    private fun remember(context: Context, p: Past) = runCatching {
        val f = historyFile(context)
        val kept = runCatching { f.readLines() }.getOrDefault(emptyList()).takeLast(19)
        f.writeText((kept + "${p.code}\t${p.at}\t${p.kind.id}\t${p.game.replace('\t', ' ')}").joinToString("\n", postfix = "\n"))
    }
}
