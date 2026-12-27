package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.companion.NewFeatures
import com.pokedaisy.app.companion.data.save.SaveGameData
import com.pokedaisy.app.companion.data.save.SaveJourney
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.i18n.trGuide

/**
 * The SAVE EDITOR's JOURNEY page ([SaveJourney]): the bosses beaten, the Pokémon met once (one that got away can be brought
 * back), the items picked up ([PickupsPage]), the Day Care, the ones roaming and the Hall of Fame; Black 2 / White 2's Memory Link ([MemoryLinkWindow]). A window is there only for what this game's save has.
 */
@Composable
internal fun JourneyPage(
    state: PcBoxesState, m: GbaTextMetrics, small: GbaTextMetrics, icons: MonIconLoader?, modifier: Modifier, linkSources: (() -> List<LinkSource>)? = null,
) {
    val journey = remember(state.editor, state.revision) { SaveJourney.read(state.editor) } ?: return
    val game = state.data.game
    BoxWithConstraints(modifier) {
        val bosses = journey.bosses
        if (maxWidth > maxHeight * 1.1f && maxWidth >= m.u * NARROW_PAGE && bosses != null) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(m.u * 4)) {
                BossesWindow(bosses, m, Modifier.weight(0.42f).fillMaxHeight(), scroll = true)
                Column(Modifier.weight(0.58f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(m.u * 4)) {
                    JourneyWindows(state, journey, game, m, small, icons, linkSources)
                }
            }
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(m.u * 4)) {
                JourneyWindows(state, journey, game, m, small, icons, linkSources)
                if (bosses != null) BossesWindow(bosses, m, Modifier.fillMaxWidth(), scroll = false)
            }
        }
    }
}

@Composable
private fun BossesWindow(bosses: List<SaveJourney.BossDone>, m: GbaTextMetrics, modifier: Modifier, scroll: Boolean) {
    OptionListWindow(m, modifier) {
        Column {
            PanelHeader("${tr("BOSSES")} ${bosses.count { it.done }}/${bosses.size}", m)
            Column(if (scroll) Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()) else Modifier) {
                bosses.forEachIndexed { i, b ->
                    OptionLine(
                        trGuide(b.title), if (b.done) tk("BEATEN") else "-", selected = false, m, labelWeight = 0.68f, divider = i < bosses.lastIndex,
                        stripe = i % 2 == 1, subtitle = trGuide(b.where),
                    ) {}
                }
            }
        }
    }
}

@Composable
private fun JourneyWindows(
    state: PcBoxesState, journey: SaveJourney, game: SaveGameData, m: GbaTextMetrics, small: GbaTextMetrics, icons: MonIconLoader?, linkSources: (() -> List<LinkSource>)?,
) {
    if (state.linkable != null) MemoryLinkWindow(state, m, small, linkSources)
    journey.pickups?.let { PickupsWindow(state, it, m) }
    journey.once?.let { OnceWindow(state, it, m, small) }
    journey.dayCares?.let { DayCareWindow(it, game, m, small) }
    journey.roaming?.let { RoamingWindow(it, game, m, small) }
    journey.fame?.let { FameWindow(state, it, m, small, icons) }
}

@Composable
internal fun JourneyNote(text: String, m: GbaTextMetrics, small: GbaTextMetrics) {
    GbaText(
        text, OptionColors.muted, OptionColors.mutedShadow, small, maxLines = Int.MAX_VALUE,
        modifier = Modifier.padding(horizontal = m.u * 4, vertical = m.u * 2),
    )
}

@Composable
private fun OnceWindow(state: PcBoxesState, once: List<SaveJourney.MetOnce>, m: GbaTextMetrics, small: GbaTextMetrics) {
    OptionListWindow(m, Modifier.fillMaxWidth()) {
        Column {
            PanelHeader(tr("MET ONCE"), m)
            once.forEachIndexed { i, met ->
                OptionLine(
                    met.name,
                    when (met.state) {
                        SaveJourney.Met.NOT_YET -> "-"
                        SaveJourney.Met.CAUGHT -> tk("CAUGHT")
                        SaveJourney.Met.FOUGHT -> if (met.canReturn) tk("BRING BACK") else tk("MET")
                        SaveJourney.Met.GONE -> if (met.canReturn) tk("BRING BACK") else tk("GOT AWAY")
                    },
                    selected = false, m, labelWeight = 0.58f, divider = i < once.lastIndex, stripe = i % 2 == 1, chevron = met.canReturn,
                ) { if (met.canReturn) state.editing = PcBoxesState.Editing.BringBack(met) }
            }
            if (once.any { it.state == SaveJourney.Met.GONE }) {
                JourneyNote(tr("One that got away is there again after your next win at the League. BRING BACK does it now."), m, small)
            }
        }
    }
}

@Composable
private fun DayCareWindow(places: List<SaveJourney.DayCare>, game: SaveGameData, m: GbaTextMetrics, small: GbaTextMetrics) {
    OptionListWindow(m, Modifier.fillMaxWidth()) {
        Column {
            PanelHeader(tr("DAY CARE"), m)
            if (places.all { it.mons.isEmpty() && !it.eggWaiting }) JourneyNote(tr("No Pokémon there."), m, small)
            else for (p in places) {
                if (p.mons.isEmpty() && !p.eggWaiting) continue
                p.mons.forEachIndexed { i, d ->
                    val species = game.speciesName(d.mon.species).orEmpty()
                    OptionLine(
                        d.mon.nickname?.takeIf { it.isNotBlank() } ?: species,
                        if (d.levelNow > d.level) "Lv${d.level} > Lv${d.levelNow}" else "Lv${d.level}",
                        selected = false, m, labelWeight = 0.58f, divider = i < p.mons.lastIndex || p.eggWaiting, stripe = i % 2 == 1,
                        subtitle = listOfNotNull(species, p.name).joinToString(" · "),
                    ) {}
                }
                if (p.eggWaiting) OptionLine(tr("An egg is waiting"), null, selected = false, m, stripe = p.mons.size % 2 == 1, subtitle = p.name) {}
            }
        }
    }
}

@Composable
private fun RoamingWindow(roaming: List<SaveJourney.Roaming>, game: SaveGameData, m: GbaTextMetrics, small: GbaTextMetrics) {
    OptionListWindow(m, Modifier.fillMaxWidth()) {
        Column {
            PanelHeader(tr("ROAMING"), m)
            if (roaming.isEmpty()) JourneyNote(tr("No Pokémon is roaming now."), m, small)
            roaming.forEachIndexed { i, r ->
                OptionLine(
                    game.speciesName(r.species).orEmpty(),
                    if (r.maxHp > 0) "Lv${r.level} · ${r.hp}/${r.maxHp}" else "Lv${r.level}",
                    selected = false, m, labelWeight = 0.5f, divider = i < roaming.lastIndex, stripe = i % 2 == 1,
                    subtitle = if (r.shiny) tr("SHINY") else null,
                ) {}
            }
        }
    }
}

/** A team a win, its six in slots; [FIRST] of them until MORE is tapped. */
@Composable
private fun FameWindow(state: PcBoxesState, fame: List<SaveJourney.FameTeam>, m: GbaTextMetrics, small: GbaTextMetrics, icons: MonIconLoader?) {
    var all by remember { mutableStateOf(false) }
    OptionListWindow(m, Modifier.fillMaxWidth()) {
        Column {
            PanelHeader(tr("HALL OF FAME"), m)
            if (fame.isEmpty()) JourneyNote(tr("No wins at the League in this save."), m, small)
            for (t in if (all) fame else fame.take(FIRST)) {
                val day = t.date?.let { (y, mo, d) -> "$y-${mo.toString().padStart(2, '0')}-${d.toString().padStart(2, '0')}" }
                JourneyNote(listOfNotNull(if (t.number > 0) tr("WIN {0}", t.number) else null, day).joinToString(" · ").ifEmpty { tr("WIN") }, m, small)
                val columns = if (icons != null) 6 else 3
                for (row in t.mons.chunked(columns)) Row(Modifier.fillMaxWidth().height(m.lineHeight * (if (icons != null) 2.6f else 2.4f))) {
                    for (mon in row) SlotCell(
                        SlotMon(mon.name, if (mon.egg) "" else "Lv${mon.level}", mon.shiny, icon = icons?.let { l -> { size -> SpeciesIcon(l, mon.species, size, mon.egg) } }),
                        small, Modifier.weight(1f).fillMaxHeight(), selected = false,
                    ) { state.notice = if (mon.egg) mon.name else "${mon.name} · Lv${mon.level}" }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            if (!all && fame.size > FIRST) OptionButton(tk("SHOW ALL"), small, onClick = { all = true }, modifier = Modifier.padding(m.u * 3))
        }
    }
}

private const val FIRST = 5

@Composable
private fun PickupsWindow(state: PcBoxesState, items: List<SaveJourney.Pickup>, m: GbaTextMetrics) {
    OptionListWindow(m, Modifier.fillMaxWidth()) {
        Column {
            PanelHeader(tr("ITEMS"), m)
            OptionLine(tr("PICKED UP ON THE WAY"), "${items.count { it.taken }}/${items.size}", selected = false, m, labelWeight = 0.68f, chevron = true, labelBadge = NewFeatures.badge(NewFeatures.SAVE_PICKUPS)) { state.pickups = true }
        }
    }
}

/** JOURNEY's ITEMS: the ones lying around in the game, by place - those picked up (each can be put back) or those still there. */
@Composable
internal fun PickupsPage(state: PcBoxesState, m: GbaTextMetrics, small: GbaTextMetrics, onClose: () -> Unit) {
    val all = remember(state.editor, state.revision) { SaveJourney.pickups(state.editor) }.orEmpty()
    val shown = all.filter { it.taken == state.pickupsTaken }
    val taken = all.count { it.taken }
    val rowHeight = m.rowHeight + subtitleMetrics(m).lineHeight + m.u * 2
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        ToolHeader(tr("ITEMS"), "EDIT", m, onBack = onClose, trailing = "$taken/${all.size}")
        Spacer(Modifier.height(m.u * 4))
        Row(horizontalArrangement = Arrangement.spacedBy(m.u * 4), verticalAlignment = Alignment.CenterVertically) {
            for (t in listOf(true, false)) OptionButton(
                if (t) tk("TAKEN") else tk("STILL THERE"), m, onClick = { state.pickupsTaken = t; state.notice = null }, emphasis = state.pickupsTaken == t,
                modifier = Modifier.focusStart(state.pickupsTaken == t),
            )
            Spacer(Modifier.weight(1f))
            state.notice?.let { BackdropText(it, small) }
        }
        Spacer(Modifier.height(m.u * 4))
        OptionListWindow(m, Modifier.weight(1f).fillMaxWidth()) {
            if (shown.isEmpty()) JourneyNote(if (state.pickupsTaken) tr("Nothing picked up yet.") else tr("You've picked up every item."), m, small)
            else LazyColumn(Modifier.fillMaxSize()) {
                itemsIndexed(shown, key = { _, it -> it.flag }) { i, p ->
                    OptionLine(
                        state.itemText(p.item) + if (p.quantity > 1) " x${p.quantity}" else "",
                        if (p.taken) tk("PUT BACK") else "-", selected = false, m, height = rowHeight, labelWeight = 0.66f, divider = true, chevron = p.taken, stripe = i % 2 == 1,
                        subtitle = listOfNotNull(trGuide(p.place), p.where.takeIf { it.isNotEmpty() }?.let(::trGuide), if (p.hidden) tr("hidden item") else null).joinToString(" · "),
                    ) { if (p.taken) state.editing = PcBoxesState.Editing.PutBack(p) }
                }
            }
        }
    }
}

/** PUT BACK's question. */
@Composable
internal fun PutBackConfirm(state: PcBoxesState, e: PcBoxesState.Editing.PutBack, m: GbaTextMetrics) {
    val name = state.itemText(e.item.item)
    OptionConfirm(
        title = tk("PUT BACK?"),
        message = tr("{0} will be at {1} to pick up again. The one you have stays in your bag.", name, trGuide(e.item.place)),
        confirmLabel = tk("PUT BACK"), m = m, onDismiss = { state.editing = null },
        onConfirm = { state.edit(done = tr("{0} is back", name)) { SaveJourney.putBack(this, e.item.flag) } },
    )
}

/** BRING BACK's question. */
@Composable
internal fun BringBackConfirm(state: PcBoxesState, e: PcBoxesState.Editing.BringBack, m: GbaTextMetrics) {
    OptionConfirm(
        title = tk("BRING BACK?"),
        message = if (e.met.state == SaveJourney.Met.FOUGHT) tr("{0} will be where you first met it. The game itself never brings this one back.", e.met.name)
        else tr("{0} will be where you first met it, the way the game puts it back after a win at the League.", e.met.name),
        confirmLabel = tk("BRING BACK"), m = m, onDismiss = { state.editing = null },
        onConfirm = { state.edit(done = tr("{0} is back", e.met.name)) { SaveJourney.bringBack(this, e.met.id) } },
    )
}
