@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.pokedaisy.app.ios

import com.pokedaisy.app.companion.data.Logs
import com.pokedaisy.app.companion.data.readBytes
import com.pokedaisy.app.diag.BugKind
import com.pokedaisy.app.diag.BugReport
import com.pokedaisy.app.diag.BugReportContent
import com.pokedaisy.app.diag.BugReportHistory
import com.pokedaisy.app.diag.BugReportHost
import com.pokedaisy.app.diag.BugReportLogs
import com.pokedaisy.app.diag.BugReportMessages
import com.pokedaisy.app.diag.BugReportMeta
import com.pokedaisy.app.diag.BugReportOutcome
import com.pokedaisy.app.diag.BugReportPast
import com.pokedaisy.app.diag.BugReportPastRow
import com.pokedaisy.app.diag.BugReportQueue
import com.pokedaisy.app.diag.BugReportSendResult
import com.pokedaisy.app.diag.BugReportUpload
import com.pokedaisy.app.diag.BugReportZip
import com.pokedaisy.app.game.GameViewController
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import okio.Path
import okio.Path.Companion.toPath
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSData
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSString
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSURLSession
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.dataTaskWithRequest
import platform.Foundation.setHTTPBody
import platform.Foundation.setHTTPMethod
import platform.Foundation.setValue
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIDevice
import platform.UIKit.UIPasteboard
import platform.UIKit.UIViewController
import platform.UIKit.popoverPresentationController
import platform.darwin.DISPATCH_TIME_FOREVER
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_queue_create
import platform.darwin.dispatch_semaphore_create
import platform.darwin.dispatch_semaphore_signal
import platform.darwin.dispatch_semaphore_wait

/**
 * iOS implementation of [BugReportHost] for SEND A BUG REPORT: builds redacted ZIP reports using shared
 * [BugReportZip]/[BugReportContent], uploads via [NSURLSession], queues offline reports via [BugReportQueue],
 * exports via [UIActivityViewController], and captures in-game screenshots from [GameViewController] via Skia.
 */
internal class IosBugReportHost(
    private val filesDir: Path = appFilesDir(),
    private val cachesDir: Path = defaultCachesDir(),
    private val presentFrom: () -> UIViewController? = { null },
    private val captureScreens: (() -> List<Pair<String, ByteArray>>)? = null,
    private val upload: (Path, String) -> BugReportSendResult = { file, header -> post(file, header) },
    private val nowMillis: () -> Long = IosDiagnostics::nowMillis,
    private val onMain: (() -> Unit) -> Unit = { block -> dispatch_async(dispatch_get_main_queue(), block) },
    private val onBackground: (() -> Unit) -> Unit = { block -> dispatch_async(workQueue, block) },
) : BugReportHost {
    override val canType: Boolean = true
    override val canScreenshot: Boolean get() = captureScreens != null
    override val canShare: Boolean = true

    private val reportDir: Path get() = filesDir / "bug-reports"
    private val queueDir: Path get() = reportDir / "queue"
    private val outDir: Path get() = cachesDir / "bug-reports"
    private val historyFile: Path get() = reportDir / "sent.tsv"

    internal fun buildContent(kind: BugKind, note: String, logs: List<String> = logNames()): BugReportContent {
        val extras = mutableListOf<Pair<String, String>>()
        IosDiagnostics.problems().takeIf { it.isNotEmpty() }?.let { extras += "Watchdog" to it.joinToString("\n") }
        return BugReportContent.redacted(
            redactor = IosDiagnostics.redactor(filesDir),
            app = IosDiagnostics.appVersion,
            build = IosDiagnostics.buildNumber,
            platform = "ios",
            createdAt = IosDiagnostics.formatCreatedAt(nowMillis()),
            kind = kind,
            note = note,
            device = IosDiagnostics.deviceRows() + ("detailed log" to if (com.pokedaisy.app.companion.DetailedLog.on) "on" else "off"),
            game = IosDiagnostics.game,
            settings = IosDiagnostics.settingsRows(),
            logs = logs,
            extras = extras,
        )
    }

    private fun logNames(): List<String> = BugReportLogs.names(IosDiagnostics.sessions(filesDir))

    private fun buildMeta(kind: BugKind): BugReportMeta {
        val dev = UIDevice.currentDevice
        val gameRows = IosDiagnostics.game
        return BugReportMeta(
            app = IosDiagnostics.appVersion,
            build = IosDiagnostics.buildNumber,
            platform = "ios",
            device = dev.model,
            os = "${dev.systemName} ${dev.systemVersion}",
            game = gameRows.firstOrNull { it.first == "name" }?.second.orEmpty(),
            kind = kind,
            core = gameRows.firstOrNull { it.first == "platform" }?.second.orEmpty(),
        )
    }

    private fun buildArchive(kind: BugKind, note: String, screenshots: List<Pair<String, ByteArray>>): Pair<Path, BugReportMeta> {
        val stamp = IosDiagnostics.formatStamp(nowMillis())
        val (zipPath, _) = BugReportZip.build(
            outDir = outDir,
            stamp = stamp,
            sessions = IosDiagnostics.sessions(filesDir),
            redactor = IosDiagnostics.redactor(filesDir),
            screenshots = screenshots,
        ) { logs -> buildContent(kind, note, logs) }
        return zipPath to buildMeta(kind)
    }

    override fun preview(kind: BugKind, note: String, done: (String) -> Unit) {
        onBackground {
            val text = runCatching { buildContent(kind, note).text() }.getOrElse { "(${it.message})" }
            onMain { done(text) }
        }
    }

    override fun send(kind: BugKind, note: String, screenshots: Boolean, done: (BugReportOutcome) -> Unit) {
        onBackground {
            val outcome = runCatching {
                val shots = if (screenshots) runCatching { captureScreens?.invoke() }.getOrNull().orEmpty() else emptyList()
                val (zipPath, meta) = buildArchive(kind, note, shots)
                when (val r = upload(zipPath, meta.header())) {
                    is BugReportSendResult.Done -> {
                        BugReportHistory.remember(historyFile, BugReportPast(r.code, nowMillis(), meta.kind, meta.game))
                        BugReportOutcome.Sent(r.code)
                    }
                    is BugReportSendResult.Queued -> {
                        BugReportQueue.enqueue(queueDir, zipPath, IosDiagnostics.formatStamp(nowMillis()), meta)
                        BugReportOutcome.Queued
                    }
                    is BugReportSendResult.Refused -> BugReportOutcome.Failed(BugReportMessages.refusal(r.reason))
                }
            }.getOrElse { BugReportOutcome.Failed(BugReportMessages.buildFailed(it.message ?: it::class.simpleName ?: "error")) }
            onMain { done(outcome) }
        }
    }

    override fun share(kind: BugKind, note: String, screenshots: Boolean, done: (String?) -> Unit) {
        onBackground {
            val built = runCatching {
                val shots = if (screenshots) runCatching { captureScreens?.invoke() }.getOrNull().orEmpty() else emptyList()
                buildArchive(kind, note, shots).first
            }
            onMain {
                built.onSuccess { zipPath ->
                    val from = presentFrom()
                    if (from == null) {
                        done(BugReportMessages.shareFailed())
                        return@onSuccess
                    }
                    runCatching {
                        val url = NSURL.fileURLWithPath(zipPath.toString())
                        val sheet = UIActivityViewController(listOf(url), null)
                        sheet.popoverPresentationController?.let {
                            it.sourceView = from.view
                            it.sourceRect = from.view.bounds
                        }
                        from.presentViewController(sheet, animated = true, completion = null)
                    }.onSuccess { done(null) }
                        .onFailure { done(BugReportMessages.shareFailed()) }
                }.onFailure {
                    done(BugReportMessages.buildFailed(it.message ?: it::class.simpleName ?: "error"))
                }
            }
        }
    }

    override fun copy(code: String) {
        runCatching { UIPasteboard.generalPasteboard.string = code }
    }

    override fun history(): List<BugReportPastRow> =
        BugReportHistory.read(historyFile).map { BugReportPastRow(it.code, FoundationDates.shortDateTime(it.at), it.kind, it.game) }

    override fun queued(): Int = BugReportQueue.count(queueDir)

    companion object {
        private const val NDS_BOTTOM_W = 256
        private const val NDS_BOTTOM_H = 192
        private val workQueue = dispatch_queue_create("com.pokedaisy.bug-report", null)

        fun defaultCachesDir(): Path {
            val base = NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, true)
                .firstOrNull() as? String ?: NSTemporaryDirectory()
            return base.toPath() / "PokeDaisy"
        }

        /** Creates a host for Library Settings (`game == null`) or an active game session. */
        fun create(
            game: GameViewController?,
            nds: Boolean,
            presentFrom: () -> UIViewController?,
            filesDir: Path = appFilesDir(),
        ): IosBugReportHost {
            IosDiagnostics.start(filesDir)
            val capture: (() -> List<Pair<String, ByteArray>>)? = game?.let { g ->
                { captureGameScreens(g, nds) }
            }
            return IosBugReportHost(filesDir = filesDir, presentFrom = presentFrom, captureScreens = capture)
        }

        /** Attempts to upload any queued bug reports in the background on startup. */
        fun flushQueued(filesDir: Path = appFilesDir()) {
            val reportDir = filesDir / "bug-reports"
            val qDir = reportDir / "queue"
            if (BugReportQueue.count(qDir) == 0) return
            dispatch_async(workQueue) {
                BugReportQueue.flush(
                    queueDir = qDir,
                    historyFile = reportDir / "sent.tsv",
                    nowMillis = IosDiagnostics::nowMillis,
                    upload = ::post,
                    onSent = { code -> Logs.i("queued bug report sent: $code", tag = IosDiagnostics.TAG) },
                )
            }
        }

        internal fun captureGameScreens(game: GameViewController, nds: Boolean): List<Pair<String, ByteArray>> {
            val out = mutableListOf<Pair<String, ByteArray>>()
            game.captureTopFrameSnapshot()?.let { snap ->
                encodeRgbaPng(snap.pixels, snap.width, snap.height)?.let { png ->
                    out += (if (nds) "top" else "game") to png
                }
            }
            if (nds) {
                game.ndsBottomBuffer.snapshotBytes()?.let { pixels ->
                    encodeRgbaPng(pixels, NDS_BOTTOM_W, NDS_BOTTOM_H)?.let { png ->
                        out += "bottom" to png
                    }
                }
            }
            return out
        }

        internal fun encodeRgbaPng(pixels: ByteArray, width: Int, height: Int): ByteArray? {
            if (width <= 0 || height <= 0) return null
            val expected = width.toLong() * height.toLong() * 4L
            if (expected <= 0L || pixels.size.toLong() < expected) return null
            val info = ImageInfo(width, height, ColorType.RGBA_8888, ColorAlphaType.OPAQUE)
            return runCatching {
                Image.makeRaster(info, pixels, width * 4).encodeToData(EncodedImageFormat.PNG)?.bytes
            }.getOrNull()
        }

        internal fun post(file: Path, metaHeader: String): BugReportSendResult {
            val url = NSURL.URLWithString(BugReport.ENDPOINT) ?: return BugReportSendResult.Refused("bad url")
            val bytes = runCatching { file.readBytes() }.getOrElse { return BugReportSendResult.Refused(it.message ?: "unreadable") }
            val req = NSMutableURLRequest.requestWithURL(url, cachePolicy = 1u, timeoutInterval = 30.0)
            req.setHTTPMethod("POST")
            req.setValue("application/zip", forHTTPHeaderField = "Content-Type")
            req.setValue(metaHeader, forHTTPHeaderField = BugReport.META_HEADER)
            val dev = UIDevice.currentDevice
            req.setValue(
                "PokeDaisy/${IosDiagnostics.appVersion} (${dev.systemName} ${dev.systemVersion})",
                forHTTPHeaderField = "User-Agent",
            )
            req.setHTTPBody(
                if (bytes.isEmpty()) NSData()
                else bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong()) },
            )
            var result: BugReportSendResult = BugReportSendResult.Queued("offline")
            val sem = dispatch_semaphore_create(0)
            NSURLSession.sharedSession.dataTaskWithRequest(req) { data, response, error ->
                result = when {
                    error != null -> BugReportSendResult.Queued(error.localizedDescription)
                    response is NSHTTPURLResponse -> {
                        val status = response.statusCode.toInt()
                        val body = data?.let { d ->
                            NSString.create(data = d, encoding = NSUTF8StringEncoding)?.toString()
                        }.orEmpty()
                        BugReportUpload.parseResponse(status, body)
                    }
                    else -> BugReportSendResult.Queued("no response")
                }
                dispatch_semaphore_signal(sem)
            }.resume()
            dispatch_semaphore_wait(sem, DISPATCH_TIME_FOREVER)
            return result
        }
    }
}
