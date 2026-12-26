package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.pokedaisy.app.companion.NewFeatures
import com.pokedaisy.app.companion.data.save.Gen5SaveEditor
import com.pokedaisy.app.companion.data.save.Gen5SaveFile
import com.pokedaisy.app.companion.data.save.SaveEditRefused
import com.pokedaisy.app.companion.data.save.SaveMemoryLink
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A Black / White game of the library with a save, for Memory Link. [open] reads the save (off the UI thread), or throws
 * [SaveEditRefused] with why it can't be read; the save is only ever read.
 */
class LinkSource(val name: String, val open: () -> Gen5SaveFile)

/** The open save as one Memory Link writes to, or null. */
internal val PcBoxesState.linkable: Gen5SaveEditor? get() { revision; return (editor as? Gen5SaveEditor)?.takeIf { it.linkable } }

/** What a save picked for Memory Link brings, asked about; or why it can't be linked. */
private fun PcBoxesState.openLink(source: LinkSource, file: Result<Gen5SaveFile>) {
    val editor = linkable ?: return
    try {
        val from = SaveMemoryLink.Source.of(file.getOrThrow())
        val plan = editor.planLink(from)
        if (plan.nothingNew) { editing = null; notice = tr("Nothing new to link in that save") }
        else editing = PcBoxesState.Editing.Link(source.name, from, plan)
    } catch (e: Exception) {
        editing = null
        notice = (e as? SaveEditRefused)?.message ?: tr("Can't read that file")
    }
}

/**
 * JOURNEY's MEMORY LINK in a Black 2 / White 2 save ([SaveMemoryLink]): the MEMORY LIST, and a link with one of the library's
 * Black / White saves where the host can list them ([sources], read off the UI thread).
 */
@Composable
internal fun MemoryLinkWindow(state: PcBoxesState, m: GbaTextMetrics, small: GbaTextMetrics, sources: (() -> List<LinkSource>)?) {
    val link = state.linkable?.memoryLink
    val scope = rememberCoroutineScope()
    var looking by remember(state) { mutableStateOf(false) }
    OptionListWindow(m, Modifier.fillMaxWidth()) {
        Column {
            PanelHeader(tr("MEMORY LINK"), m)
            if (link == null) {
                JourneyNote(tr("This save's Memory Link data is damaged"), m, small)
                return@Column
            }
            if (sources != null) OptionLine(
                tk("LINK A SAVE"), null, selected = false, m, chevron = true, subtitle = if (looking) tr("Looking at your games' saves…") else tr("From Black or White"),
                labelBadge = NewFeatures.badge(NewFeatures.MEMORY_LINK),
            ) {
                if (looking) return@OptionLine
                looking = true
                scope.launch {
                    val found = withContext(Dispatchers.IO) { runCatching(sources).getOrDefault(emptyList()) }
                    looking = false
                    if (found.isEmpty()) state.notice = tr("No Black or White game with a save in your library")
                    else state.editing = PcBoxesState.Editing.LinkPick(found)
                }
            }
            link.memories.forEachIndexed { i, memory ->
                OptionLine(
                    memory.title, if (memory.open) tk("UNLOCKED") else "-", selected = false, m, labelWeight = 0.64f,
                    divider = i < link.memories.lastIndex, stripe = i % 2 == 0,
                ) { if (memory.open && memory.hint.isNotEmpty()) state.notice = memory.hint }
            }
            val names = link.linked.values.map { it.name }.filter { it.isNotBlank() }.distinct()
            if (names.isNotEmpty()) JourneyNote(tr("Linked with {0}", names.joinToString(" · ")), m, small)
        }
    }
}

/** LINK A SAVE's pick-list. */
@Composable
internal fun LinkPicker(state: PcBoxesState, e: PcBoxesState.Editing.LinkPick, m: GbaTextMetrics) {
    val scope = rememberCoroutineScope()
    var reading by remember(e) { mutableStateOf(false) }
    OptionSelector<LinkSource?>(
        tk("LINK A SAVE"), e.sources, null, { it?.name.orEmpty() }, m,
        onPick = { source ->
            if (source != null && !reading) {
                reading = true
                scope.launch {
                    val file = withContext(Dispatchers.IO) { runCatching(source.open) }
                    // Closed meanwhile: nothing to ask.
                    if (state.editing === e) state.openLink(source, file)
                }
            }
        },
        onDismiss = { state.editing = null },
        note = tr("The game's save is only read, never changed."),
    )
}

/** LINK A SAVE's question. */
@Composable
internal fun LinkConfirm(state: PcBoxesState, e: PcBoxesState.Editing.Link, m: GbaTextMetrics) {
    val opens = e.plan.opens.size
    val replaces = e.plan.replaces
    OptionConfirm(
        title = tk("LINK THIS SAVE?"),
        message = listOfNotNull(
            "${e.name} · ${e.plan.trainer.name}.",
            if (opens == 0) tr("It opens no new memory, but brings the link up to date.") else tr("Memories it opens: {0}.", opens),
            replaces?.let { tr("This game was linked with {0} before. This save takes over from it.", it.name) },
        ).joinToString(" "),
        confirmLabel = tk("LINK SAVES"), m = m, onDismiss = { state.editing = null },
        onConfirm = { state.edit(done = tr("Linked with {0}", e.plan.trainer.name)) { (this as Gen5SaveEditor).link(e.from) } },
    )
}
