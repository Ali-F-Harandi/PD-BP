package com.pokedaisy.app.diag

/**
 * SEND A BUG REPORT's platform side (Android: the app's BugReports / Diagnostics). Every call answers on the UI thread.
 */
interface BugReportHost {
    /** The player can type a few words here (the top screen; the companion's screen has no keyboard). */
    val canType: Boolean
    /** A game is open: pictures of its screens can go with the report. */
    val canScreenshot: Boolean
    /** SHARE (Android's share sheet) works here. */
    val canShare: Boolean

    /** What the report will say (report.txt without the logs' text), for WHAT'S SENT. */
    fun preview(kind: BugKind, note: String, done: (String) -> Unit)
    fun send(kind: BugKind, note: String, screenshots: Boolean, done: (BugReportOutcome) -> Unit)
    /** Makes the report and opens the share sheet; [done] gets an error's words, or null. */
    fun share(kind: BugKind, note: String, screenshots: Boolean, done: (String?) -> Unit)
    fun copy(code: String)
    /** Reports sent from here, newest first. */
    fun history(): List<BugReportPastRow>
    /** Reports waiting for the network. */
    fun queued(): Int
}

sealed interface BugReportOutcome {
    data class Sent(val code: String) : BugReportOutcome
    /** No network: kept and sent later. */
    data object Queued : BugReportOutcome
    data class Failed(val why: String) : BugReportOutcome
}

/** A report sent before: its code, when (already worded), what it was about and the game. */
data class BugReportPastRow(val code: String, val at: String, val kind: BugKind, val game: String)
