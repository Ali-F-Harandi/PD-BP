package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import com.pokedaisy.app.companion.NewFeatures
import com.pokedaisy.app.companion.data.save.MonCheck
import com.pokedaisy.app.companion.data.save.MonRef
import com.pokedaisy.app.companion.data.save.SaveEditRefused
import com.pokedaisy.app.companion.data.save.SaveMon
import com.pokedaisy.app.companion.data.save.SetPaste
import com.pokedaisy.app.companion.data.save.SetPlan
import com.pokedaisy.app.companion.data.save.SetText
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Reads [text] as a set for the Pokémon at [at] and asks about it, or says in the notice why it can't go in. */
internal fun PcBoxesState.openSet(at: MonRef, text: String?) {
    notice = try {
        editing = PcBoxesState.Editing.Set(at, SetPaste.plan(editor, at, text.orEmpty()))
        null
    } catch (e: SaveEditRefused) {
        e.message
    }
}

/** The page's MORE: the Pokémon as text and a set pasted on it ([SetText], [SetPaste]), and CHECK ([MonCheck]). */
@Composable
internal fun MoreTab(state: PcBoxesState, mon: SaveMon, level: Int, at: MonRef, editable: Boolean, m: GbaTextMetrics, modifier: Modifier) {
    val clipboard = LocalClipboardManager.current
    OptionListWindow(m, modifier) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            var rows = 0
            @Composable
            fun row(label: String, subtitle: String, badge: String? = null, onClick: () -> Unit) = OptionLine(
                label, null, selected = false, m, divider = true, stripe = rows++ % 2 == 1, subtitle = subtitle, labelBadge = badge, onClick = onClick,
            )
            row(tr("COPY AS TEXT"), tr("The way Showdown writes a Pokémon"), NewFeatures.badge(NewFeatures.SET_TEXT)) {
                clipboard.setText(AnnotatedString(SetText.write(mon, level)))
                state.notice = tr("Copied")
            }
            if (at is MonRef.Party && state.data.partyCount > 1) row(tr("COPY THE PARTY"), tr("All of them, one after the other")) {
                clipboard.setText(AnnotatedString(state.data.partyMons.filter { editableMon(it.mon) }.joinToString("\n") { SetText.write(it.mon, it.level) }))
                state.notice = tr("Copied")
            }
            if (editable) row(tr("PASTE A SET"), tr("Only what this game allows goes in")) { state.openSet(at, clipboard.getText()?.text) }
            // Not on a save that's only shown: the app doesn't have that game's rules.
            if (!state.editor.readOnly) Column(Modifier.fillMaxWidth().padding(m.u * 4), verticalArrangement = Arrangement.spacedBy(m.u * 2)) {
                GbaText(tr("CHECK"), OptionColors.groupTitleText, OptionColors.groupTitleShadow, m)
                // Off the UI thread: the random numbers are 131072 tries.
                val result by produceState<MonCheck.Result?>(null, state.revision, at) {
                    value = withContext(Dispatchers.Default) { runCatching { MonCheck.check(state.editor, at) }.getOrNull() }
                }
                result?.let { CheckLines(it, m) }
            }
        }
    }
}

@Composable
private fun CheckLines(result: MonCheck.Result, m: GbaTextMetrics) {
    val head = when (result.worst) {
        MonCheck.State.OK -> tr("Nothing wrong in what's checked")
        MonCheck.State.ODD -> tr("Nothing impossible, but look at the lines marked ?")
        MonCheck.State.WRONG -> tr("This game never makes the lines marked !")
    }
    GbaText(head, OptionColors.value, OptionColors.valueShadow, m, maxLines = Int.MAX_VALUE)
    for (f in result.findings.sortedByDescending { it.state }) {
        val good = f.state == MonCheck.State.OK
        CheckLine(when (f.state) { MonCheck.State.OK -> "-"; MonCheck.State.ODD -> "?"; MonCheck.State.WRONG -> "!" }, f.text, strong = !good, muted = false, m)
    }
    if (result.notCovered.isEmpty()) return
    Spacer(Modifier.height(m.u * 2))
    GbaText(tr("NOT CHECKED"), OptionColors.groupTitleText, OptionColors.groupTitleShadow, m)
    for (t in result.notCovered) CheckLine("-", t, strong = false, muted = true, m)
}

@Composable
private fun CheckLine(mark: String, text: String, strong: Boolean, muted: Boolean, m: GbaTextMetrics) {
    val color = if (muted) OptionColors.muted else OptionColors.label
    val shadow = if (muted) OptionColors.mutedShadow else OptionColors.labelShadow
    Row(Modifier.fillMaxWidth()) {
        GbaText(mark, if (strong) OptionColors.value else color, if (strong) OptionColors.valueShadow else shadow, m, Modifier.width(m.u * 10))
        GbaText(text, color, shadow, m, Modifier.weight(1f), maxLines = Int.MAX_VALUE)
    }
}

/** PASTE A SET's question: what changes, what the game wouldn't allow and why. */
@Composable
internal fun SetConfirm(state: PcBoxesState, e: PcBoxesState.Editing.Set, m: GbaTextMetrics) {
    val p = e.plan
    fun lines(l: List<SetPlan.Line>) = l.joinToString("\n") { "${it.label}: ${it.text}" }
    val close = { state.editing = null }
    val none = p.changes.isEmpty()
    val message = listOfNotNull(
        if (none) tr("Nothing here would change.") else lines(p.changes),
        p.refused.takeIf { it.isNotEmpty() }?.let { tr("Left as it is:") + "\n" + lines(it) },
        p.notes.takeIf { it.isNotEmpty() }?.joinToString("\n"),
    ).joinToString("\n\n")
    OptionConfirm(
        title = tr("PASTE A SET"), message = message, confirmLabel = if (none) tk("OK") else tk("PASTE"), m = m, onDismiss = close,
        cancelLabel = if (none) null else tk("CANCEL"),
        onConfirm = { if (none) close() else state.edit(done = tr("The set is in. SAVE keeps it")) { SetPaste.apply(this, e.at, p.set) } },
    )
}
