package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.diag.BugKind
import com.pokedaisy.app.diag.BugReport
import com.pokedaisy.app.diag.BugReportHost
import com.pokedaisy.app.diag.BugReportOutcome

/** The page's state, held by the screen that shows it (kept across a pick-list or the preview). */
class BugReportUi {
    var kind by mutableStateOf(BugKind.PICTURE)
    var note by mutableStateOf("")
    var screenshots by mutableStateOf(false)
    var busy by mutableStateOf(false)
    var preview by mutableStateOf<String?>(null)
    var outcome by mutableStateOf<BugReportOutcome?>(null)
    var message by mutableStateOf<String?>(null)
    /** Bumped when something the host keeps changed (a report sent): re-read its history. */
    var revision by mutableStateOf(0)
}

/**
 * The page: what went wrong (a button each), a few words where there's a keyboard, pictures of the game's screens when
 * one is open, WHAT'S SENT (the report's text, before anything goes), SEND (a code to paste in Discord or the feedback
 * form) and SHARE (the zip to any app). Then the codes of the reports sent from here.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BugReportPage(host: BugReportHost, ui: BugReportUi, m: GbaTextMetrics, small: GbaTextMetrics) {
    val preview = ui.preview
    if (preview != null) {
        BugReportPreview(preview, m, small) { ui.preview = null }
        return
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        OptionListWindow(m, Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = m.u * 4)) {
                when (val done = ui.outcome) {
                    is BugReportOutcome.Sent -> SentCode(done.code, host, ui, m, small)
                    BugReportOutcome.Queued -> Note(tr("No connection right now. The report is kept and goes out the next time the app starts. Its code shows here then."), small)
                    else -> Unit
                }
                if (ui.outcome !is BugReportOutcome.Sent) Form(host, ui, m, small)
                ui.message?.let {
                    GbaText(it, OptionColors.value, OptionColors.valueShadow, small, maxLines = Int.MAX_VALUE,
                        modifier = Modifier.padding(bottom = m.u * 4))
                }
            }
        }
        History(host, ui, m, small)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Form(host: BugReportHost, ui: BugReportUi, m: GbaTextMetrics, small: GbaTextMetrics) {
    GbaText(
        tr("Something went wrong? Send us what the app noted while you played, and we can look into it."),
        OptionColors.label, OptionColors.labelShadow, small, maxLines = Int.MAX_VALUE,
        modifier = Modifier.padding(top = m.u * 2),
    )
    Label(tk("WHAT WENT WRONG?"), small)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(m.u * 3), verticalArrangement = Arrangement.spacedBy(m.u * 3)) {
        for (k in BugKind.entries) {
            OptionButton(k.label, small, emphasis = k == ui.kind, enabled = !ui.busy, onClick = { ui.kind = k })
        }
    }
    if (host.canType) {
        Label(tk("IN YOUR WORDS"), small)
        OptionTextField(
            ui.note, { ui.note = it.take(BugReport.MAX_NOTE_CHARS) }, small, minLines = 3,
            placeholder = tr("What happened, and what you did just before (optional)"),
        )
    }
    if (host.canScreenshot) {
        OptionLine(
            tk("PICTURES OF THE GAME"), if (ui.screenshots) tk("ON") else tk("OFF"), selected = false, m = small,
            subtitle = "Both screens as they are now", enabled = !ui.busy,
            modifier = Modifier.padding(top = m.u * 4),
        ) { ui.screenshots = !ui.screenshots }
    }
    Note(
        tr("The report holds this device's model, the app's settings and what it logged in your last few sessions. Never your saves, sign-ins or the games themselves. Sent reports are kept 90 days."),
        small,
    )
    FlowRow(
        Modifier.padding(vertical = m.u * 4),
        horizontalArrangement = Arrangement.spacedBy(m.u * 4), verticalArrangement = Arrangement.spacedBy(m.u * 3),
    ) {
        OptionButton(tk("SEND"), small, emphasis = true, enabled = !ui.busy, onClick = {
            ui.busy = true
            ui.message = null
            host.send(ui.kind, ui.note, ui.screenshots && host.canScreenshot) { r ->
                ui.busy = false
                when (r) {
                    is BugReportOutcome.Failed -> ui.message = r.why
                    else -> ui.outcome = r
                }
                ui.revision++
            }
        })
        if (host.canShare) OptionButton(tk("SHARE FILE"), small, enabled = !ui.busy, onClick = {
            ui.busy = true
            ui.message = null
            host.share(ui.kind, ui.note, ui.screenshots && host.canScreenshot) { err ->
                ui.busy = false
                ui.message = err
            }
        })
        OptionButton(tk("WHAT'S SENT"), small, enabled = !ui.busy, onClick = {
            ui.busy = true
            host.preview(ui.kind, ui.note) { text -> ui.busy = false; ui.preview = text }
        })
    }
    if (ui.busy) Note(tr("Working on it..."), small)
}

@Composable
private fun SentCode(code: String, host: BugReportHost, ui: BugReportUi, m: GbaTextMetrics, small: GbaTextMetrics) {
    val big = rememberGbaTextMetrics(2.5f)
    GbaText(tr("Sent. Your report's code:"), OptionColors.label, OptionColors.labelShadow, small,
        maxLines = Int.MAX_VALUE, modifier = Modifier.padding(top = m.u * 4))
    GbaText(code, OptionColors.value, OptionColors.valueShadow, big, modifier = Modifier.padding(vertical = m.u * 4))
    // Copied as it arrives: the player pastes it next.
    LaunchedEffect(code) { host.copy(code) }
    GbaText(
        tr("It's copied. Paste it in your message on Discord or in the bug form at pokedaisy.com/feedback, with what happened."),
        OptionColors.label, OptionColors.labelShadow, small, maxLines = Int.MAX_VALUE,
    )
    Row(Modifier.padding(vertical = m.u * 4), horizontalArrangement = Arrangement.spacedBy(m.u * 4)) {
        OptionButton(tk("COPY"), small, onClick = { host.copy(code) })
        OptionButton(tk("NEW REPORT"), small, onClick = {
            ui.outcome = null
            ui.note = ""
            ui.message = null
        })
    }
}

@Composable
private fun History(host: BugReportHost, ui: BugReportUi, m: GbaTextMetrics, small: GbaTextMetrics) {
    @Suppress("UNUSED_EXPRESSION") ui.revision
    val past = host.history()
    val queued = host.queued()
    if (past.isEmpty() && queued == 0) return
    WindowGap(m)
    OptionListWindow(m, Modifier.fillMaxWidth().padding(top = m.u * 4)) {
        Column(Modifier.padding(horizontal = m.u * 4)) {
            Label(tk("YOUR REPORTS"), small)
            if (queued > 0) Note(tr("{0} waiting for a connection", queued), small)
            past.take(8).forEachIndexed { i, p ->
                OptionLine(p.code, p.at, selected = false, m = small, subtitle = listOf(tr(p.kind.label), p.game).filter { it.isNotBlank() }.joinToString(", "), stripe = i % 2 == 1) {
                    host.copy(p.code)
                    ui.message = tr("Copied {0}", p.code)
                }
            }
        }
    }
}

@Composable
private fun BugReportPreview(text: String, m: GbaTextMetrics, small: GbaTextMetrics, onClose: () -> Unit) {
    CompanionBackHandler(onBack = onClose)
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(bottom = m.u * 4)) { OptionButton(tk("BACK"), small, onClick = onClose) }
        OptionListWindow(m, Modifier.fillMaxWidth().weight(1f)) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                GbaText(
                    tr("This is the report as it goes, then the logs (their folder names hidden the same way)."),
                    OptionColors.muted, OptionColors.mutedShadow, small, maxLines = Int.MAX_VALUE,
                    modifier = Modifier.padding(bottom = m.u * 4),
                )
                // Monospace would be easier to scan, but the app's font keeps one look; a line each, wrapped.
                GbaText(text, OptionColors.label, OptionColors.labelShadow, small, maxLines = Int.MAX_VALUE)
            }
        }
    }
}

@Composable
private fun Label(text: String, small: GbaTextMetrics) =
    GbaText(tr(text), OptionColors.value, OptionColors.valueShadow, small, modifier = Modifier.padding(top = small.u * 6, bottom = small.u * 3))

@Composable
private fun Note(text: String, small: GbaTextMetrics) =
    GbaText(text, OptionColors.muted, OptionColors.mutedShadow, small, maxLines = Int.MAX_VALUE,
        modifier = Modifier.padding(top = small.u * 4))
