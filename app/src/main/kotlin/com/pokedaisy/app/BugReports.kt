package com.pokedaisy.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.content.FileProvider
import com.pokedaisy.app.diag.BugKind
import com.pokedaisy.app.diag.BugReport
import com.pokedaisy.app.diag.BugReportContent
import com.pokedaisy.app.diag.BugReportHistory
import com.pokedaisy.app.diag.BugReportLogs
import com.pokedaisy.app.diag.BugReportMeta
import com.pokedaisy.app.diag.BugReportPast
import com.pokedaisy.app.diag.BugReportQueue
import com.pokedaisy.app.diag.BugReportSendResult
import com.pokedaisy.app.diag.BugReportUpload
import com.pokedaisy.app.diag.BugReportZip
import okio.Path.Companion.toOkioPath
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * SEND A BUG REPORT on Android (docs/plans/bug-reports.md): delegates report assembly, ZIP writing, history TSV,
 * queue bookkeeping, and response parsing to shared `com.pokedaisy.app.diag` helpers; adds Android HTTP upload and
 * share sheet integration. Blocking: off the UI thread.
 */
object BugReports {
    /** A report made and ready to go: its zip and what it says. */
    class Built(val file: File, val content: BugReportContent, val meta: BugReportMeta)

    private fun dir(context: Context) = File(context.filesDir, "bug-reports").apply { mkdirs() }
    private fun queueDir(context: Context) = File(dir(context), "queue").apply { mkdirs() }
    private fun outDir(context: Context) = File(context.cacheDir, "bug-reports").apply { mkdirs() }
    private fun historyFile(context: Context) = File(dir(context), "sent.tsv")

    private val stamp get() = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())

    private fun sessionPaths(context: Context) = Diagnostics.sessions(context).map { it.toOkioPath() }

    /** What the report says, without its logs' text: the preview the player reads before SEND. */
    fun content(context: Context, kind: BugKind, note: String, logs: List<String> = logNames(context)): BugReportContent {
        val extras = mutableListOf<Pair<String, String>>()
        Diagnostics.problems().takeIf { it.isNotEmpty() }?.let { extras += "Watchdog" to it.joinToString("\n") }
        extras += "Last exits" to Diagnostics.exits(context)
        return BugReportContent.redacted(
            redactor = Diagnostics.redactor(context),
            app = BuildConfig.VERSION_NAME,
            build = BuildConfig.VERSION_CODE,
            platform = "android",
            createdAt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date()),
            kind = kind,
            note = note,
            device = Diagnostics.deviceRows(context) + ("detailed log" to if (com.pokedaisy.app.companion.DetailedLog.on) "on" else "off"),
            game = Diagnostics.game,
            settings = Diagnostics.settingsRows(context),
            logs = logs,
            extras = extras,
        )
    }

    fun logNames(context: Context): List<String> = BugReportLogs.names(sessionPaths(context))

    /**
     * The report's zip in the cache: report.txt, report.json, the logs (redacted line by line) and [screenshots] (name ->
     * PNG). Made smaller (fewer logs) until it fits [BugReport.MAX_UPLOAD_BYTES].
     */
    fun build(context: Context, kind: BugKind, note: String, screenshots: List<Pair<String, ByteArray>> = emptyList()): Built {
        val (zipPath, content) = BugReportZip.build(
            outDir = outDir(context).toOkioPath(),
            stamp = stamp,
            sessions = sessionPaths(context),
            redactor = Diagnostics.redactor(context),
            screenshots = screenshots,
        ) { logNames -> content(context, kind, note, logNames) }
        val meta = BugReportMeta(
            app = BuildConfig.VERSION_NAME, build = BuildConfig.VERSION_CODE, platform = "android",
            device = "${Build.MANUFACTURER} ${Build.MODEL}", os = "Android ${Build.VERSION.RELEASE}",
            game = Diagnostics.game.firstOrNull { it.first == "name" }?.second.orEmpty(), kind = kind,
            core = Diagnostics.game.firstOrNull { it.first == "platform" }?.second.orEmpty(),
        )
        return Built(zipPath.toFile(), content, meta)
    }

    /** Uploads [built]; on no network it's queued for the next start. */
    fun send(context: Context, built: Built): BugReportSendResult {
        val result = post(built.file, built.meta.header())
        return when (result) {
            is BugReportSendResult.Done -> {
                BugReportHistory.remember(
                    historyFile(context).toOkioPath(),
                    BugReportPast(result.code, System.currentTimeMillis(), built.meta.kind, built.meta.game),
                )
                result
            }
            is BugReportSendResult.Queued -> {
                BugReportQueue.enqueue(queueDir(context).toOkioPath(), built.file.toOkioPath(), stamp, built.meta)
                result
            }
            is BugReportSendResult.Refused -> result
        }
    }

    /** Reports that couldn't go out before: sent now (a process start, after a short wait). */
    fun flushQueued(context: Context) {
        val app = context.applicationContext
        val qDir = queueDir(app).toOkioPath()
        if (BugReportQueue.count(qDir) == 0) return
        Thread({
            Thread.sleep(15_000)
            BugReportQueue.flush(
                queueDir = qDir,
                historyFile = historyFile(app).toOkioPath(),
                nowMillis = System::currentTimeMillis,
                upload = { zip, metaHeader -> post(zip.toFile(), metaHeader) },
                onSent = { code -> Diagnostics.note(Log.INFO, Diagnostics.TAG, "queued bug report sent: $code") },
            )
        }, "pokedaisy-bug-report-queue").apply { isDaemon = true; start() }
    }

    /** Reports waiting for the network. */
    fun queuedCount(context: Context): Int = BugReportQueue.count(queueDir(context).toOkioPath())

    private fun post(file: File, metaHeader: String): BugReportSendResult = try {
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
        BugReportUpload.parseResponse(status, body)
    } catch (e: Exception) {
        BugReportSendResult.Queued(e.message ?: "offline")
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
    fun history(context: Context): List<BugReportPast> = BugReportHistory.read(historyFile(context).toOkioPath())
}
