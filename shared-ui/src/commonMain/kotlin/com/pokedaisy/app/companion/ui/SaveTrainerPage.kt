package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.pokedaisy.app.companion.data.save.Gen3Event
import com.pokedaisy.app.companion.data.save.Gen3SaveData
import com.pokedaisy.app.companion.data.save.TrainerBagEditor
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr

/**
 * The SAVE EDITOR's TRAINER page: the trainer (name, ID, play time, money, Gen 3's coins), the Pokédex (counts, and
 * marking it) and, in Gen 3, the event tickets the games' ports honour ([Gen3Event]), each given the way its distribution
 * gave it. On a DS save, its Wonder Cards ([GiftsWindow]).
 */
@Composable
internal fun TrainerPage(
    state: PcBoxesState, bag: TrainerBagEditor, m: GbaTextMetrics, small: GbaTextMetrics, modifier: Modifier,
    /** MISSING: what this Pokédex hasn't caught, and which other save has one. */
    onMissing: (() -> Unit)? = null,
    onAddCard: (() -> Unit)? = null,
) {
    val gifts = state.gifts
    val gen3 = state.gen3?.let { state.data3 }
    BoxWithConstraints(modifier) {
        val wide = maxWidth > maxHeight * 1.1f
        if (wide && maxWidth < m.u * NARROW_PAGE) {
            // A small screen (640x480): one list, as long as it is. Side by side, the last window had no room but for its header.
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(m.u * 4)) {
                TrainerWindow(state, bag, gen3, m, Modifier.fillMaxWidth(), scroll = false)
                DexWindow(state, bag, m, small, Modifier.fillMaxWidth(), onMissing)
                if (gen3 != null) EventsWindow(state, gen3, m, small, Modifier.fillMaxWidth(), scroll = false)
                if (gifts != null) GiftsWindow(state, gifts, m, small, Modifier.fillMaxWidth(), onAddCard, scroll = false)
            }
        } else if (wide) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(m.u * 4)) {
                // Without Gen 3's tickets beside it, the trainer's window is only as tall as its lines.
                TrainerWindow(state, bag, gen3, m, Modifier.weight(0.4f).let { if (gen3 != null) it.fillMaxHeight() else it })
                Column(Modifier.weight(0.6f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(m.u * 4)) {
                    DexWindow(state, bag, m, small, Modifier.fillMaxWidth(), onMissing)
                    if (gen3 != null) EventsWindow(state, gen3, m, small, Modifier.weight(1f).fillMaxWidth())
                    if (gifts != null) GiftsWindow(state, gifts, m, small, Modifier.weight(1f, fill = false).fillMaxWidth(), onAddCard)
                }
            }
        } else {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(m.u * 4)) {
                TrainerWindow(state, bag, gen3, m, Modifier.fillMaxWidth())
                DexWindow(state, bag, m, small, Modifier.fillMaxWidth(), onMissing)
                if (gen3 != null) EventsWindow(state, gen3, m, small, Modifier.weight(1f).fillMaxWidth())
                if (gifts != null) GiftsWindow(state, gifts, m, small, Modifier.weight(1f, fill = false).fillMaxWidth(), onAddCard)
            }
        }
    }
}

@Composable
private fun TrainerWindow(state: PcBoxesState, bag: TrainerBagEditor, gen3: Gen3SaveData?, m: GbaTextMetrics, modifier: Modifier, scroll: Boolean = true) {
    val data = state.data
    OptionListWindow(m, modifier) {
        Column {
            PanelHeader(tr("TRAINER"), m)
            // The header outside the scroll: it reaches over the window's top edge, which a scroll would cut off.
            Column(if (scroll) Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()) else Modifier) {
            OptionLine(tk("NAME"), data.trainerName, selected = false, m, labelWeight = 0.5f, divider = true) {}
            OptionLine(tk("ID No."), data.trainerIdText, selected = false, m, labelWeight = 0.5f, divider = true, stripe = true) {}
            // Every other row banded (TIME is there only on some games).
            var band = true
            bag.playTime?.let { band = false; OptionLine(tk("TIME"), it, selected = false, m, labelWeight = 0.5f, divider = true) {} }
            OptionLine(tk("MONEY"), "¥" + com.pokedaisy.app.companion.i18n.groupedNumber(bag.money.toLong()), selected = false, m, labelWeight = 0.5f, divider = gen3 != null, chevron = !state.editor.readOnly, stripe = !band) {
                if (!state.editor.readOnly) state.editing = PcBoxesState.Editing.Money
            }
            if (gen3 != null) OptionLine(tk("COINS"), com.pokedaisy.app.companion.i18n.groupedNumber(gen3.coins.toLong()), selected = false, m, labelWeight = 0.5f, chevron = true, stripe = band) {
                state.editing = PcBoxesState.Editing.Coins
            }
                    }
        }
    }
}

/** A button's share of its row, by its words' length: four alike cut the long ones off in some languages. */
private fun room(label: String) = tr(label).length + 3f

@Composable
private fun DexWindow(state: PcBoxesState, bag: TrainerBagEditor, m: GbaTextMetrics, small: GbaTextMetrics, modifier: Modifier, onMissing: (() -> Unit)?) {
    val c = bag.dex
    OptionListWindow(m, modifier) {
        Column {
            PanelHeader(tr("POKéDEX"), m)
            c.regionLabel?.let {
                OptionLine(tk(it), tr("{0} SEEN · {1} CAUGHT", c.regionalSeen, c.regionalCaught), selected = false, m, labelWeight = 0.3f, divider = true) {}
            }
            OptionLine(tk("NATIONAL"), tr("{0} SEEN · {1} CAUGHT", c.seen, c.caught), selected = false, m, labelWeight = 0.3f, stripe = c.regionLabel != null) {}
            if (!state.editor.readOnly) Row(Modifier.fillMaxWidth().padding(m.u * 3), horizontalArrangement = Arrangement.spacedBy(m.u * 3)) {
                for ((label, kind) in listOf(
                    tk("ADD MINE") to PcBoxesState.DexAction.REGISTER_OWNED,
                    tk("ALL SEEN") to PcBoxesState.DexAction.ALL_SEEN,
                    tk("ALL CAUGHT") to PcBoxesState.DexAction.ALL_CAUGHT,
                )) {
                    OptionButton(label, small, onClick = { state.editing = PcBoxesState.Editing.Dex(kind) }, modifier = Modifier.weight(room(label)), sidePadding = 2)
                }
                // What the dex lacks, and which of the other saves can send one.
                if (onMissing != null) OptionButton(tk("MISSING"), small, onClick = onMissing, emphasis = true, modifier = Modifier.weight(room(tk("MISSING"))), sidePadding = 2)
            }
        }
    }
}

@Composable
private fun EventsWindow(state: PcBoxesState, data: Gen3SaveData, m: GbaTextMetrics, small: GbaTextMetrics, modifier: Modifier, scroll: Boolean = true) {
    val events = Gen3Event.forFormat(data.format)
    OptionListWindow(m, modifier) {
        Column {
            PanelHeader(tr("EVENT TICKETS"), m)
            // The header outside the scroll: it reaches over the window's top edge, which a scroll would cut off.
            Column(if (scroll) Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()) else Modifier) {
            events.forEachIndexed { i, ev ->
                val st = state.gen3!!.eventState(ev)
                OptionLine(
                    bagItemLabel(ev.item),
                    when (st) { Gen3Event.State.AVAILABLE -> tk("GET"); Gen3Event.State.HAS -> tk("IN BAG"); Gen3Event.State.DONE -> tk("USED") },
                    selected = false, m, labelWeight = 0.62f, divider = i < events.lastIndex, chevron = st == Gen3Event.State.AVAILABLE,
                    enabled = st == Gen3Event.State.AVAILABLE, stripe = i % 2 == 1,
                ) { state.editing = PcBoxesState.Editing.Event(ev) }
            }
            events.firstOrNull()?.let {
                GbaText(it.note(data.format), OptionColors.muted, OptionColors.mutedShadow, small, maxLines = Int.MAX_VALUE,
                    modifier = Modifier.padding(horizontal = m.u * 4, vertical = m.u * 2))
            }
                    }
        }
    }
}
