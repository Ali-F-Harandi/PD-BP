package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import com.pokedaisy.app.companion.data.Mission
import com.pokedaisy.app.companion.data.MissionLog
import com.pokedaisy.app.companion.data.MissionLogs
import com.pokedaisy.app.companion.data.MissionState
import com.pokedaisy.app.companion.data.RomMissionText
import com.pokedaisy.app.companion.data.lookupLocation
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr

/** Which missions the list shows (its filter button, a pick-list), like the game's own log's R button. */
enum class MissionFilter(val label: String, val short: String) {
    ALL("SHOW ALL", "ALL"),
    ACTIVE("ACTIVE ONLY", "ACTIVE"),
    REWARD("REWARD WAITING", "REWARD"),
    DONE("DONE ONLY", "DONE");

    fun shows(m: Mission) = when (this) {
        ALL -> true
        ACTIVE -> m.state == MissionState.ACTIVE || m.state == MissionState.INACTIVE
        REWARD -> m.state == MissionState.REWARD
        DONE -> m.state == MissionState.DONE
    }
}

/**
 * The MISSIONS tab: the game's own mission log (Unbound's Mission Log, docs/plans/missions-tab.md) in the menus' look -
 * the story's current line on top, then every mission the player has taken on, a reward waiting first. A tap opens one
 * in place (one at a time): where, what it says now, what's left, its checklist. Only what the game's own log shows: a
 * mission not started yet isn't listed, a checklist's items not found yet read ??????, as in the game. Its words are the
 * game's, read from the ROM ([RomMissionText]).
 */
@Composable
fun MissionsScreen(
    log: MissionLog?,
    modifier: Modifier = Modifier,
    /** For screenshot tests: the filter, its pick-list open, a mission opened. */
    initialFilter: MissionFilter = MissionFilter.ALL,
    initialPicking: Boolean = false,
    initialOpen: Int? = null,
) {
    val m = rememberGbaTextMetrics()
    val small = rememberGbaTextMetrics(1f)
    var filter by rememberSaveable { mutableStateOf(initialFilter) }
    var picking by remember { mutableStateOf(initialPicking) }
    var open by rememberSaveable { mutableStateOf(initialOpen) }
    CompanionBackHandler(enabled = open != null) { open = null }
    val missions = log?.missions.orEmpty()
    val order = listOf(MissionState.REWARD, MissionState.ACTIVE, MissionState.INACTIVE, MissionState.DONE)
        .flatMap { st -> missions.filter { it.state == st } }
    val shown = order.filter { filter.shows(it) }
    Column(modifier.fillMaxSize()) {
        OptionTitleWindow(
            companionTabLabel("MISSIONS"), m,
            trailing = log?.takeIf { missions.isNotEmpty() }?.let { tr("{0} OF {1} DONE", it.doneCount, missions.size) },
        ) {
            if (log != null) {
                Spacer(Modifier.width(m.u * 6))
                OptionButton(
                    tk(filter.short), small, onClick = { picking = true }, pixelIcon = PixelIcons.filter,
                    emphasis = filter != MissionFilter.ALL, contentDescription = tr("FILTER"), verticalPadding = 2,
                )
            }
        }
        Spacer(Modifier.height(m.u * 4))
        if (log == null) {
            OptionListWindow(m, Modifier.fillMaxWidth().weight(1f)) {
                GbaText(tr("Waiting for the game..."), OptionColors.label, OptionColors.labelShadow, m, Modifier.padding(m.u * 8))
            }
            return@Column
        }
        // An opened mission comes up to the top of the list, so what it says shows.
        val listState = rememberLazyListState()
        LaunchedEffect(open) {
            val o = open ?: return@LaunchedEffect
            val at = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == o }?.index
                ?: return@LaunchedEffect
            listState.animateScrollToItem(at)
        }
        OptionListWindow(m, Modifier.fillMaxWidth().weight(1f)) {
            LazyColumn(Modifier.fillMaxSize(), state = listState) {
                val story = log.story
                if (story != null && filter.shows(story)) {
                    item(key = "story-title") { SectionTitle(tk("STORY"), small, m, first = true) }
                    item(key = "story") { StoryRow(log, story, m, small) }
                }
                // One section a list: the game's own headings (Rhythm's Main / Daily / Raid Quests), else the tab's word.
                val headings = log.table?.categoryNames.orEmpty().map { RomMissionText.text(it) }
                val sections = if (headings.size > 1) headings.indices.map { c -> headings[c] to shown.filter { it.category == c } }
                    else listOf(companionTabLabel("MISSIONS") to shown)
                sections.forEachIndexed { si, (heading, list) ->
                    item(key = "missions-title-$si") {
                        SectionTitle(heading, small, m, first = si == 0 && (story == null || !filter.shows(story)))
                    }
                    if (list.isEmpty()) {
                        item(key = "none-$si") {
                            GbaText(
                                if (missions.isEmpty()) tr("No missions yet. Help someone who asks, and their mission shows up here.")
                                else tr("None here."),
                                OptionColors.label, OptionColors.labelShadow, small, Modifier.padding(horizontal = m.u * 8, vertical = m.u * 4),
                                maxLines = 3,
                            )
                        }
                    }
                    items(list.size, key = { list[it].index }) { i ->
                        val mission = list[i]
                        MissionRow(
                            log, mission, m, small, opened = open == mission.index,
                            divider = mission !== list.last(), stripe = i % 2 == 1,
                            onClick = { open = if (open == mission.index) null else mission.index },
                        )
                    }
                }
            }
        }
    }
    if (picking) {
        OptionSelector(
            tk("FILTER"), MissionFilter.entries, filter, { tk(it.label) }, m,
            onPick = { filter = it; picking = false },
            onDismiss = { picking = false },
        )
    }
}

@Composable
private fun SectionTitle(text: String, small: GbaTextMetrics, m: GbaTextMetrics, first: Boolean) {
    GbaText(
        text, OptionColors.muted, OptionColors.mutedShadow, small,
        Modifier.padding(start = m.u * 6, top = m.u * if (first) 2 else 6, bottom = m.u * 2),
    )
}

/** The story: its name, state and the start menu's line for where the player is now. */
@Composable
private fun StoryRow(log: MissionLog, story: Mission, m: GbaTextMetrics, small: GbaTextMetrics) {
    val u = m.u
    val rec = remember(log.table, story.index) { log.table?.let { t -> MissionLogs.records(RomMissionText.reader, t).getOrNull(story.index) } }
    val line = log.storyLine?.let { RomMissionText.text(it.text, log.names) }.orEmpty()
    Column(Modifier.fillMaxWidth().padding(horizontal = u * 8, vertical = u * 4)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GbaText(rec?.let { RomMissionText.name(it) }.orEmpty(), OptionColors.label, OptionColors.labelShadow, m, Modifier.weight(1f))
            StateTag(story.state, m)
        }
        log.storyLine?.mapsec?.let { placeName(it) }?.let {
            GbaText(it, OptionColors.muted, OptionColors.mutedShadow, small)
        }
        if (line.isNotEmpty()) {
            Spacer(Modifier.height(u * 2))
            GbaText(line, OptionColors.value, OptionColors.valueShadow, m, maxLines = 4)
        }
    }
}

/** One mission: its name and state; opened, where it is, what it says, what's left and its checklist. */
@Composable
private fun MissionRow(
    log: MissionLog, mission: Mission, m: GbaTextMetrics, small: GbaTextMetrics, opened: Boolean, divider: Boolean, stripe: Boolean,
    onClick: () -> Unit,
) {
    val u = m.u
    val t = log.table
    val rec = remember(t, mission.index) { t?.let { MissionLogs.records(RomMissionText.reader, it).getOrNull(mission.index) } }
    val press = remember { MutableInteractionSource() }
    val focused by press.collectIsFocusedAsState()
    Column(
        Modifier
            .fillMaxWidth()
            .background(if (focused || opened) OptionColors.rowSelected else if (stripe) OptionColors.rowStripe else Color.Transparent)
            .then(if (divider) Modifier.drawBehind { drawRowDivider(OptionColors.divider, u.toPx(), 4 * u.toPx()) } else Modifier)
            .soundClickable(interactionSource = press, indication = null, onClick = onClick)
            .padding(horizontal = u * 8, vertical = u * 4),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 4)) {
            GbaText(rec?.let { RomMissionText.name(it) }.orEmpty(), OptionColors.label, OptionColors.labelShadow, m, Modifier.weight(1f))
            StateTag(mission.state, m)
        }
        if (!opened || rec == null) return@Column
        val place = RomMissionText.place(rec) ?: placeName(rec.mapsec)
        place?.let { GbaText(it, OptionColors.muted, OptionColors.mutedShadow, small) }
        Spacer(Modifier.height(u * 2))
        val text = RomMissionText.description(mission, log)
        if (text.isNotEmpty()) GbaText(text, OptionColors.label, OptionColors.labelShadow, small, maxLines = 6)
        t?.let { RomMissionText.remaining(it, mission) }?.let {
            Spacer(Modifier.height(u * 2))
            GbaText(it, OptionColors.value, OptionColors.valueShadow, small)
        }
        if (mission.state == MissionState.REWARD && t != null) {
            if (place != null) {
                Spacer(Modifier.height(u * 2))
                GbaText(RomMissionText.reward(t, place), OptionColors.value, OptionColors.valueShadow, small, maxLines = 2)
            }
        }
        if (mission.items.isNotEmpty() && t != null) {
            Spacer(Modifier.height(u * 4))
            Checklist(t, mission, m, small)
        }
    }
}

/** A checklist mission's items, numbered as the game numbers them: found ones named, the rest ??????. */
@Composable
private fun Checklist(t: com.pokedaisy.app.companion.data.MissionTable, mission: Mission, m: GbaTextMetrics, small: GbaTextMetrics) {
    val u = m.u
    val items = remember(t, mission.index) { MissionLogs.items(RomMissionText.reader, t, mission.index) }
    val width = items.size.toString().length.coerceAtLeast(2)
    Column(verticalArrangement = Arrangement.spacedBy(u * 2)) {
        items.forEachIndexed { i, item ->
            val done = mission.items.getOrNull(i) == true
            Row(verticalAlignment = Alignment.Top) {
                GbaText((i + 1).toString().padStart(width, '0') + ".", OptionColors.muted, OptionColors.mutedShadow, small)
                Spacer(Modifier.width(u * 4))
                Column(Modifier.weight(1f)) {
                    GbaText(if (done) RomMissionText.itemName(item) else "??????", OptionColors.label, OptionColors.labelShadow, small)
                    if (done) {
                        RomMissionText.itemText(item).takeIf { it.isNotEmpty() }?.let {
                            GbaText(it, OptionColors.muted, OptionColors.mutedShadow, small, maxLines = 3)
                        }
                    }
                }
                if (done) StateTag(MissionState.DONE, m)
            }
        }
    }
}

/** A map section's name, or null for none / one the game doesn't name ([lookupLocation]'s INDOORS / unknown area). */
private fun placeName(mapsec: Int): String? {
    if (mapsec <= 0) return null
    val name = lookupLocation(mapsec).mapSecName
    return name.takeIf { it.isNotBlank() && it != tr("Indoors") && it != tr("Unknown area ({0})", mapsec) }
}

/** The state as the game's log colours it: ACTIVE blue, REWARD red, DONE green; a quest menu's INACTIVE grey. */
@Composable
private fun StateTag(state: MissionState, m: GbaTextMetrics) {
    val (word, color) = when (state) {
        MissionState.ACTIVE -> tr("ACTIVE") to Color(0xFF3868D8)
        MissionState.REWARD -> tr("REWARD") to Color(0xFFD03838)
        MissionState.DONE -> tr("DONE") to Color(0xFF30A048)
        MissionState.INACTIVE -> tr("INACTIVE") to Color(0xFF7C8494)
    }
    GameTagBox(word, color, m.px, minWidth = 40)
}
