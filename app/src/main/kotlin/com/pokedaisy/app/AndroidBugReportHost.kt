package com.pokedaisy.app

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.Window
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.diag.BugReportHost
import com.pokedaisy.app.diag.BugReportOutcome
import com.pokedaisy.app.diag.BugReportPastRow
import com.pokedaisy.app.diag.BugKind
import java.io.ByteArrayOutputStream
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * SEND A BUG REPORT's Android side ([BugReports] makes, sends and shares the zip). [screens] gives the pictures of the
 * game's screens a report may carry - null where no game is open (the top-screen Settings) - as copy targets: the
 * game's GL surface (a SurfaceView, which a window copy would leave black) and the second screen's window.
 */
class AndroidBugReportHost(
    private val activity: Activity,
    override val canType: Boolean,
    private val screens: (() -> List<Pair<String, ScreenSource>>)? = null,
) : BugReportHost {
    /** Something PixelCopy can read: a SurfaceView, or a whole window. */
    sealed interface ScreenSource {
        class Surface(val view: SurfaceView) : ScreenSource
        class OfWindow(val window: Window, val width: Int, val height: Int) : ScreenSource
    }

    private val main = Handler(Looper.getMainLooper())
    override val canScreenshot: Boolean get() = screens != null
    override val canShare: Boolean get() = canType

    private fun work(name: String, job: () -> Unit) = Thread(job, name).apply { isDaemon = true; start() }

    override fun preview(kind: BugKind, note: String, done: (String) -> Unit) {
        work("bug-report-preview") {
            val text = runCatching { BugReports.content(activity, kind, note).text() }.getOrElse { "(${it.message})" }
            main.post { done(text) }
        }
    }

    override fun send(kind: BugKind, note: String, screenshots: Boolean, done: (BugReportOutcome) -> Unit) {
        val shots = if (screenshots) captureAll() else null
        work("bug-report-send") {
            val outcome = runCatching {
                val built = BugReports.build(activity, kind, note, shots?.get().orEmpty())
                when (val r = BugReports.send(activity, built)) {
                    is BugReports.Sent.Done -> BugReportOutcome.Sent(r.code)
                    is BugReports.Sent.Queued -> BugReportOutcome.Queued
                    is BugReports.Sent.Refused -> BugReportOutcome.Failed(refusal(r.reason))
                }
            }.getOrElse { BugReportOutcome.Failed(tr("The report couldn't be made: {0}", it.message ?: it.javaClass.simpleName)) }
            main.post { done(outcome) }
        }
    }

    override fun share(kind: BugKind, note: String, screenshots: Boolean, done: (String?) -> Unit) {
        val shots = if (screenshots) captureAll() else null
        work("bug-report-share") {
            val built = runCatching { BugReports.build(activity, kind, note, shots?.get().orEmpty()) }
            main.post {
                built.onSuccess { b ->
                    runCatching { BugReports.share(activity, b) }
                        .onSuccess { done(null) }
                        .onFailure { done(tr("No app here can take the file")) }
                }.onFailure { done(tr("The report couldn't be made: {0}", it.message ?: it.javaClass.simpleName)) }
            }
        }
    }

    override fun copy(code: String) {
        runCatching {
            val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("PokeDaisy bug report", code))
        }
    }

    override fun history(): List<BugReportPastRow> {
        val fmt = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
        return BugReports.history(activity).map { BugReportPastRow(it.code, fmt.format(Date(it.at)), it.kind, it.game) }
    }

    override fun queued(): Int = BugReports.queuedCount(activity)

    private fun refusal(reason: String): String = when (reason) {
        "rate_limited" -> tr("Too many reports from here for now. Try again in an hour.")
        "too_large" -> tr("The report came out too big to send. Use SHARE FILE instead.")
        else -> tr("The report wasn't taken ({0}). Use SHARE FILE instead.", reason)
    }

    /** Copies of the game's screens, started on the UI thread now; [Pending.get] waits for them (a few seconds at most). */
    private fun captureAll(): Pending {
        val sources = runCatching { screens?.invoke() }.getOrNull().orEmpty()
        val out = java.util.Collections.synchronizedList(mutableListOf<Pair<String, ByteArray>>())
        val latch = CountDownLatch(sources.size)
        for ((name, src) in sources) {
            val (w, h) = when (src) {
                is ScreenSource.Surface -> src.view.width to src.view.height
                is ScreenSource.OfWindow -> src.width to src.height
            }
            if (w <= 0 || h <= 0) { latch.countDown(); continue }
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val listener = PixelCopy.OnPixelCopyFinishedListener { result ->
                if (result == PixelCopy.SUCCESS) {
                    // Off the UI thread: a PNG of a 1080p screen takes a moment.
                    work("bug-report-png") {
                        runCatching {
                            val png = ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
                            out += name to png
                        }
                        latch.countDown()
                    }
                } else latch.countDown()
            }
            runCatching {
                when (src) {
                    is ScreenSource.Surface -> PixelCopy.request(src.view, bmp, listener, main)
                    is ScreenSource.OfWindow -> PixelCopy.request(src.window, bmp, listener, main)
                }
            }.onFailure { latch.countDown() }
        }
        return Pending { latch.await(4, TimeUnit.SECONDS); out.toList().sortedBy { it.first } }
    }

    private fun interface Pending { fun get(): List<Pair<String, ByteArray>> }
}
