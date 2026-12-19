package com.pokedaisy.app

import com.pokedaisy.app.diag.BugReportHost
import com.pokedaisy.app.diag.BugReportOutcome
import com.pokedaisy.app.diag.BugReportPastRow
import com.pokedaisy.app.diag.BugKind
import com.pokedaisy.app.diag.BugReportContent

// Desktop stand-in for the app's AndroidBugReportHost.kt (no logcat, network or PixelCopy here): an invented report to
// preview, SEND answers with a made-up code, one past report in YOUR REPORTS.
class AndroidBugReportHost(
    @Suppress("UNUSED_PARAMETER") activity: Any,
    override val canType: Boolean,
) : BugReportHost {
    override val canScreenshot: Boolean get() = !canType
    override val canShare: Boolean get() = canType

    override fun preview(kind: BugKind, note: String, done: (String) -> Unit) = done(
        BugReportContent(
            app = "1.7.0", build = 170, platform = "android", createdAt = "2026-11-29 12:00:00 +0200", kind = kind, note = note,
            device = listOf("model" to "AYN Thor (thor)", "android" to "13 (API 33)", "display 0" to "Built-in Screen: now 120.00 Hz"),
            game = listOf("name" to "Invented Adventure", "file" to "Invented Adventure.nds", "platform" to "NDS"),
            settings = listOf("ds_layout" to "0", "ds_resolution" to "1", "game_aspect" to "2"),
            logs = listOf("logs/2026-11-29_11-50-00/app.log"),
        ).text(),
    )

    override fun send(kind: BugKind, note: String, screenshots: Boolean, done: (BugReportOutcome) -> Unit) =
        done(BugReportOutcome.Sent("PD-7KQ3MX"))

    override fun share(kind: BugKind, note: String, screenshots: Boolean, done: (String?) -> Unit) = done(null)
    override fun copy(code: String) {}
    override fun history(): List<BugReportPastRow> =
        listOf(BugReportPastRow("PD-4HN8WT", "11/28/26, 9:14 PM", BugKind.SOUND, "Invented Adventure"))
    override fun queued(): Int = 0
}
