package com.pokedaisy.app

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.SharedPreferences
import android.hardware.display.DisplayManager
import android.os.Build
import android.util.Log
import com.pokedaisy.app.diag.BugReportLogs
import com.pokedaisy.app.diag.BugReportSettings
import com.pokedaisy.app.diag.LogRedactor
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What bug reports read (docs/plans/bug-reports.md, SEND A BUG REPORT): the app's whole log kept on the device, and
 * what the report says about the device, the game and the settings.
 *
 * The log is Android's own for this process: `logcat --pid` writes it into `files/logs/<session>/app.log` (rotated by
 * logcat itself, a few MB a session, the newest [KEEP_SESSIONS] sessions kept). That takes every line the app writes -
 * Kotlin's, the native code's, melonDS's, mGBA's, a crash's stack - with nothing in the app to route. Lines are redacted
 * when a report is made ([BugReportZip]), never stored on a server unredacted. Logs never leave the device unless the
 * player sends or shares a report.
 *
 * On top of the app's usual lines this writes, under the tag `pokedaisy/diag`: the session's header (device, displays,
 * GPU), each game's start (its file, CRC, SHA-1, how it was opened, the settings at that moment), every change of a
 * setting, and the `!!` lines of the watchdogs ([com.pokedaisy.app.diag.PictureWatch]).
 *
 * Some firmware keeps only errors in Android's log for every app (the Retroid Pocket Duo's: its reports came with no line
 * of ours at all). Where the system won't keep a line of [note]'s, it goes into the session's `diag.log` instead
 * ([DIAG_LOG], read with app.log by [com.pokedaisy.app.diag.BugReportLogs]).
 *
 * logcat's file ends a few KB early when the app is closed or killed: the next start reads those lines back ([recoverTail]).
 */
object Diagnostics {
    const val TAG = "pokedaisy/diag"
    /** Sessions (process starts) whose logs are kept. */
    const val KEEP_SESSIONS = 6
    /** logcat's rotation: files of this many KB, this many old ones kept beside app.log. */
    private const val ROTATE_KB = 1024
    private const val ROTATE_FILES = 3
    /** The session's own copy of [note]'s lines Android drops ([dropsInfo]). */
    const val DIAG_LOG = com.pokedaisy.app.diag.BugReportLogs.DIAG_LOG
    /** [DIAG_LOG] stops growing here (the frames line comes every few seconds). */
    private const val DIAG_LOG_MAX = 2L * 1024 * 1024

    /** The session's process id, for the next one to find its last lines by ([recoverTail]). */
    private const val PID_FILE = "pid"
    /** The newest lines of the system's log looked at for them, and how much of app.log's end they're matched to. */
    private const val TAIL_LINES = 6000
    private const val TAIL_READ = 16L * 1024

    @Volatile private var started = false
    @Volatile private var capture: Process? = null
    @Volatile var captureError: String? = null
        private set
    @Volatile var sessionDir: File? = null
        private set

    /** The running game, as the report says it (null: none opened in this process). */
    @Volatile var game: List<Pair<String, String>> = emptyList()
        private set
    /** The watchdogs' latest lines, newest last (a few). */
    private val problems = ArrayDeque<String>()
    private var glLogged: String? = null
    // A strong reference: SharedPreferences holds its listeners weakly.
    private var prefsListener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    fun logsDir(context: Context): File = File(context.filesDir, "logs")

    fun redactor(context: Context): LogRedactor =
        LogRedactor.android(context.filesDir.absolutePath, context.getExternalFilesDir(null)?.absolutePath)

    /** Process start ([PokeDaisyApp]): the log's capture, its header and the settings' change lines. */
    fun start(context: Context) {
        if (started) return
        started = true
        val app = context.applicationContext
        startCapture(app)
        note(Log.INFO, TAG, "session: PokeDaisy ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}${if (BuildConfig.DEBUG) ", debug" else ""})")
        for ((k, v) in deviceRows(app)) note(Log.INFO, TAG, "device: $k = $v")
        watchSettings(app)
    }

    /** Streams this process's log into a new session folder; old sessions past [KEEP_SESSIONS] go. */
    private fun startCapture(context: Context) {
        runCatching {
            val root = logsDir(context).apply { mkdirs() }
            val name = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
            val before = sessions(context).firstOrNull { it.name != name }
            val dir = File(root, name).apply { mkdirs() }
            sessionDir = dir
            runCatching { File(dir, PID_FILE).writeText(android.os.Process.myPid().toString()) }
            before?.let { recoverTail(it) }
            root.listFiles { f -> f.isDirectory }?.sortedByDescending { it.name }?.drop(KEEP_SESSIONS)?.forEach { it.deleteRecursively() }
            capture = ProcessBuilder(
                "logcat", "-v", "threadtime", "--pid=${android.os.Process.myPid()}",
                "-f", File(dir, "app.log").absolutePath, "-r", ROTATE_KB.toString(), "-n", ROTATE_FILES.toString(),
            ).redirectErrorStream(true).start()
        }.onFailure {
            captureError = it.message ?: it.javaClass.simpleName
            Log.w(TAG, "log capture off: $captureError")
        }
    }

    /**
     * The last lines of the session before ([dir]), which its logcat hadn't written yet when the app was closed or crashed
     * (it writes a few KB at a time: the seconds before a freeze were missing from every other report): Android's own log
     * still has them, by that process's id, so they go into its [BugReportLogs.TAIL_LOG]. Off the UI thread.
     */
    private fun recoverTail(dir: File) {
        val pid = runCatching { File(dir, PID_FILE).readText().trim().toInt() }.getOrNull() ?: return
        val out = File(dir, BugReportLogs.TAIL_LOG)
        if (pid == android.os.Process.myPid() || out.exists()) return
        kotlin.concurrent.thread(name = "log tail", priority = Thread.MIN_PRIORITY) {
            runCatching {
                val p = ProcessBuilder("logcat", "-d", "-v", "threadtime", "--pid=$pid").redirectErrorStream(true).start()
                val dump = p.inputStream.bufferedReader().useLines { lines ->
                    ArrayDeque<String>().also { keep -> for (l in lines) { keep.addLast(l); if (keep.size > TAIL_LINES) keep.removeFirst() } }
                }
                p.waitFor()
                val log = File(dir, "app.log")
                val kept = if (!log.exists()) emptyList() else java.io.RandomAccessFile(log, "r").use { f ->
                    f.seek(maxOf(0L, f.length() - TAIL_READ))
                    ByteArray((f.length() - f.filePointer).toInt()).also(f::readFully).decodeToString().lines().filter { it.isNotEmpty() }
                }
                val tail = BugReportLogs.missingTail(kept, dump)
                if (tail.isNotEmpty()) out.writeText(tail.joinToString("\n", postfix = "\n"))
            }.onFailure { Log.w(TAG, "the last session's last lines: ${it.message}") }
        }
    }

    /** Android keeps no info lines for this app (the firmware's log level): [note] writes them to [DIAG_LOG] then. */
    val dropsInfo: Boolean get() = !runCatching { Log.isLoggable(TAG, Log.INFO) }.getOrDefault(true)

    private val diagLock = Any()
    private val diagStamp = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)

    /**
     * A diagnostic line: into Android's log as usual and, when the system won't keep it there ([Log.isLoggable]: some
     * firmware keeps only errors), into the session's [DIAG_LOG] in logcat's threadtime shape, so a report still has it.
     */
    fun note(priority: Int, tag: String, line: String) {
        Log.println(priority, tag, line)
        if (runCatching { Log.isLoggable(tag, priority) }.getOrDefault(true)) return
        val dir = sessionDir ?: return
        val level = when (priority) { Log.VERBOSE -> 'V'; Log.DEBUG -> 'D'; Log.INFO -> 'I'; Log.WARN -> 'W'; Log.ERROR -> 'E'; else -> 'F' }
        synchronized(diagLock) {
            runCatching {
                val f = File(dir, DIAG_LOG)
                if (f.length() > DIAG_LOG_MAX) return
                val text = "%s %5d %5d %c %s: %s\n".format(Locale.US, diagStamp.format(Date()), android.os.Process.myPid(),
                    android.os.Process.myTid(), level, tag, line)
                f.appendText(text)
            }
        }
    }

    /** The session folders, newest first. */
    fun sessions(context: Context): List<File> =
        logsDir(context).listFiles { f -> f.isDirectory }?.sortedByDescending { it.name }.orEmpty()

    /** EmulatorView's GL thread, each new context: which GPU and driver draw the game (once per distinct one). */
    fun glContext(renderer: String?, version: String?, glsl: String?) {
        val line = "gl: $renderer | $version | GLSL $glsl"
        if (line == glLogged) return
        glLogged = line
        note(Log.INFO, TAG, line)
    }

    /** A game opened ([PokeDaisyActivity.loadRom]): its file and the settings it starts with; its SHA-1 follows. */
    fun gameStarted(context: Context, rom: File, romData: File, crc: String, launchedFrom: String) {
        val platform = when {
            RomIdentity.isNds(romData) -> "NDS"
            RomIdentity.isGameBoy(romData) -> if (RomIdentity.isGameBoyColor(romData)) "GBC" else "GB"
            else -> "GBA"
        }
        val code = when (platform) {
            "NDS" -> RomIdentity.ndsGameCode(romData)
            "GBA" -> RomIdentity.gameCode(romData)
            else -> null
        }
        val rows = listOf(
            "name" to GameTitles.defaultLabel(context, rom),
            "file" to rom.name,
            "platform" to platform,
            "code" to code.orEmpty(),
            "size" to romData.length().toString(),
            "crc32" to crc,
            "opened from" to launchedFrom,
        )
        game = rows
        note(Log.INFO, TAG, "game: " + rows.joinToString(" | ") { (k, v) -> "$k=$v" })
        val app = context.applicationContext
        Thread({
            for ((k, v) in settingsRows(app)) note(Log.INFO, TAG, "setting at start: $k = $v")
            val sha1 = RomIdentity.sha1(romData) ?: return@Thread
            val title = GameTitles.BY_SHA1[sha1]
            note(Log.INFO, TAG, "game sha1: $sha1${title?.let { " ($it)" } ?: ""}")
            if (game === rows) game = rows + listOfNotNull("sha1" to sha1, title?.let { "known as" to it })
        }, "pokedaisy-diag-game").apply { isDaemon = true; start() }
    }

    /** What the companion read the game as (CrashReports' hook). */
    fun gameIdentified(kind: String, how: String?) {
        note(Log.INFO, TAG, "game identified: $kind${if (how.isNullOrEmpty()) "" else " ($how)"}")
        game = game.filterNot { it.first == "read as" } + ("read as" to if (how.isNullOrEmpty()) kind else "$kind ($how)")
    }

    /** A watchdog's line ([com.pokedaisy.app.diag.PictureWatch]), already logged: kept for the report's top. */
    fun pictureProblem(dump: String) = synchronized(problems) {
        problems.addLast(SimpleDateFormat("HH:mm:ss", Locale.US).format(Date()) + " " + dump)
        while (problems.size > 5) problems.removeFirst()
    }

    fun problems(): List<String> = synchronized(problems) { problems.toList() }

    /** The device, as the report's header says it. */
    fun deviceRows(context: Context): List<Pair<String, String>> {
        val rows = mutableListOf<Pair<String, String>>()
        rows += "model" to "${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})"
        rows += "android" to "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.DISPLAY}"
        if (Build.VERSION.SDK_INT >= 31) rows += "soc" to "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}"
        rows += "hardware" to Build.HARDWARE
        rows += "abis" to Build.SUPPORTED_ABIS.joinToString(", ")
        runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mem = ActivityManager.MemoryInfo().also(am::getMemoryInfo)
            rows += "memory" to "%.1f GB, %.1f GB free%s".format(mem.totalMem / 1e9, mem.availMem / 1e9, if (am.isLowRamDevice) ", low-RAM device" else "")
            rows += "gles" to "0x%X".format(am.deviceConfigurationInfo.reqGlEsVersion) + " (es3 ${GlCaps.gles3(context)}, es3.2 ${GlCaps.gles32(context)})"
        }
        glLogged?.let { rows += "gpu" to it.removePrefix("gl: ") }
        runCatching {
            val dm = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
            for (d in dm.displays) {
                val modes = d.supportedModes.map { "%dx%d@%.0f".format(it.physicalWidth, it.physicalHeight, it.refreshRate) }.distinct()
                rows += "display ${d.displayId}" to "${d.name}: now %.2f Hz, modes %s, flags 0x%X".format(d.refreshRate, modes.joinToString(" "), d.flags)
            }
        }
        runCatching {
            val pads = android.view.InputDevice.getDeviceIds().toList().mapNotNull { id -> android.view.InputDevice.getDevice(id) }
                .filter { d -> !d.isVirtual && (d.sources and (android.view.InputDevice.SOURCE_GAMEPAD or android.view.InputDevice.SOURCE_JOYSTICK)) != 0 }
            rows.add("controllers" to pads.joinToString(", ") { d -> "${d.name} (${d.vendorId}:${d.productId})" }.ifEmpty { "none" })
        }
        runCatching {
            @Suppress("DEPRECATION")
            val installer = context.packageManager.getInstallerPackageName(context.packageName)
            rows += "installed by" to (installer ?: "file")
        }
        rows += "log capture" to (captureError?.let { "off ($it)" } ?: "on") +
            if (dropsInfo) " (the system keeps only errors: the app's own lines in $DIAG_LOG)" else ""
        return rows
    }

    /**
     * The settings that change what the app does: every preference a settings file would keep ([SettingsBackup.exportable]:
     * no sign-ins, keys or this device's own counters), values clipped, sorted by name.
     */
    fun settingsRows(context: Context): List<Pair<String, String>> =
        BugReportSettings.rows(prefs(context).all, SettingsBackup::exportable)

    /** Android's record of how the last runs of the app ended (crashes, ANRs, the system ending it), newest first. */
    fun exits(context: Context, max: Int = 5): String {
        if (Build.VERSION.SDK_INT < 30) return "(Android 11 and newer)"
        return runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
            am.getHistoricalProcessExitReasons(context.packageName, 0, max).joinToString("\n") { e ->
                val head = "${fmt.format(Date(e.timestamp))} ${reason(e.reason)} (status ${e.status}, importance ${e.importance}) ${e.description.orEmpty()}"
                if (e.reason == ApplicationExitInfo.REASON_ANR) {
                    // The threads come after a hundred lines of memory statistics: only the ones that say something.
                    val threads = runCatching {
                        e.traceInputStream?.bufferedReader()?.useLines(com.pokedaisy.app.diag.AnrRecord::summary)
                    }.getOrNull()
                    if (threads == null) head else "$head\n$threads"
                } else if (e.reason == ApplicationExitInfo.REASON_CRASH) {
                    val trace = runCatching { e.traceInputStream?.bufferedReader()?.useLines { it.take(80).joinToString("\n") } }.getOrNull()
                    if (trace.isNullOrBlank()) head else "$head\n$trace"
                } else if (e.reason == ApplicationExitInfo.REASON_CRASH_NATIVE && Build.VERSION.SDK_INT >= 31) {
                    // Android 12+ keeps a native crash's record: where it was (nothing of the app's memory).
                    val stack = runCatching {
                        e.traceInputStream?.use { it.readBytes() }?.let(com.pokedaisy.app.diag.NativeCrashRecord::summary)
                    }.getOrNull()
                    if (stack == null) head else "$head\n$stack"
                } else head
            }.ifEmpty { "(none recorded)" }
        }.getOrElse { "(can't read: ${it.message})" }
    }

    private fun reason(r: Int): String = when (r) {
        ApplicationExitInfo.REASON_ANR -> "ANR"
        ApplicationExitInfo.REASON_CRASH -> "CRASH"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "NATIVE CRASH"
        ApplicationExitInfo.REASON_EXIT_SELF -> "EXIT"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW MEMORY"
        ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "USER CLOSED"
        ApplicationExitInfo.REASON_USER_STOPPED -> "FORCE STOPPED"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "PERMISSION CHANGE"
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "DEPENDENCY DIED"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE RESOURCES"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "INIT FAILURE"
        ApplicationExitInfo.REASON_OTHER -> "OTHER"
        else -> "reason $r"
    }

    /** Every settings change, a line each (a key at most every few seconds: sliders write as they move). */
    private fun watchSettings(context: Context) {
        val last = HashMap<String, Long>()
        val l = SharedPreferences.OnSharedPreferenceChangeListener { p, key ->
            if (key == null || !SettingsBackup.exportable(key) || !BugReportSettings.logsChange(key)) return@OnSharedPreferenceChangeListener
            val now = System.currentTimeMillis()
            if (now - (last[key] ?: 0L) < 3_000L) return@OnSharedPreferenceChangeListener
            last[key] = now
            note(Log.INFO, TAG, "setting: $key = ${BugReportSettings.clip(p.all[key])}")
        }
        prefsListener = l
        prefs(context).registerOnSharedPreferenceChangeListener(l)
    }

    private fun prefs(context: Context) = context.getSharedPreferences("pokedaisy", Context.MODE_PRIVATE)
}
