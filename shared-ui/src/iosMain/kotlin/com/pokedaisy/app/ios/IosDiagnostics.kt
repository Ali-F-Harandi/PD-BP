@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.pokedaisy.app.ios

import com.pokedaisy.app.SettingsBackup
import com.pokedaisy.app.companion.data.Logs
import com.pokedaisy.app.companion.data.delete
import com.pokedaisy.app.companion.data.deleteRecursively
import com.pokedaisy.app.companion.data.isDirectory
import com.pokedaisy.app.companion.data.isFile
import com.pokedaisy.app.companion.data.length
import com.pokedaisy.app.companion.data.listFiles
import com.pokedaisy.app.companion.data.mkdirs
import com.pokedaisy.app.companion.data.moveTo
import com.pokedaisy.app.diag.BugReportSettings
import com.pokedaisy.app.diag.LogRedactor
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKString
import kotlinx.cinterop.useContents
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer
import okio.use
import platform.Foundation.NSBundle
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSHomeDirectory
import platform.Foundation.NSLocale
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSUserDefaults
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.timeIntervalSince1970
import platform.GameController.GCController
import platform.UIKit.UIDevice
import platform.UIKit.UIScreen
import platform.posix.uname
import platform.posix.utsname
import kotlin.concurrent.Volatile
import kotlin.math.roundToInt

/**
 * iOS diagnostics collector for SEND A BUG REPORT: captures [Logs] into rotating session log files under
 * `<filesDir>/logs/<session>/app.log` (newest [KEEP_SESSIONS] kept), tracks the active game and watchdog lines,
 * and builds device & settings snapshots redacted via [LogRedactor.ios].
 */
internal object IosDiagnostics {
    const val TAG = "pokedaisy/diag"
    const val KEEP_SESSIONS = 6
    private const val ROTATE_BYTES = 1024L * 1024L
    private const val ROTATE_FILES = 3
    private const val MAX_PROBLEMS = 5

    private val lock = SynchronizedObject()
    private val fmtLock = SynchronizedObject()

    @Volatile private var started = false
    @Volatile var captureError: String? = null
        private set
    @Volatile var sessionDir: Path? = null
        private set

    /** The active (or most recently opened) game in this process. */
    @Volatile var game: List<Pair<String, String>> = emptyList()
        private set

    private val problems = ArrayDeque<String>()

    private val posixLocale = NSLocale(localeIdentifier = "en_US_POSIX")
    private val stampFmt = NSDateFormatter().apply { locale = posixLocale; dateFormat = "yyyy-MM-dd_HH-mm-ss" }
    private val createdFmt = NSDateFormatter().apply { locale = posixLocale; dateFormat = "yyyy-MM-dd HH:mm:ss Z" }
    private val logTimeFmt = NSDateFormatter().apply { locale = posixLocale; dateFormat = "MM-dd HH:mm:ss.SSS" }
    private val clockFmt = NSDateFormatter().apply { locale = posixLocale; dateFormat = "HH:mm:ss" }

    val appVersion: String
        get() = NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String ?: "0.0.0"

    val buildNumber: Int
        get() = (NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleVersion") as? String)?.toIntOrNull() ?: 0

    fun nowMillis(): Long = (NSDate().timeIntervalSince1970 * 1000.0).toLong()

    fun formatStamp(epochMillis: Long = nowMillis()): String = synchronized(fmtLock) {
        stampFmt.stringFromDate(NSDate.dateWithTimeIntervalSince1970(epochMillis / 1000.0))
    }

    fun formatCreatedAt(epochMillis: Long = nowMillis()): String = synchronized(fmtLock) {
        createdFmt.stringFromDate(NSDate.dateWithTimeIntervalSince1970(epochMillis / 1000.0))
    }

    private fun formatLogTime(epochMillis: Long = nowMillis()): String = synchronized(fmtLock) {
        logTimeFmt.stringFromDate(NSDate.dateWithTimeIntervalSince1970(epochMillis / 1000.0))
    }

    private fun formatClock(epochMillis: Long = nowMillis()): String = synchronized(fmtLock) {
        clockFmt.stringFromDate(NSDate.dateWithTimeIntervalSince1970(epochMillis / 1000.0))
    }

    fun logsDir(filesDir: Path = appFilesDir()): Path = filesDir / "logs"

    fun redactor(filesDir: Path = appFilesDir()): LogRedactor = LogRedactor.ios(
        homeDir = runCatching { NSHomeDirectory() }.getOrNull(),
        filesDir = filesDir.toString(),
        bundleDir = runCatching { NSBundle.mainBundle.bundlePath }.getOrNull(),
    )

    /** Starts file-backed log capture and records the session & device header. Safe to call more than once. */
    fun start(filesDir: Path = appFilesDir()) {
        val shouldLogHeader = synchronized(lock) {
            if (started) return
            started = true
            startCaptureLocked(filesDir)
            installSinkLocked()
            true
        }
        if (shouldLogHeader) {
            Logs.i("session: PokeDaisy $appVersion ($buildNumber)", tag = TAG)
            for ((k, v) in deviceRows()) Logs.i("device: $k = $v", tag = TAG)
        }
    }

    private fun startCaptureLocked(filesDir: Path) {
        runCatching {
            val root = logsDir(filesDir)
            root.mkdirs()
            val dir = root / formatStamp()
            dir.mkdirs()
            sessionDir = dir
            root.listFiles()
                .filter { it.isDirectory }
                .sortedByDescending { it.name }
                .drop(KEEP_SESSIONS)
                .forEach { it.deleteRecursively() }
        }.onFailure {
            captureError = it.message ?: it::class.simpleName ?: "error"
        }
    }

    private fun installSinkLocked() {
        val previous = Logs.sink
        Logs.sink = Logs.Sink { tag, warning, message, error ->
            previous.write(tag, warning, message, error)
            appendLogLine(tag, warning, message, error)
        }
    }

    private fun appendLogLine(tag: String, warning: Boolean, message: String, error: Throwable?) {
        val dir = sessionDir ?: return
        val level = if (warning) "W" else "I"
        val line = buildString {
            append(formatLogTime()).append(' ').append(level).append('/').append(tag).append(": ").append(message)
            if (error != null) {
                append('\n').append(error.stackTraceToString().trimEnd())
            }
            append('\n')
        }
        synchronized(lock) {
            runCatching {
                val logFile = dir / "app.log"
                if (logFile.isFile && logFile.length >= ROTATE_BYTES) {
                    rotateLocked(dir)
                }
                FileSystem.SYSTEM.appendingSink(logFile).buffer().use { it.writeUtf8(line) }
            }
        }
    }

    private fun rotateLocked(dir: Path) {
        (dir / "app.log.$ROTATE_FILES").delete()
        for (i in (ROTATE_FILES - 1) downTo 1) {
            val src = dir / "app.log.$i"
            if (src.isFile) runCatching { src.moveTo(dir / "app.log.${i + 1}") }
        }
        val cur = dir / "app.log"
        if (cur.isFile) runCatching { cur.moveTo(dir / "app.log.1") }
    }

    /** Session log directories, newest first. */
    fun sessions(filesDir: Path = appFilesDir()): List<Path> =
        logsDir(filesDir).listFiles().filter { it.isDirectory }.sortedByDescending { it.name }

    /** Records a newly opened ROM so the report's Game section and header metadata know what's running. */
    fun gameStarted(romPath: String, romCode: String?, nds: Boolean) {
        val path = romPath.toPath()
        val platform = when {
            nds -> "NDS"
            romPath.endsWith(".gbc", ignoreCase = true) -> "GBC"
            romPath.endsWith(".gb", ignoreCase = true) -> "GB"
            else -> "GBA"
        }
        val rows = listOf(
            "name" to iosRomTitle(romPath),
            "file" to path.name,
            "platform" to platform,
            "code" to romCode.orEmpty(),
            "size" to path.length.toString(),
        )
        game = rows
        Logs.i("game: " + rows.joinToString(" | ") { (k, v) -> "$k=$v" }, tag = TAG)
        IosCrashReports.gameStarted(rows)
    }

    fun gameIdentified(kind: String, how: String?) {
        val value = if (how.isNullOrEmpty()) kind else "$kind ($how)"
        Logs.i("game identified: $value", tag = TAG)
        game = game.filterNot { it.first == "read as" } + ("read as" to value)
        IosCrashReports.gameIdentified(value)
    }

    /** Keeps the latest watchdog lines for the report's Watchdog section. */
    fun pictureProblem(dump: String) = synchronized(lock) {
        problems.addLast("${formatClock()} $dump")
        while (problems.size > MAX_PROBLEMS) problems.removeFirst()
    }

    fun problems(): List<String> = synchronized(lock) { problems.toList() }

    /** Device summary rows for the report header. */
    fun deviceRows(): List<Pair<String, String>> {
        val rows = mutableListOf<Pair<String, String>>()
        val dev = UIDevice.currentDevice
        val machine = hardwareMachine()
        rows += "model" to if (machine.isNotEmpty()) "${dev.model} ($machine)" else dev.model
        rows += "os" to "${dev.systemName} ${dev.systemVersion}"
        val proc = NSProcessInfo.processInfo
        rows += "os build" to proc.operatingSystemVersionString
        val memGb = (proc.physicalMemory.toDouble() / 1e9 * 10.0).roundToInt() / 10.0
        rows += "memory" to "$memGb GB"
        rows += "cpus" to proc.processorCount.toString()
        runCatching {
            val screen = UIScreen.mainScreen
            val scale = screen.scale
            val hz = screen.maximumFramesPerSecond
            val nativeBounds = screen.nativeBounds
            val w = nativeBounds.useContents { size.width.roundToInt() }
            val h = nativeBounds.useContents { size.height.roundToInt() }
            rows += "display" to "${w}x${h} @${scale}x, max $hz Hz"
        }
        runCatching {
            val pads = GCController.controllers().filterIsInstance<GCController>()
            val desc = pads.joinToString(", ") { c ->
                listOfNotNull(c.vendorName, c.productCategory).filter { it.isNotBlank() }.distinct().joinToString(" ")
            }
            rows += "controllers" to desc.ifEmpty { "none" }
        }
        rows += "log capture" to (captureError?.let { "off ($it)" } ?: "on")
        return rows
    }

    /** Exportable user settings: the app's own NSUserDefaults domain only (Android reads only its own prefs file), never
     * dictionaryRepresentation(), which also carries the system's global keys (languages, keyboards, locale), clipped
     * and sorted by key. */
    fun settingsRows(defaults: NSUserDefaults = NSUserDefaults.standardUserDefaults): List<Pair<String, String>> {
        val all = LinkedHashMap<String, Any?>()
        val domain = NSBundle.mainBundle.bundleIdentifier?.let { defaults.persistentDomainForName(it) }.orEmpty()
        for ((k, v) in domain) {
            if (k is String) all[k] = v
        }
        return BugReportSettings.rows(all, SettingsBackup::exportable)
    }

    private fun hardwareMachine(): String = runCatching {
        memScoped {
            val info = alloc<utsname>()
            if (uname(info.ptr) == 0) info.machine.toKString() else ""
        }
    }.getOrDefault("")
}
