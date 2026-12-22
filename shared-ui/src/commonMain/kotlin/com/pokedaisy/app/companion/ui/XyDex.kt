package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.pokedaisy.app.companion.data.DexSort
import com.pokedaisy.app.companion.data.LearnOption
import com.pokedaisy.app.companion.data.MonView
import com.pokedaisy.app.companion.data.MoveAdvisor
import com.pokedaisy.app.companion.data.isOras
import com.pokedaisy.app.companion.data.isSm
import com.pokedaisy.app.companion.data.typeLabel
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.Spoilers
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The DEX tab on a 3DS game. Its data comes whole from the 3DS session (the player's cart and the save in the game's
 * memory), not from the shared Pokédex tables the other games fill: the list as [XyDexRow]s, an entry's page as an
 * [XyDexDetail] asked for when it opens (it reads the cart: off the UI thread).
 */
data class XyDexRow(
    val number: Int, val species: Int, val name: String, val iconAsset: String?, val types: List<String>,
    val seen: Boolean, val caught: Boolean,
    /** Base stats in the entry page's order (HP, ATTACK, DEFENSE, SP. ATK, SP. DEF, SPEED); empty = not read. */
    val stats: List<Int> = emptyList(),
)

/** A level-up move: [level] 0 or 1 = from the start. */
data class XyDexMove(val level: Int, val name: String, val type: String, /** The game's move id (SPOILERS' key). */ val move: Int = 0)

/** A TM or HM the species can use: [label] "TM06", its bag [item] and the move it teaches. */
data class XyDexMachine(val label: String, val item: Int, val name: String, val type: String, val move: Int = 0)

/** One step of the family: [from] becomes [to], [how] in plain words. */
data class XyDexEvo(val from: String, val to: String, val how: String, val fromSpecies: Int = 0, val toSpecies: Int = 0)

/** [stats]: HP, ATTACK, DEFENSE, SP. ATK, SP. DEF, SPEED. [areas]: a line per place it's met wild, with the way. */
data class XyDexDetail(
    val stats: List<Int>, val abilities: List<String>, val hiddenAbility: String?,
    val evolutions: List<XyDexEvo>, val moves: List<XyDexMove>, val areas: List<String>,
    /** "Seed Pokémon" and the Pokédex's own text, in the game's words (null = not read). */
    val category: String? = null, val text: String? = null,
    /** The machines it can use, TM01 first (empty = the game's list isn't read). */
    val machines: List<XyDexMachine> = emptyList(),
    /** The Pokédex's HT and WT as the game prints them (null = not read). */
    val height: String? = null, val weight: String? = null,
    /** Its egg groups (the shared names, "WATER 1"), gender ratio (0-254 female, 255 none; -1 = not read) and catch rate
     * (-1 = not read), from its personal record. */
    val eggGroups: List<String> = emptyList(), val genderRatio: Int = -1, val catchRate: Int = -1,
)

/** The running 3DS game's Pokédex now (the 3DS session sets it; empty = not read, no DEX tab). */
object XyDexNow {
    var rows by mutableStateOf<List<XyDexRow>>(emptyList())
    /** Every TM's and HM's item id in this game (empty = the list isn't read): the bag's who-can-use-it row. */
    var machineItems by mutableStateOf<Set<Int>>(emptySet())
    /** The item ids in the bag now: LEARN's TMs IN THE BAG. */
    var bagItems by mutableStateOf<Set<Int>>(emptySet())
    /** An entry's page by species; reads the cart, so call it off the UI thread ([load] does, and keeps it). */
    var detail: ((Int) -> XyDexDetail?)? = null
        set(value) { field = value; synchronized(lock) { loaded.clear() } }

    private val lock = SynchronizedObject()
    private val loaded = HashMap<Int, XyDexDetail>()

    /** A page read before, to start from (no blank page going back to an entry). */
    fun cached(species: Int): XyDexDetail? = synchronized(lock) { loaded[species] }

    /** [species]' page, read once per [detail] source. Off the UI thread. */
    fun load(species: Int): XyDexDetail? = cached(species)
        ?: runCatching { detail?.invoke(species) }.getOrNull()?.also { synchronized(lock) { loaded[species] = it } }
}

/** What the DEX tab keeps while other tabs are open: the entry on show and the list's place. */
class XyDexUiState {
    var open by mutableStateOf<Int?>(null)
    var firstRow by mutableStateOf(0)
    var filter by mutableStateOf(XyDexFilter.ALL)
    /** TYPE: only entries seen with this type (English); null = all. */
    var type by mutableStateOf<String?>(null)
    /** SORT: the Pokédex's order, or a base stat, highest first. */
    var sort by mutableStateOf(DexSort.NUMBER)
    /** NAME: only entries the list names ([xyNamed]) whose name starts with this letter; null = all. */
    var letter by mutableStateOf<Char?>(null)
    /** The entry page's section (INFO, EVOLVE, AREA, MOVES): kept while stepping through entries, as in the other games. */
    var section by mutableStateOf(DexSection.INFO)
}

/**
 * What the list shows: [all] through SHOW, TYPE and SORT. As in the other games' DEX, TYPE and a stat SORT only know
 * what the Pokédex has seen (a type or a stat would give an unseen one away), so they leave the rest out.
 */
fun xyDexList(all: List<XyDexRow>, filter: XyDexFilter, type: String?, sort: DexSort, held: Set<Int>? = null, letter: Char? = null): List<XyDexRow> {
    val stat = sort.stat
    // PARTY + PC where the boxes aren't read (or a pick kept from before they were): everything, as the other games' DEX.
    val own = held.takeIf { filter == XyDexFilter.HELD }
    val shown = all.filter { r -> filter.shows(r) && (own == null || r.species in own) && (type == null || r.seen && type in r.types) && (letter == null || xyNamed(r) && xyInitial(r.name) == letter) && (stat == null || r.seen && stat < r.stats.size) }
    return if (stat == null) shown else shown.sortedWith(compareByDescending<XyDexRow> { it.stats[stat] }.thenBy { it.number })
}

/** A name's first letter as NAME lists it (upper case; null for a name without one). */
fun xyInitial(name: String): Char? = name.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()

/** The letters NAME offers: the first letters of the entries the list names ([xyNamed]), in order. */
fun xyDexLetters(all: List<XyDexRow>): List<Char> = all.filter(::xyNamed).mapNotNull { xyInitial(it.name) }.distinct().sorted()

/** The types TYPE offers: those of the entries seen, in the games' order of first appearance. */
fun xyDexTypes(all: List<XyDexRow>): List<String> = all.filter { it.seen }.flatMap { it.types }.distinct()

/** SORT's choices: the six stats when the rows carry them. */
fun xyDexSorts(all: List<XyDexRow>): List<DexSort> =
    if (all.any { it.stats.size >= 6 }) DexSort.offered(false) else listOf(DexSort.NUMBER)

/** The list's SHOW pick, in the other games' DEX's words; [label] is English (the pieces translate what they draw). */
enum class XyDexFilter(val label: String) {
    ALL(tk("ALL")), CAUGHT(tk("CAUGHT")), SEEN_ONLY(tk("SEEN ONLY")), NOT_SEEN(tk("NOT SEEN")),
    /** What's in the party and the PC boxes right now ([xyDexList]'s `held`); offered once the boxes are read. */
    HELD(tk("PARTY + PC"));

    fun shows(r: XyDexRow): Boolean = when (this) {
        ALL, HELD -> true
        CAUGHT -> r.caught
        SEEN_ONLY -> r.seen && !r.caught
        NOT_SEEN -> !r.seen
    }
}

@Composable
fun XyDexTab(ui: XyDexUiState, modifier: Modifier = Modifier, /** The species in the party and PC now; null = boxes not read. */ held: Set<Int>? = null) {
    val all = XyDexNow.rows
    val rows = remember(all, ui.filter, ui.type, ui.sort, held, ui.letter, Spoilers.hiding) { xyDexList(all, ui.filter, ui.type, ui.sort, held, ui.letter) }
    var pickingName by remember { mutableStateOf(false) }
    var pickingType by remember { mutableStateOf(false) }
    var pickingSort by remember { mutableStateOf(false) }
    val sorts = remember(all) { xyDexSorts(all) }
    val open = ui.open?.let { s -> all.firstOrNull { it.species == s } }
    if (open != null) {
        CompanionBackHandler { ui.open = null }
        XyDexEntry(open, ui, rows, onBack = { ui.open = null }, modifier)
        return
    }
    val m = rememberGbaTextMetrics()
    val small = rememberGbaTextMetrics(1f)
    val u = m.u
    val list = rememberLazyListState(ui.firstRow)
    androidx.compose.runtime.LaunchedEffect(list.firstVisibleItemIndex) { ui.firstRow = list.firstVisibleItemIndex }
    // Another SHOW pick: the list from its top (the first pass keeps the place the tab was left on).
    var shownFilter by remember { mutableStateOf(listOf(ui.filter, ui.type, ui.sort, ui.letter)) }
    androidx.compose.runtime.LaunchedEffect(ui.filter, ui.type, ui.sort, ui.letter) {
        val now = listOf(ui.filter, ui.type, ui.sort, ui.letter)
        if (shownFilter != now) { shownFilter = now; list.scrollToItem(0) }
    }
    val seen = all.count { it.seen }
    val caught = all.count { it.caught }
    // PARTY + PC only where the boxes are read; a pick kept from before reads as ALL.
    val filters = XyDexFilter.entries.filter { it != XyDexFilter.HELD || held != null }
    val filter = ui.filter.takeIf { it in filters } ?: XyDexFilter.ALL
    val counts = mapOf(
        XyDexFilter.ALL to all.size, XyDexFilter.CAUGHT to caught, XyDexFilter.HELD to all.count { held != null && it.species in held },
        XyDexFilter.SEEN_ONLY to seen - caught, XyDexFilter.NOT_SEEN to all.size - seen,
    )
    // The other games' DEX's layout: the counts and the filters in a column, the list beside it.
    Row(modifier.fillMaxSize().testTag("xy-dex"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.fillMaxHeight().weight(0.36f), verticalArrangement = Arrangement.spacedBy(u * 4)) {
            OptionTitleWindow(tk("POKéDEX"), m)
            OptionListWindow(m, Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = u * 8, vertical = u * 4), verticalArrangement = Arrangement.spacedBy(u * 3)) {
                    CountLine(tr("SEEN"), seen, small)
                    CountLine(tr("OWNED"), caught, small)
                }
            }
            OptionListWindow(m, Modifier.fillMaxWidth().weight(1f)) {
                // TYPE, NAME and SORT are rows of the same list, which scrolls, as in the other games' DEX.
                OptionRows(
                    filters.map { f -> Triple<String, String?, () -> Unit>(f.label, "${counts[f]}", { ui.filter = f; ui.firstRow = 0 }) } + listOfNotNull(
                        Triple(tr("TYPE") + ": " + (ui.type?.let(::typeLabel) ?: tr("ALL")), null, { pickingType = true }),
                        Triple(tr("NAME") + ": " + (ui.letter?.toString() ?: tr("ALL")), null, { pickingName = true }),
                        if (sorts.size > 1) Triple<String, String?, () -> Unit>(tr("SORT") + ": " + tr(ui.sort.label), null, { pickingSort = true }) else null,
                    ),
                    small, Modifier.fillMaxSize(),
                    selected = filters.indexOf(filter),
                    labelWeight = 0.72f,
                )
            }
        }
        OptionListWindow(m, Modifier.fillMaxHeight().weight(0.64f)) {
            if (rows.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                GbaText(tr("NONE"), OptionColors.muted, OptionColors.mutedShadow, m)
            } else DenseText {
                // The list a font pixel smaller where there's room (the Thor): more entries on screen.
                val m = rememberGbaTextMetrics()
                val top = rows.getOrNull(list.firstVisibleItemIndex)?.species
                LazyColumn(Modifier.fillMaxSize(), state = list) {
                    itemsIndexed(rows, key = { _, r -> r.species }) { _, r ->
                        XyDexListRow(r, m, small, start = r.species == top, stat = ui.sort.stat?.let { r.stats.getOrNull(it) }) { ui.open = r.species }
                    }
                }
            }
        }
    }
    if (pickingType) OptionSelector(
        tr("TYPE"), listOf<String?>(null) + xyDexTypes(all), ui.type, { it?.let(::typeLabel) ?: tr("ALL") }, m,
        onPick = { pickingType = false; ui.type = it; ui.firstRow = 0 }, onDismiss = { pickingType = false },
    )
    if (pickingName) OptionSelector(
        tr("NAME"), listOf<Char?>(null) + xyDexLetters(all), ui.letter, { it?.toString() ?: tr("ALL") }, m,
        onPick = { pickingName = false; ui.letter = it; ui.firstRow = 0 }, onDismiss = { pickingName = false },
    )
    if (pickingSort) OptionSelector(
        tr("SORT"), sorts, ui.sort, { tr(it.label) }, m,
        onPick = { pickingSort = false; ui.sort = it; ui.firstRow = 0 }, onDismiss = { pickingSort = false },
    )
}

/** "● [icon] No.025 Pikachu", the other games' DEX row; one never seen is paler and, with SPOILERS on
 * HIDE, its number alone, as in the games. */
@Composable
private fun XyDexListRow(r: XyDexRow, m: GbaTextMetrics, small: GbaTextMetrics, start: Boolean, stat: Int?, onClick: () -> Unit) {
    val u = m.u
    val noRipple = remember { MutableInteractionSource() }
    // The D-pad's row (the companion's window) turns white, the OPTION lists' cursor.
    val focused by noRipple.collectIsFocusedAsState()
    val named = xyNamed(r)
    val line = Modifier.focusStart(start).fillMaxWidth().height(u * 34)
        .background(if (focused) OptionColors.rowSelected else androidx.compose.ui.graphics.Color.Transparent)
        .drawBehind { drawRowDivider(OptionColors.divider, u.toPx(), 4 * u.toPx()) }
    Row(
        line.soundClickable(interactionSource = noRipple, indication = null, onClick = onClick).padding(horizontal = u * 4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DexMark(r.caught, r.seen, Modifier.size(u * 12))
        Spacer(Modifier.width(u * 4))
        Box(Modifier.size(u * 32).alpha(if (r.seen) 1f else 0.45f), contentAlignment = Alignment.Center) { if (named) SpeciesIcon(r.iconAsset, u * 32) }
        Spacer(Modifier.width(u * 6))
        GbaText("No." + r.number.toString().padStart(3, '0'), OptionColors.muted, OptionColors.mutedShadow, small)
        Spacer(Modifier.width(u * 8))
        GbaText(
            if (named) r.name else "-----",
            if (r.seen) OptionColors.label else OptionColors.muted, if (r.seen) OptionColors.labelShadow else OptionColors.mutedShadow,
            m, Modifier.weight(1f),
        )
        // A stat SORT: the number the list is in order of.
        stat?.let {
            Spacer(Modifier.width(u * 6))
            GbaText("$it", OptionColors.value, OptionColors.valueShadow, m)
        }
    }
}

/** The sections an entry's page has data for, INFO always. */
internal fun xyDexSections(d: XyDexDetail?): List<DexSection> = buildList {
    add(DexSection.INFO)
    if (d == null) return@buildList
    if (d.evolutions.isNotEmpty()) add(DexSection.EVOLVE)
    if (d.areas.isNotEmpty()) add(DexSection.AREA)
    if (d.moves.isNotEmpty() || d.machines.isNotEmpty()) add(DexSection.MOVES)
}

/**
 * One entry, the other games' DEX page: the number and name, the game's icon large, the category, types and HT / WT on
 * the left; INFO (the Pokédex text, base stats, abilities), EVOLVE, AREA and MOVES on the right. Up / down step through
 * the list as it's filtered now ([shown]); back returns to it. SPOILERS on HIDE: one not met yet stays shut until SHOW IT.
 */
@Composable
private fun XyDexEntry(row: XyDexRow, ui: XyDexUiState, shown: List<XyDexRow>, onBack: () -> Unit, modifier: Modifier) {
    val m = rememberGbaTextMetrics()
    val small = rememberGbaTextMetrics(1f)
    val u = m.u
    val marks = XyDexNow.rows.associateBy { it.species }
    val steps = shown
    val index = steps.indexOfFirst { it.species == row.species }
    val step = { d: Int ->
        if (steps.isNotEmpty()) {
            val next = steps[if (index < 0) 0 else (index + d + steps.size) % steps.size]
            ui.open = next.species
            // Back to the list on the entry looked at last.
            ui.firstRow = (shown.indexOf(next) - 3).coerceAtLeast(0)
        }
    }
    val detail by produceState(XyDexNow.cached(row.species), row.species) {
        value = XyDexNow.cached(row.species) ?: withContext(Dispatchers.Default) { XyDexNow.load(row.species) }
    }
    SummaryFrame(
        m, onBack = onBack, modifier = modifier.testTag("xy-dex-entry"),
        buttons = {
            NavButton(PixelIcons.arrowUp, tr("Previous entry"), MonGreen, MonGreenDark, steps.size > 1) { step(-1) }
            NavButton(PixelIcons.arrowDown, tr("Next entry"), MonGreen, MonGreenDark, steps.size > 1) { step(1) }
            if (index >= 0) {
                Spacer(Modifier.width(8.dp))
                BackdropText("${index + 1} / ${steps.size}", small)
            }
        },
    ) {
        val gap = u * 3
        val d = detail
        if (!xyNamed(row)) HiddenEntryPage(row.number, row.species, m, small) else Row(Modifier.fillMaxSize()) {
            Column(Modifier.weight(0.42f).fillMaxHeight().padding(end = gap), verticalArrangement = Arrangement.spacedBy(gap)) {
                val style = OptionColors.style
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    // A MENU STYLE: the number and name on the style's section strip, like the summary's name bar.
                    modifier = if (style == null) Modifier else Modifier.fillMaxWidth()
                        .background(OptionColors.tint(style.sectionFill), PixelRoundedShape(u * 3))
                        .padding(horizontal = u * 4, vertical = u * 2),
                ) {
                    val text = style?.sectionText ?: OptionColors.label
                    val shadow = style?.sectionShadow ?: OptionColors.labelShadow
                    GbaText("No." + row.number.toString().padStart(3, '0'), style?.sectionText ?: OptionColors.value, style?.sectionShadow ?: OptionColors.valueShadow, small)
                    Spacer(Modifier.width(u * 6))
                    GbaText(row.name, text, shadow, m, Modifier.weight(1f))
                    DexMark(row.caught, row.seen, Modifier.size(u * 12))
                }
                // The game's icon in the picture's place (a 3DS game draws its Pokémon as models: no front picture in the
                // cart), as large as the room left by the lines under it.
                androidx.compose.foundation.layout.BoxWithConstraints(
                    Modifier.fillMaxWidth().weight(1f).clip(PixelRoundedShape(u * 4)).background(OptionColors.well),
                    contentAlignment = Alignment.Center,
                ) {
                    SpeciesIcon(row.iconAsset, minOf(maxWidth, maxHeight * 1.25f) * 0.9f)
                }
                GbaText(d?.category ?: "", OptionColors.label, OptionColors.labelShadow, small, maxLines = 2)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { row.types.forEach { TypeBadge(it) } }
                val height = @Composable { Stat(tr("HT"), d?.height ?: "", small) }
                val weight = @Composable { Stat(tr("WT"), d?.weight ?: "", small) }
                // A short screen: HT over WT, as the other games' page.
                if (LocalShortCompanion.current) { height(); weight() }
                else Row(verticalAlignment = Alignment.CenterVertically) { height(); Spacer(Modifier.width(u * 10)); weight() }
            }
            Separator(m, Modifier.fillMaxHeight(), vertical = true)
            val sections = xyDexSections(d)
            val section = ui.section.takeIf { it in sections } ?: DexSection.INFO
            Column(Modifier.weight(0.58f).fillMaxHeight().padding(start = gap + u * 2)) { DenseText {
                val m = rememberGbaTextMetrics()
                if (sections.size > 1) {
                    DexSectionChips(sections, section, small) { ui.section = it }
                    Spacer(Modifier.height(u * 3))
                }
                val scroll = rememberScrollState()
                // A new section or entry starts at its top.
                androidx.compose.runtime.LaunchedEffect(section, row.species) { scroll.scrollTo(0) }
                Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(u * 2)) {
                    if (d == null) return@Column
                    when (section) {
                        DexSection.EVOLVE -> d.evolutions.forEach {
                            // SPOILERS: a family member not met yet is ???, and so is how to get it.
                            val to = xyKnown(it.toSpecies, marks)
                            Fact("${if (xyKnown(it.fromSpecies, marks)) it.from else "???"} > ${if (to) it.to else "???"}", if (to) it.how else "???", m)
                        }
                        DexSection.AREA -> d.areas.forEach { Fact(it, null, m) }
                        DexSection.MOVES -> {
                            val knownLevel = Spoilers.knownLevel(row.species)
                            if (d.moves.isNotEmpty()) SectionTitle(tk("LEVEL UP"), m, small)
                            d.moves.forEach { mv ->
                                if (Spoilers.moveAhead(row.species, mv.level, mv.move, knownLevel)) {
                                    HiddenMove(mv.level, Spoilers.moveKey(row.species, mv.level, mv.move), m, small)
                                } else Row(Modifier.fillMaxWidth().height(m.rowHeight), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 3)) {
                                    GbaText(if (mv.level <= 1) "-" else tr("LV {0}", mv.level), OptionColors.value, OptionColors.valueShadow, small, Modifier.width(u * 32))
                                    GbaText(mv.name, OptionColors.label, OptionColors.labelShadow, m, Modifier.weight(1f))
                                    TypeBadge(mv.type)
                                }
                            }
                            if (d.machines.isNotEmpty()) SectionTitle(tk("TM / HM"), m, small)
                            d.machines.forEach { mc -> MachineRow(mc, m, small, look = false) }
                        }
                        else -> {
                            d.text?.let { GbaText(it, OptionColors.label, OptionColors.labelShadow, small, Modifier.fillMaxWidth(), maxLines = 6) }
                            SectionTitle(tk("STATS"), m, small)
                            if (d.stats.size >= 6) BaseStats(d.stats, small)
                            SectionTitle(tk("PROFILE"), m, small)
                            if (d.abilities.isNotEmpty()) InfoLine(tr("ABILITY"), d.abilities.joinToString(" / "), small, maxLines = 2)
                            d.hiddenAbility?.let { InfoLine(tr("HIDDEN|ability"), it, small) }
                            if (d.eggGroups.isNotEmpty()) InfoLine(tr("EGG GROUP"), d.eggGroups.joinToString(" / ") { dexCase(it) }, small)
                            if (d.genderRatio >= 0) InfoLine(tr("GENDER"), genderLabel(d.genderRatio), small)
                            if (d.catchRate >= 0) InfoLine(tr("CATCH RATE"), "${d.catchRate}", small)
                        }
                    }
                }
            } }
        }
    }
}

/** A section's title on the page: the style's band, or a line where there's no style (the other games' INFO). */
@Composable
private fun SectionTitle(label: String, m: GbaTextMetrics, small: GbaTextMetrics) {
    val style = OptionColors.style
    if (style != null) StyledGroupTitle(label, small, first = false, style = style, modifier = Modifier)
    else { Separator(m, Modifier.fillMaxWidth()); GbaText(tr(label), OptionColors.value, OptionColors.valueShadow, small) }
}

@Composable
private fun MachineRow(mc: XyDexMachine, m: GbaTextMetrics, small: GbaTextMetrics, look: Boolean) {
    val u = m.u
    Row(Modifier.fillMaxWidth().height(m.rowHeight), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 3)) {
        GbaText(mc.label, if (look) optionLook.value else OptionColors.value, if (look) optionLook.valueShadow else OptionColors.valueShadow, small, Modifier.width(u * 32))
        GbaText(mc.name, if (look) optionLook.label else OptionColors.label, if (look) optionLook.labelShadow else OptionColors.labelShadow, m, Modifier.weight(1f))
        TypeBadge(mc.type)
    }
}

/** Who in [party] can use the machine [item]: an egg never, one that knows its move already LEARNED. [detail] reads a
 * species' page (the cart: off the UI thread). */
fun xyTmFits(party: List<com.pokedaisy.app.companion.data.MonView>, item: Int, detail: (Int) -> XyDexDetail?): List<com.pokedaisy.app.companion.data.TmFit> =
    party.map { mon ->
        val machine = if (mon.isEgg) null else detail(mon.species)?.machines?.firstOrNull { it.item == item }
        when {
            machine == null -> com.pokedaisy.app.companion.data.TmFit.NOT_ABLE
            mon.moves.any { it.name == machine.name } -> com.pokedaisy.app.companion.data.TmFit.LEARNED
            else -> com.pokedaisy.app.companion.data.TmFit.ABLE
        }
    }

/** GUIDE > EVOLUTIONS: for each of the party's [species], the steps it takes next (not its whole family: only what it
 * becomes), in the party's order, each step once. */
fun xyPartyEvolutions(species: List<Int>, detail: (Int) -> XyDexDetail?): List<XyDexEvo> =
    species.flatMap { s -> detail(s)?.evolutions.orEmpty().filter { it.fromSpecies == s } }.distinct()

/** LEARN's TMs IN THE BAG: the machines [d] can use that are in [bag] and teach a move it doesn't know. */
fun xyBagMachines(d: XyDexDetail, bag: Set<Int>, known: List<String>): List<XyDexMachine> =
    d.machines.filter { it.item in bag && it.name !in known }

/** SPOILERS: whether [species] may be named. Not hiding: always. Hiding: the Pokédex has seen it, the companion read it
 * (party, boxes, a battle), or the player tapped it open. */
internal fun xyKnown(species: Int, marks: Map<Int, XyDexRow>): Boolean =
    !Spoilers.hiding || species <= 0 || marks[species]?.seen == true || Spoilers.seenNational(0, species, null)

/** [xyKnown] for the DEX's own entry. */
internal fun xyNamed(r: XyDexRow): Boolean = r.seen || Spoilers.seenNational(0, r.species, null)

/** A level-up move still hidden by SPOILERS: "???" until tapped. */
@Composable
private fun HiddenMove(level: Int, key: String, m: GbaTextMetrics, small: GbaTextMetrics, look: Boolean = false) {
    val u = m.u
    Row(
        Modifier.fillMaxWidth().height(m.rowHeight).soundClickable { Spoilers.reveal(key) },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 3),
    ) {
        GbaText(tr("LV {0}", level), if (look) optionLook.value else OptionColors.value, if (look) optionLook.valueShadow else OptionColors.valueShadow, small, Modifier.width(u * 32))
        // The other games' words: the summary says A NEW MOVE, the DEX ???.
        GbaText(if (look) tr("A NEW MOVE") else "???", if (look) optionLook.label else OptionColors.label, if (look) optionLook.labelShadow else OptionColors.labelShadow, m, Modifier.weight(1f))
    }
}

@Composable
private fun Heading(text: String, small: GbaTextMetrics) {
    Spacer(Modifier.height(small.u * 2))
    GbaText(text, OptionColors.value, OptionColors.valueShadow, small)
}

@Composable
private fun Fact(label: String, value: String?, m: GbaTextMetrics) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(m.u * 4)) {
        GbaText(label, OptionColors.label, OptionColors.labelShadow, m, Modifier.weight(1f), maxLines = 2)
        if (value != null) GbaText(value, OptionColors.value, OptionColors.valueShadow, m, maxLines = 2)
    }
}

/** The running 3DS game's GUIDE now: the wild Pokémon of the place the player is in (the HUD's WILD list), set by the
 * 3DS session as the zone changes. [ready] once the cart's wild tables are read: the tab is there from then on, a place
 * without wild Pokémon says so. */
/** What a 3DS game's session reads of its battles. [foeRead]: the foe's own record and whether the battle is a trainer's
 * (X / Y, Omega Ruby / Alpha Sapphire so far), which NUZLOCKE's encounters need: its tab shows only then. */
object XyBattleNow {
    var foeRead by mutableStateOf(false)
}

object XyGuideNow {
    var ready by mutableStateOf(false)
    var wild by mutableStateOf<List<XyWildRow>>(emptyList())
    /** NEXT BOSS: the next gym leader, or the League's five once every badge is in; empty = not read for this game. */
    var bosses by mutableStateOf<List<XyBoss>>(emptyList())
}

/** A boss ahead and the team the cart gives it, in the game's words. */
data class XyBoss(val name: String, val team: List<XyBossMon>, /** Beaten already (the League, once in the Hall of Fame): still listed, it can be challenged again. */ val beaten: Boolean = false)
data class XyBossMon(val species: Int, val name: String, val iconAsset: String?, val level: Int, val types: List<String>, val moves: List<String>)

/**
 * The GUIDE tab on a 3DS game: HERE, the wild Pokémon of the place you're in by the way you meet them, with how many
 * of them the save has caught. A tap on one opens its DEX entry ([onOpenDex]).
 */
@Composable
fun XyGuideTab(
    place: String, modifier: Modifier = Modifier,
    /** The party, for EVOLUTIONS: how each of its Pokémon evolves next (empty = no section). */
    party: List<com.pokedaisy.app.companion.data.MonView> = emptyList(),
    onOpenDex: (Int) -> Unit = {},
) {
    val m = rememberGbaTextMetrics()
    val small = rememberGbaTextMetrics(1f)
    val u = m.u
    val wild = XyGuideNow.wild
    val marks = XyDexNow.rows.associateBy { it.species }
    var open by remember { mutableStateOf<String?>(null) }
    // Each party species' next steps, read from the cart off the UI thread (from the pages read before, to start with).
    val species = remember(party) { party.filter { !it.isEgg && it.species > 0 }.map { it.species }.distinct() }
    val evolving = produceState(xyPartyEvolutions(species) { XyDexNow.cached(it) }, species, XyDexNow.detail) {
        value = withContext(Dispatchers.Default) { xyPartyEvolutions(species) { XyDexNow.load(it) } }
    }.value
    Column(modifier.testTag("xy-guide"), verticalArrangement = Arrangement.spacedBy(u * 2)) {
        OptionTitleWindow(tr("HERE"), m, trailing = place.takeIf { it.isNotEmpty() })
        OptionListWindow(m, Modifier.fillMaxWidth().weight(1f)) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = u * 3), verticalArrangement = Arrangement.spacedBy(u)) {
                if (wild.isEmpty()) GbaText(tr("No wild POKéMON on this map."), OptionColors.label, OptionColors.labelShadow, m, maxLines = 2)
                val species = wild.map { it.species }.filter { it > 0 }.distinct()
                if (species.isNotEmpty() && marks.isNotEmpty()) {
                    GbaText(tr("{0} of {1} caught here.", species.count { marks[it]?.caught == true }, species.size), OptionColors.label, OptionColors.labelShadow, small)
                }
                wild.groupBy { it.method }.forEach { (method, list) ->
                    Heading(tr(method), small)
                    list.forEach { row ->
                        val mark = marks[row.species]
                        val line = Modifier.fillMaxWidth().height(m.rowHeight)
                        // SPOILERS: one not met yet is ??? with its level and odds; a tap shows it.
                        if (!xyKnown(row.species, marks)) {
                            Row(line.soundClickable { Spoilers.reveal(Spoilers.monKey(row.species)) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 3)) {
                                Spacer(Modifier.width(m.rowHeight))
                                GbaText("???", OptionColors.label, OptionColors.labelShadow, m, Modifier.weight(1f))
                                GbaText("${row.percent}%", OptionColors.value, OptionColors.valueShadow, small, Modifier.width(u * 22))
                                Spacer(Modifier.width(u * 7))
                            }
                        } else Row(
                            if (mark != null) line.soundClickable { onOpenDex(row.species) } else line,
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 3),
                        ) {
                            Box(Modifier.width(m.rowHeight), contentAlignment = Alignment.Center) { SpeciesIcon(row.iconAsset, m.rowHeight) }
                            GbaText(row.name, OptionColors.label, OptionColors.labelShadow, m, Modifier.weight(1f))
                            val lv = if (row.minLevel == row.maxLevel) "${row.minLevel}" else "${row.minLevel}-${row.maxLevel}"
                            GbaText(tr("LV {0}", lv), OptionColors.label, OptionColors.labelShadow, small)
                            GbaText("${row.percent}%", OptionColors.value, OptionColors.valueShadow, small, Modifier.width(u * 22))
                            Box(Modifier.width(u * 7)) {
                                if (mark?.caught == true) PixelIcon(PixelIcons.itemAction, OptionColors.value, Modifier.width(u * 7).height(u * 7))
                            }
                        }
                    }
                }
                // EVOLUTIONS: the party's next steps. SPOILERS keeps one not met yet, and how to get it, as ???.
                if (evolving.isNotEmpty()) {
                    Heading(tr("EVOLUTIONS"), small)
                    evolving.forEach {
                        val to = xyKnown(it.toSpecies, marks)
                        Row(
                            if (to) Modifier.fillMaxWidth().soundClickable { onOpenDex(it.toSpecies) } else Modifier.fillMaxWidth().soundClickable { Spoilers.reveal(Spoilers.monKey(it.toSpecies)) },
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 4),
                        ) {
                            GbaText("${it.from} > ${if (to) it.to else "???"}", OptionColors.label, OptionColors.labelShadow, m, Modifier.weight(1f), maxLines = 2)
                            GbaText(if (to) it.how else "???", OptionColors.value, OptionColors.valueShadow, small, maxLines = 2)
                        }
                    }
                }
                // NEXT BOSS, hint first like the other games' GUIDE: the name, then a tap for the team.
                val bosses = XyGuideNow.bosses
                if (bosses.isNotEmpty()) {
                    Heading(tr("NEXT BOSS"), small)
                    bosses.forEach { boss ->
                        val shown = open == boss.name
                        Row(
                            Modifier.fillMaxWidth().height(m.rowHeight).soundClickable { open = if (shown) null else boss.name },
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 3),
                        ) {
                            GbaText(boss.name, OptionColors.label, OptionColors.labelShadow, m, Modifier.weight(1f))
                            if (boss.beaten) GbaText(tr("BEATEN"), OptionColors.muted, OptionColors.mutedShadow, small)
                            GbaText(tr("LV {0}", boss.team.maxOf { it.level }), OptionColors.value, OptionColors.valueShadow, small)
                        }
                        if (shown) boss.team.forEach { mon ->
                            // SPOILERS: a team member not met yet keeps its name and moves; its level and types show.
                            val known = xyKnown(mon.species, marks)
                            Row(Modifier.fillMaxWidth().height(m.rowHeight), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(u * 3)) {
                                Box(Modifier.width(m.rowHeight), contentAlignment = Alignment.Center) { if (known) SpeciesIcon(mon.iconAsset, m.rowHeight) }
                                GbaText(if (known) mon.name else "???", OptionColors.label, OptionColors.labelShadow, m, Modifier.weight(1f))
                                mon.types.forEach { TypeBadge(it) }
                                GbaText(tr("LV {0}", mon.level), OptionColors.value, OptionColors.valueShadow, small)
                            }
                            if (known && mon.moves.isNotEmpty()) GbaText(mon.moves.joinToString(", "), OptionColors.label, OptionColors.labelShadow, small, Modifier.fillMaxWidth().padding(start = m.rowHeight + u * 3), maxLines = 2)
                        }
                    }
                }
            }
        }
    }
}

/**
 * The summary's LEARN page on a 3DS game ([CanLearnSection]): the next few level-up moves the Pokémon doesn't know yet (its
 * own level's too), from the cart's level-up list ([XyDexNow.load]), then the bag's TMs and HMs it can use, each with the
 * move advice's verdict ([xyLearnOptions]). Null while the species' entry loads.
 */
@Composable
internal fun rememberXyLearnOptions(mon: MonView): List<LearnOption>? {
    val bag = XyDexNow.bagItems
    // A species seen before: at once (the advice over a few moves is quick); else its entry is read off the UI thread.
    val options by produceState(XyDexNow.cached(mon.species)?.let { xyLearnOptions(it, mon, bag) }, mon, bag) {
        if (value == null) value = withContext(Dispatchers.Default) { XyDexNow.load(mon.species)?.let { xyLearnOptions(it, mon, bag) } }
    }
    return options
}

/** [mon]'s LEARN rows from its species' entry [d] and the bag's items [bag]: the moves still to come and the machines it can
 * use, the game's HMs never forgotten ([n3dsHms]). */
fun xyLearnOptions(d: XyDexDetail, mon: MonView, bag: Set<Int>): List<LearnOption> {
    val known = mon.moves.map { it.name }
    val am = com.pokedaisy.app.companion.data.MoveLearning.adviceMon(mon)
    val hms = n3dsHms()
    val next = xyUpcomingMoves(d.moves, mon.level, known).filter { it.move > 0 }
        .map { LearnOption(it.move, it.level, "", MoveAdvisor.advise(am, it.move, hms)) }
    val machines = xyBagMachines(d, bag, known).filter { it.move > 0 }
        .map { LearnOption(it.move, 0, it.label, MoveAdvisor.advise(am, it.move, hms)) }
    return next + machines
}

/** The running 3DS game's HMs, which it won't let a Pokémon forget: X / Y's five, Omega Ruby / Alpha Sapphire's six (DIVE too);
 * Sun / Moon have none. */
internal fun n3dsHms(): Set<Int> = when {
    com.pokedaisy.app.companion.data.activeGame.isSm -> emptySet()
    com.pokedaisy.app.companion.data.activeGame.isOras -> setOf(15, 19, 57, 70, 127, 291)
    else -> setOf(15, 19, 57, 70, 127)
}

/** The level-up moves still to come at [level] (its own too) that aren't among [known], each once, four at most. */
fun xyUpcomingMoves(moves: List<XyDexMove>, level: Int, known: List<String>): List<XyDexMove> =
    moves.filter { it.level >= level && it.name !in known }.distinctBy { it.name }.take(4)
