package com.pokedaisy.app.companion

import com.pokedaisy.app.Prefs

/** When the Library asks, once, whether crash reports may be sent (Android's CrashReports, iOS's IosCrashReports). */
object CrashAsk {
    const val AFTER_OPENS = 3
    const val AFTER_MILLIS = 48L * 60 * 60 * 1000

    /** The rule: [AFTER_OPENS] opens and [AFTER_MILLIS] since the install. */
    fun due(opens: Int, installedAt: Long, now: Long): Boolean =
        opens >= AFTER_OPENS && now - installedAt >= AFTER_MILLIS

    /** The rule for [prefs]: never again once asked, never while reports are on. */
    fun due(prefs: Prefs, installedAt: Long, now: Long): Boolean =
        !prefs.crashReportsAsked && !prefs.crashReportsEnabled && due(prefs.appOpenCount, installedAt, now)
}
