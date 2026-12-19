@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.pokedaisy.app.ios

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pokedaisy.app.Prefs
import com.pokedaisy.app.companion.CrashAsk
import platform.Foundation.NSDate
import platform.Foundation.NSFileCreationDate
import platform.Foundation.NSFileManager
import platform.Foundation.timeIntervalSince1970

/**
 * What sends iOS's crash reports: Firebase Crashlytics, in Swift (iosApp's FirebaseCrashReporter), only in a build
 * made with the project's GoogleService-Info.plist (iosApp/README.md's "Crash reports").
 */
interface IosCrashReporter {
    /** On: starts Firebase if it hasn't been. Off: stops it and drops what wasn't sent; never starts it. */
    fun setEnabled(on: Boolean)
    fun setValue(value: String, key: String)
    fun note(text: String)
}

/**
 * CRASH REPORTS on iOS, as Android's CrashReports: **opt-in**, off until the player turns it on (Settings > CRASH
 * REPORTS, or the Library's one-time ask). Until then Firebase isn't even started. A build without the project's
 * Firebase file has no reporter: no row, no ask, and every call here does nothing.
 */
internal object IosCrashReports {
    private var reporter: IosCrashReporter? = null

    /** Whether this build can send reports at all. */
    val available: Boolean get() = reporter != null

    /** The player's choice, for the Settings row (Compose state). */
    var on by mutableStateOf(false)
        private set

    /** Swift's reporter, as the app starts and before anything else does, so a crash in the start is caught too. */
    fun install(reporter: IosCrashReporter, prefs: Prefs = iosPreferences) {
        this.reporter = reporter
        on = prefs.crashReportsEnabled
        if (on) start(reporter)
    }

    /** The player's answer, from the ask or Settings: saved, then put in force. */
    fun setEnabled(prefs: Prefs, enabled: Boolean) {
        prefs.crashReportsEnabled = enabled
        on = enabled
        val r = reporter ?: return
        if (enabled) start(r) else r.setEnabled(false)
    }

    private fun start(r: IosCrashReporter) {
        r.setEnabled(true)
        r.setValue(IosDiagnostics.appVersion, "version")
    }

    /** Whether the Library asks now ([CrashAsk]). */
    fun askDue(prefs: Prefs, installedAt: Long = installedAt(), now: Long = IosDiagnostics.nowMillis()): Boolean =
        available && CrashAsk.due(prefs, installedAt, now)

    /** What a report says about the game: [rows] are [IosDiagnostics.gameStarted]'s, under Android's key names. */
    fun gameStarted(rows: List<Pair<String, String>>) {
        val r = reporter?.takeIf { on } ?: return
        for ((name, key) in KEYS) r.setValue(rows.firstOrNull { it.first == name }?.second.orEmpty(), key)
        r.setValue("", "game_identified")
        r.note("game started: " + rows.joinToString(" | ") { (k, v) -> "$k=$v" })
    }

    /** What the companion read the running game as. */
    fun gameIdentified(value: String) {
        val r = reporter?.takeIf { on } ?: return
        r.setValue(value, "game_identified")
        r.note("game identified: $value")
    }

    private val KEYS = listOf("name" to "game", "file" to "rom_file", "platform" to "platform",
        "code" to "game_code", "size" to "rom_size")

    /** The app's own folder is made when it's installed, and stays through updates and re-signing. */
    private fun installedAt(): Long {
        val made = NSFileManager.defaultManager.attributesOfItemAtPath(appFilesDir().toString(), null)
            ?.get(NSFileCreationDate) as? NSDate
        return made?.let { (it.timeIntervalSince1970 * 1000.0).toLong() } ?: IosDiagnostics.nowMillis()
    }
}
