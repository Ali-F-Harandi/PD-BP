package com.pokedaisy.app.companion.ui

import com.pokedaisy.app.companion.Spoilers
import com.pokedaisy.app.companion.data.pad
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.companion.CatchGames
import com.pokedaisy.app.companion.data.CatchIndex
import com.pokedaisy.app.companion.data.DexEntry
import com.pokedaisy.app.companion.data.DexForms
import com.pokedaisy.app.companion.data.DexSort
import com.pokedaisy.app.companion.data.TYPE_NONE
import com.pokedaisy.app.companion.data.TypeRelation
import com.pokedaisy.app.companion.data.dexNameKeys
import com.pokedaisy.app.companion.data.dexNameKeysFitGrid
import com.pokedaisy.app.companion.data.dexNameNextKeys
import com.pokedaisy.app.companion.data.filterDexByName
import com.pokedaisy.app.companion.data.matchesType
import com.pokedaisy.app.companion.data.sortDex
import com.pokedaisy.app.companion.data.typeIdOf
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.GuideTables
import com.pokedaisy.app.companion.data.RomArt
import com.pokedaisy.app.companion.data.activeGame
import com.pokedaisy.app.companion.data.PokedexSource
import com.pokedaisy.app.companion.data.PokedexState
import com.pokedaisy.app.companion.data.PokedexTables
import com.pokedaisy.app.companion.data.DEX_IN_PARTY
import com.pokedaisy.app.companion.data.activeSpeciesTypeData
import com.pokedaisy.app.companion.data.dexCategoryLine
import com.pokedaisy.app.companion.data.monTypes
import com.pokedaisy.app.companion.data.typeLabel
import com.pokedaisy.app.companion.data.formatDexHeight
import com.pokedaisy.app.companion.data.formatDexWeight
import com.pokedaisy.app.companion.data.speciesName
import com.pokedaisy.app.companion.data.spriteAsset
import com.pokedaisy.app.companion.i18n.stripAccents
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.theme.gbaFocusRing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.floor
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import kotlin.math.roundToInt
import kotlinx.coroutines.IO

/** Which entries the list shows. SEEN = seen but not caught yet. [label] is English; OptionRows translates it. */
enum class DexFilter(val label: String) {
    ALL(tk("ALL")), CAUGHT(tk("CAUGHT")),
    /** In the party or the PC right now ([dexHoldings]); offered only where the boxes are read. */
    HELD(tk("PARTY + PC")),
    SEEN(tk("SEEN ONLY")), UNSEEN(tk("NOT SEEN")),
}

/**
 * The DEX tab's view state, held by CompanionScreen so the filter, the dex
 * (regional / national) and the list's scroll position survive opening an
 * entry and switching tabs.
 */
@Stable
class DexUiState(val list: LazyListState) {
    var filter by mutableStateOf(DexFilter.ALL)
    /** TYPE (GitHub #128): only entries seen with this type (English, as [MonView.types]); null = any. */
    var type by mutableStateOf<String?>(null)
    /** How an entry must relate to [type]: be it, hit it hard, or resist it. */
    var relation by mutableStateOf(TypeRelation.IS)
    /** NAME: only names containing this ("" = any), typed on a letter grid ([DexNameSearch]): the companion's screen
     * can't host a keyboard. [typing] = the grid is open in the left column. */
    var name by mutableStateOf("")
    var typing by mutableStateOf(false)
    /** NAME where the names aren't Latin (kana, Hangul: [dexNameKeysFitGrid]): only names starting with this letter
     * ([dexInitial]), picked from a list; null = any. Only one of [name] / [letter] is ever set, so the NAME row shows it. */
    var letter by mutableStateOf<Char?>(null)
    /** SORT: the dex's own order, or a base stat, highest first. */
    var sort by mutableStateOf(DexSort.NUMBER)
    /** null = follow the save (national once it's unlocked). */
    var national by mutableStateOf<Boolean?>(null)
    /** National dex number of the open entry; null = the list. */
    var open: Int?
        get() = opened
        // Closing keeps the form: the page is still drawn while it animates out.
        set(n) { opened = n; if (n != null) form = 0 }
    private var opened by mutableStateOf<Int?>(null)
    /** The open entry's form on show, by species id ([PokedexSource.formsOf]); 0 = the dex number's own species. */
    var form by mutableIntStateOf(0)
    /** The entry last opened: where the D-pad's cursor goes back to in the list (the companion's window). */
    var lastOpened by mutableStateOf<Int?>(null)
    /** The entry page's section (INFO / EVOLVE / AREA / MOVES), kept while stepping through entries. */
    var section by mutableStateOf(DexSection.INFO)
    /** AREA shows ALL MY GAMES ([DexAllGames]) instead of this one. */
    var allGames by mutableStateOf(false)
    /** A move opened from MOVES ([DexMovePage]); shown only on its own entry ([DexMoveOpen.species]). */
    var move by mutableStateOf<DexMoveOpen?>(null)
    /** The move page just closed: its row in MOVES takes the D-pad's focus back. */
    var moveReturn by mutableStateOf<DexMoveOpen?>(null)

    /** Opens dex number [national] on the form [species] is. */
    fun openForm(national: Int, species: Int) { open = national; form = species }

    fun showsNational(dex: PokedexState) = !dex.tables.hasRegional || (national ?: dex.national)

    /** [sort] where [dex]'s game has that stat, else the dex order: a sort kept from another game (Gen 1's SPECIAL,
     * the others' SP. ATK) would put every entry last. */
    fun sortFor(dex: PokedexState): DexSort = sort.takeIf { it.isOffered(dex.tables.gen1 != null) } ?: DexSort.NUMBER

    /** The dex numbers the list shows, in dex order ([DexList] sorts them): [order] (the whole dex, see
     * [rememberDexOrder]) through the filters. [species]: dex number -> species id, without which PARTY + PC, TYPE and
     * NAME can't filter yet. [holdings]: [dexHoldings], null where the boxes aren't read (PARTY + PC then shows all).
     * [named] false leaves NAME out: the names its letter grid can still spell. SPOILERS on HIDE: NAME only finds
     * entries the player may see ([dexVisibleNameOf]), as the list draws the rest as "-----". */
    fun entries(dex: PokedexState, order: DexOrder, species: IntArray?, holdings: Map<Int, Int>? = null, named: Boolean = true): List<Int> {
        val type = type.takeIf { species != null }?.let(::typeIdOf)?.takeIf { it != TYPE_NONE }
        val letter = letter.takeIf { named && species != null }
        val listed = order.nationals.filter { n ->
            val id = species?.getOrElse(n) { 0 } ?: 0
            val status = when (filter) {
                DexFilter.ALL -> true
                DexFilter.CAUGHT -> n in dex.caught
                DexFilter.HELD -> holdings == null || species == null || id in holdings
                DexFilter.SEEN -> n in dex.seen && n !in dex.caught
                DexFilter.UNSEEN -> n !in dex.seen
            }
            // An entry's type is only known once it's been seen, as in the games' own dex search.
            // SPOILERS on HIDE: a name's letter is only known once it's been seen too.
            status && (type == null || (n in dex.seen && activeSpeciesTypeData[id]?.let { matchesType(it.type1, it.type2, type, relation) } == true)) &&
                (letter == null || (dexInitial(id) == letter && (!Spoilers.hiding || Spoilers.seenNational(n, id, dex))))
        }
        return if (!named || species == null) listed else filterDexByName(listed, name, dexVisibleNameOf(species, dex))
    }
}

private fun dexTypes(species: Int): List<String> = activeSpeciesTypeData[species]?.let { monTypes(it.type1, it.type2, it.type3) }.orEmpty()

/** Dex number -> the name the list shows, through [species] (0 = no species there); null for an entry SPOILERS on HIDE
 * keeps "-----", so NAME never finds it and the letter grid's keys don't tell which names exist. */
private fun dexVisibleNameOf(species: IntArray, dex: PokedexState): (Int) -> String? = { n ->
    species.getOrElse(n) { 0 }.takeIf { it > 0 && (!Spoilers.hiding || Spoilers.seenNational(n, it, dex)) }?.let(::speciesName)
}

/** The letter a species' name is filed under, accents gone (a Hangul syllable's first consonant); null for no name. */
private fun dexInitial(species: Int): Char? = if (species <= 0) null else
    stripAccents(speciesName(species)).firstOrNull { it.isLetter() }?.uppercaseChar()

/**
 * The dex being shown, as national numbers in its own order - national, or the
 * regional dex (Hoenn's order differs: TREECKO is HOENN No.001), with the number
 * each entry is listed under there, from [first] (Unova's starts at No.000: VICTINI).
 */
class DexOrder(val nationals: List<Int>, private val regional: Boolean, private val first: Int = 1) {
    private val position = if (regional) nationals.withIndex().associate { it.value to it.index + first } else emptyMap()
    private val members = if (regional) position.keys else nationals.toHashSet()
    fun number(national: Int): Int = if (regional) position[national] ?: national else national
    operator fun contains(national: Int) = national in members
}

@Composable
fun rememberDexOrder(dex: PokedexState, national: Boolean): DexOrder {
    val t = dex.tables
    val regional by produceKeyedState(PokedexSource.cachedRegionalOrder(t), t) {
        if (value == null) value = withContext(Dispatchers.IO) { PokedexSource.regionalOrder(t) }
    }
    val species = rememberSpeciesMap(t)
    return remember(t, national, regional, species) {
        when {
            // Numbers with no species (a hack's unused slots) aren't listed.
            national -> DexOrder((1..t.nationalCount).filter { species == null || species.getOrElse(it) { 0 } != 0 }, regional = false)
            // Until a non-Kanto regional order has loaded: an empty list, not a wrong one.
            else -> DexOrder(regional?.filter { it in 1..t.nationalCount } ?: emptyList(), regional = true,
                first = if (t.gen4?.gen5 == true) 0 else 1)
        }
    }
}

/** Dex number -> species id, read from the ROM once (off the main thread). */
@Composable
private fun rememberSpeciesMap(t: PokedexTables): IntArray? =
    produceKeyedState(PokedexSource.cachedSpeciesMap(t), t) {
        if (value == null) {
            value = withContext(Dispatchers.IO) { PokedexSource.speciesFor(t, 1); PokedexSource.cachedSpeciesMap(t) }
        }
    }.value

/**
 * Base stats for SORT, read once per entry off the main thread, only while a stat sort is on. Entries the player hasn't
 * seen are left out: the list mustn't tell their stats before the game does.
 */
@Composable
private fun rememberDexStats(dex: PokedexState, nationals: List<Int>, needed: Boolean): Map<Int, List<Int>>? {
    val t = dex.tables
    val seen = nationals.filter { it in dex.seen }
    // The last read is kept: the list comes back from an entry in the same order at once, so its place holds.
    val kept = dexStatsKept?.takeIf { needed && it.tables === t && it.seen == seen }?.stats
    return produceKeyedState<Map<Int, List<Int>>?>(kept, t, seen, needed) {
        value = if (!needed) null else kept ?: withContext(Dispatchers.IO) {
            seen.mapNotNull { n -> PokedexSource.entry(t, n)?.let { n to it.baseStats } }.toMap()
        }.also { dexStatsKept = DexStatsKept(t, seen, it) }
    }.value
}

private class DexStatsKept(val tables: PokedexTables, val seen: List<Int>, val stats: Map<Int, List<Int>>)

/** [rememberDexStats]' last read, for the list and the entry page to share. Main thread only. */
private var dexStatsKept: DexStatsKept? = null

/** What the list shows: [entries] through the filters and SORT, [stats] while a stat sort is on, [loading] until they're read. */
private class DexList(val entries: List<Int>, val stats: Map<Int, List<Int>>?, val loading: Boolean)

@Composable
private fun rememberDexList(dex: PokedexState, ui: DexUiState, order: DexOrder, species: IntArray?, holdings: Map<Int, Int>?): DexList {
    val hiding = Spoilers.hiding
    val listed = if (hiding && (ui.name.isNotEmpty() || ui.letter != null)) {
        ui.entries(dex, order, species, holdings)
    } else {
        remember(dex, order, species, holdings, ui.filter, ui.type, ui.relation, ui.name, ui.letter) {
            ui.entries(dex, order, species, holdings)
        }
    }
    val sort = ui.sortFor(dex)
    val sorting = sort != DexSort.NUMBER
    val stats = rememberDexStats(dex, order.nationals, sorting)
    val sorted = remember(listed, sort, stats) {
        if (!sorting || stats == null) null else sortDex(listed, sort, stats::get)
    }
    return when {
        !sorting -> DexList(listed, null, loading = false)
        stats == null -> DexList(emptyList(), null, loading = true)
        else -> DexList(sorted!!, stats, loading = false)
    }
}

/**
 * The POKéDEX: every entry of the regional or National Dex with the save's
 * seen / caught marks, filterable, over the game backdrop. The left column is
 * the counts + filters (in the OPTION look), the right the numbered list; a
 * row opens its [PokedexEntryScreen].
 */
@Composable
fun PokedexScreen(
    dex: PokedexState, ui: DexUiState, modifier: Modifier = Modifier,
    /** Where the save keeps each species ([dexHoldings]), null where the boxes aren't read. */
    holdings: Map<Int, Int>? = null,
    guide: GuideTables? = null,
) {
    // This game's own file for ALL MY GAMES in the others, where reading its ROM alone wasn't enough.
    LaunchedEffect(dex.tables, guide) { CatchGames.source?.record { CatchIndex.of(guide, dex.tables) } }
    // Dense pages sized to Pixel Operator: a game font keeps its metrics here.
    val m = rememberGbaTextMetrics()
    val small = rememberGbaTextMetrics(1f)
    val national = ui.showsNational(dex)
    val order = rememberDexOrder(dex, national)
    val last = order.nationals.size
    val seen = dex.seen.count { it in order }
    val caught = dex.caught.count { it in order }
    val species = rememberSpeciesMap(dex.tables)
    val list = rememberDexList(dex, ui, order, species, holdings)
    val entries = list.entries
    // PARTY + PC only where the boxes are read; a pick kept from another game reads as ALL.
    val filters = DexFilter.entries.filter { it != DexFilter.HELD || holdings != null }
    val u = m.u
    var pickingType by remember { mutableStateOf(false) }
    /** The type picked, while its IS / HITS HARD / RESISTS list is up. */
    var pickingRelation by remember { mutableStateOf<String?>(null) }
    var pickingSort by remember { mutableStateOf(false) }
    var pickingLetter by remember { mutableStateOf(false) }
    val sort = ui.sortFor(dex)

    Box(modifier.fillMaxSize()) {
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (ui.typing && species != null) {
            // The grid spells the names the other filters leave: a key that would find nothing is dimmed.
            val names = ui.entries(dex, order, species, holdings, named = false).mapNotNull(dexVisibleNameOf(species, dex))
            val keys = remember(names) { dexNameKeys(names) }
            val live = remember(names, ui.name) { dexNameNextKeys(names, ui.name) }
            DexNameSearch(
                ui.name, keys, live, m, small,
                onQuery = { ui.name = it },
                onClose = { ui.typing = false },
                modifier = Modifier.fillMaxHeight().weight(0.36f),
            )
        } else Column(Modifier.fillMaxHeight().weight(0.36f), verticalArrangement = Arrangement.spacedBy(u * 4)) {
            OptionTitleWindow(tk("POKéDEX"), m)
            OptionListWindow(m, Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = u * 8, vertical = u * 4), verticalArrangement = Arrangement.spacedBy(u * 3)) {
                    CountLine(tr("SEEN"), seen, small)
                    CountLine(tr("OWNED"), caught, small)
                }
            }
            OptionListWindow(m, Modifier.fillMaxWidth().weight(1f)) {
                val counts = mapOf(
                    DexFilter.ALL to last,
                    DexFilter.CAUGHT to caught,
                    DexFilter.HELD to if (holdings == null || species == null) 0 else order.nationals.count { species.getOrElse(it) { 0 } in holdings },
                    DexFilter.SEEN to seen - caught,
                    DexFilter.UNSEEN to last - seen,
                )
                // TYPE, NAME and SORT are rows of the same list, which scrolls: as buttons they squeezed it away on a short screen.
                // TYPE says how the type is meant (IS FIRE, HITS FIRE HARD, RESISTS FIRE); NAME opens the letter grid in this column.
                OptionRows(
                    filters.map { f -> Triple<String, String?, () -> Unit>(f.label, "${counts[f]}", { ui.filter = f }) } + listOf(
                        Triple(ui.type?.let { tr(ui.relation.label, typeLabel(it)) } ?: (tr("TYPE") + ": " + tr("ALL")), null, { pickingType = true }),
                        Triple(tr("NAME") + ": " + (ui.letter?.toString() ?: ui.name.ifEmpty { tr("ALL") }), null, {
                            // Latin names get the letter grid; kana / Hangul would make it a key per character, so
                            // they get a pick-list of first letters. Decided on the whole dex, so it doesn't flip with the filters.
                            if (species != null) {
                                val names = order.nationals.mapNotNull(dexVisibleNameOf(species, dex))
                                if (dexNameKeysFitGrid(dexNameKeys(names))) { ui.letter = null; ui.typing = true }
                                else { pickingLetter = true }
                            }
                        }),
                        Triple(tr("SORT") + ": " + tr(sort.label), null, { pickingSort = true }),
                    ),
                    small,
                    Modifier.fillMaxSize(),
                    selected = filters.indexOf(ui.filter).coerceAtLeast(0),
                    labelWeight = 0.72f,
                )
            }
            // Two dexes, so a plain toggle (never more than two values per button).
            // Games with one dex (Gaia, Celia's hack) get no toggle.
            dex.tables.regionName?.let { region ->
                OptionButton(
                    if (national) tr("NATIONAL DEX") else tr("{0} DEX", region), small,
                    onClick = { ui.national = !national },
                    modifier = Modifier.fillMaxWidth(),
                    emphasis = true,
                )
            }
        }

        OptionListWindow(m, Modifier.fillMaxHeight().weight(0.64f)) {
            if (list.loading || entries.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    GbaText(if (list.loading) tr("LOADING") else tr("NONE"), OptionColors.muted, OptionColors.mutedShadow, m)
                }
            } else DenseText {
                // The list a font pixel smaller where there's room (the Thor): more entries on screen.
                val m = rememberGbaTextMetrics()
                // The D-pad starts on the entry last opened while it's in the list, else on the top row showing.
                val back = ui.lastOpened?.takeIf { it in entries }
                val top = entries.getOrNull(ui.list.firstVisibleItemIndex)
                LazyColumn(Modifier.fillMaxSize(), state = ui.list) {
                    items(entries.size, key = { entries[it] }) { i ->
                        val n = entries[i]
                        val id = species?.getOrNull(n) ?: 0
                        // SPOILERS on HIDE: an entry the game hasn't shown is "-----" with no picture, as in the game's own dex.
                        val hidden = Spoilers.hiding && !Spoilers.seenNational(n, id, dex)
                        DexRow(
                            order.number(n), if (hidden) 0 else id, n in dex.caught, n in dex.seen, m, small,
                            start = n == (back ?: top),
                            holding = holdingLabel(species?.getOrNull(n) ?: 0, n in dex.caught, holdings),
                            stat = list.stats?.get(n)?.let(sort::value), stripe = i % 2 == 1,
                        ) { ui.lastOpened = n; ui.open = n }
                    }
                }
            }
        }
    }
    if (pickingType && species != null) {
        val types = remember(dex.seen, species) { dex.seen.flatMap { n -> dexTypes(species.getOrElse(n) { 0 }) }.distinct().sortedBy(::typeLabel) }
        OptionSelector(
            tr("TYPE"), listOf<String?>(null) + types, ui.type, { it?.let(::typeLabel) ?: tr("ALL") }, m,
            // A type, then how it's meant.
            onPick = { pickingType = false; if (it == null) ui.type = null else pickingRelation = it },
            onDismiss = { pickingType = false },
        )
    }
    pickingRelation?.let { type ->
        OptionSelector(
            typeLabel(type), TypeRelation.entries, ui.relation.takeIf { ui.type == type } ?: TypeRelation.IS,
            { tr(it.label, typeLabel(type)) }, m,
            onPick = { ui.type = type; ui.relation = it; pickingRelation = null },
            onDismiss = { pickingRelation = null },
        )
    }
    if (pickingLetter && species != null) {
        val hiding = Spoilers.hiding
        val letters = remember(order, species, hiding, dex.seen) {
            order.nationals.filter { !hiding || Spoilers.seenNational(it, species.getOrElse(it) { 0 }, dex) }
                .mapNotNull { dexInitial(species.getOrElse(it) { 0 }) }.distinct().sorted()
        }
        OptionSelector(
            tr("NAME"), listOf<Char?>(null) + letters, ui.letter, { it?.toString() ?: tr("ALL") }, m,
            // One of NAME's two ways at a time: a letter picked here drops a name typed on the grid.
            onPick = { ui.letter = it; ui.name = ""; pickingLetter = false },
            onDismiss = { pickingLetter = false },
        )
    }
    if (pickingSort) {
        OptionSelector(
            tr("SORT"), DexSort.offered(dex.tables.gen1 != null), sort, { tr(it.label) }, m,
            onPick = { ui.sort = it; pickingSort = false },
            onDismiss = { pickingSort = false },
        )
    }
    }
}

/** Where a caught entry is, for its row: PARTY, BOX 3, or MISSING for one caught that's in neither (it evolved, or it's
 * gone). Null with nothing to say: not caught, or the boxes aren't read here. */
@Composable
private fun holdingLabel(species: Int, caught: Boolean, holdings: Map<Int, Int>?): String? {
    if (holdings == null || !caught || species <= 0) return null
    return when (val at = holdings[species]) {
        null -> tr("MISSING")
        DEX_IN_PARTY -> tr("PARTY")
        else -> tr("BOX {0}", at)
    }
}

@Composable
internal fun CountLine(label: String, value: Int, small: GbaTextMetrics) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        GbaText(label, OptionColors.label, OptionColors.labelShadow, small, Modifier.weight(1f))
        GbaText("$value", OptionColors.value, OptionColors.valueShadow, small)
    }
}

/** "● [icon] No.025 PIKACHU" - the ball marks a caught entry, a grey one a seen one.
 * [n] is the number in the dex being shown. */
@Composable
private fun DexRow(
    n: Int, species: Int, caught: Boolean, seen: Boolean,
    m: GbaTextMetrics, small: GbaTextMetrics,
    /** Where the D-pad starts in the list (the companion's window). */
    start: Boolean = false,
    /** Where the save keeps it ([holdingLabel]). */
    holding: String? = null,
    /** The stat the list is sorted by, drawn at the row's end; null = none. */
    stat: Int? = null,
    /** Every other row of the list, banded. */
    stripe: Boolean = false,
    onClick: () -> Unit,
) {
    val u = m.u
    val noRipple = remember { MutableInteractionSource() }
    // The D-pad's row (the companion's window) turns white, the OPTION lists' cursor.
    val focused by noRipple.collectIsFocusedAsState()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .focusStart(start)
            .fillMaxWidth()
            .height(u * 34)
            .background(if (focused) OptionColors.rowSelected else if (stripe) OptionColors.rowStripe else Color.Transparent)
            .drawBehind { drawRowDivider(OptionColors.divider, u.toPx(), 4 * u.toPx()) }
            .soundClickable(interactionSource = noRipple, indication = null, onClick = onClick)
            .padding(horizontal = u * 4),
    ) {
        DexMark(caught, seen, Modifier.size(u * 12))
        Spacer(Modifier.width(u * 4))
        Box(Modifier.size(u * 32).alpha(if (seen) 1f else 0.45f)) {
            if (species > 0) SpeciesPicture(species, spriteAsset("pokemon", species), size = u * 32, fit = true)
        }
        Spacer(Modifier.width(u * 6))
        GbaText(dexNo(n), OptionColors.muted, OptionColors.mutedShadow, small)
        Spacer(Modifier.width(u * 8))
        GbaText(
            if (species > 0) speciesName(species) else "-----",
            if (seen) OptionColors.label else OptionColors.muted,
            if (seen) OptionColors.labelShadow else OptionColors.mutedShadow,
            m, Modifier.weight(1f),
        )
        holding?.let { GbaText(it, OptionColors.muted, OptionColors.mutedShadow, small) }
        stat?.let {
            Spacer(Modifier.width(u * 6))
            GbaText("$it", OptionColors.value, OptionColors.valueShadow, m)
        }
    }
}

private fun dexNo(n: Int) = "No.${n.pad(3)}"

internal val caughtBall = mapOf(
    'K' to Color(0xFF202020), 'R' to Color(0xFFE83028), 'W' to Color.White, 'H' to Color(0xFFF8A8A0),
)
private val seenBall = mapOf(
    'K' to Color(0xFF8C8C94), 'R' to Color(0xFFC6C5C5), 'W' to Color(0xFFF0F0F0), 'H' to Color(0xFFE0E0E0),
)
// Dark mode: the seen-only ball as dim as the light one is faint, on the dark list.
private val seenBallNight = mapOf(
    'K' to Color(0xFF70778A), 'R' to Color(0xFF3E4552), 'W' to Color(0xFF4C5464), 'H' to Color(0xFF454C5A),
)

@Composable
internal fun DexMark(caught: Boolean, seen: Boolean, modifier: Modifier) {
    when {
        caught -> PixelArt(PixelIcons.pokeBall, caughtBall, modifier.semantics { contentDescription = tr("Caught") })
        seen -> PixelArt(PixelIcons.pokeBall, if (OptionColors.dark) seenBallNight else seenBall, modifier.semantics { contentDescription = tr("Seen") })
        else -> Spacer(modifier)
    }
}

/**
 * One dex page, filling the tab: the front sprite, number, name, category,
 * types, height / weight and footprint on the left; on the right, chips switch
 * between INFO (the dex text, base stats and abilities), EVOLVE, AREA and
 * MOVES ([DexSection], those the game's tables have) - all read from the ROM;
 * [guide] (the GUIDE's tables) feeds AREA and, for most games, MOVES. Up /
 * down step through the list as it's currently filtered; back returns to it.
 * [current] is passed in (not read from [DexUiState.open]) so the page stays
 * drawn while it animates out after Back.
 */
@Composable
fun PokedexEntryScreen(
    dex: PokedexState, ui: DexUiState, current: Int, modifier: Modifier = Modifier, guide: GuideTables? = null,
    /** Back's way out; null = back to the dex list. A party summary's jump comes back to that summary instead. */
    onBack: (() -> Unit)? = null,
    /** The list's [dexHoldings], so stepping through entries follows its PARTY + PC. */
    holdings: Map<Int, Int>? = null,
) {
    // Dense pages sized to Pixel Operator: a game font keeps its metrics here.
    val m = rememberGbaTextMetrics()
    val small = rememberGbaTextMetrics(1f)
    val order = rememberDexOrder(dex, ui.showsNational(dex))
    val speciesMap = rememberSpeciesMap(dex.tables)
    val entries = rememberDexList(dex, ui, order, speciesMap, holdings).entries
    val index = entries.indexOf(current)
    val step = { d: Int ->
        if (entries.isNotEmpty()) {
            val i = if (index < 0) 0 else (index + d + entries.size) % entries.size
            ui.open = entries[i]
        }
    }
    // Keep the list's scroll position on the entry being looked at.
    LaunchedEffect(index) { if (index >= 0) ui.list.scrollToItem((index - 3).coerceAtLeast(0)) }

    AbilityNoticeHost(m, modifier) { SummaryFrame(
        m, onBack = onBack ?: { ui.open = null },
        buttons = {
            NavButton(PixelIcons.arrowUp, tr("Previous entry"), MonGreen, MonGreenDark, entries.size > 1) { step(-1) }
            NavButton(PixelIcons.arrowDown, tr("Next entry"), MonGreen, MonGreenDark, entries.size > 1) { step(1) }
            if (index >= 0) {
                Spacer(Modifier.width(8.dp))
                BackdropText("${index + 1} / ${entries.size}", small)
            }
        },
    ) {
        AnimatedContent(
            targetState = current,
            transitionSpec = {
                val down = targetState > initialState
                ((fadeIn(tween(160)) + slideInVertically(tween(180)) { h -> if (down) h / 10 else -h / 10 }) togetherWith
                    fadeOut(tween(110))).unlessStill()
            },
            modifier = Modifier.fillMaxSize(),
            label = "dex-entry",
        ) { n ->
            // The page animating out keeps the form it showed: the state's is the next entry's already.
            val shown = remember { IntArray(1) }
            if (n == current) shown[0] = ui.form
            val form = shown[0]
            val entry by produceKeyedState(PokedexSource.cachedEntry(dex.tables, n, form), dex.tables, n, form) {
                if (value == null) value = withContext(Dispatchers.IO) { PokedexSource.entry(dex.tables, n, form) }
            }
            val id = entry?.species ?: form.takeIf { it > 0 } ?: speciesMap?.getOrNull(n) ?: 0
            // SPOILERS on HIDE: an entry the game hasn't shown keeps its page shut until SHOW IT.
            if (Spoilers.hiding && !Spoilers.seenNational(n, id, dex)) HiddenEntryPage(order.number(n), id, m, small)
            else EntryPage(n, order.number(n), entry, dex.tables, guide, n in dex.caught, n in dex.seen, m, small, ui, dex)
        }
    } }
}

/** SPOILERS on HIDE: the page of an entry the game hasn't shown - its number, "-----" and SHOW IT, which opens this one. */
@Composable
internal fun HiddenEntryPage(shownNo: Int, species: Int, m: GbaTextMetrics, small: GbaTextMetrics) {
    val u = m.u
    Column(
        Modifier.fillMaxSize().padding(u * 6), verticalArrangement = Arrangement.spacedBy(u * 6, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GbaText(dexNo(shownNo), OptionColors.value, OptionColors.valueShadow, small)
            Spacer(Modifier.width(u * 6))
            GbaText("-----", OptionColors.label, OptionColors.labelShadow, m)
        }
        GbaText(
            tr("You haven't seen this POKéMON yet."), OptionColors.muted, OptionColors.mutedShadow, small, maxLines = 2,
        )
        if (species > 0) OptionButton(tk("SHOW IT"), small, onClick = { Spoilers.reveal(Spoilers.monKey(species)) })
    }
}

@Composable
private fun EntryPage(
    n: Int, shownNo: Int, e: DexEntry?, t: PokedexTables, guide: GuideTables?, caught: Boolean, seen: Boolean,
    m: GbaTextMetrics, small: GbaTextMetrics, ui: DexUiState, dex: PokedexState,
) {
    val u = m.u
    val gap = u * 3
    val species = e?.species ?: 0
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(0.42f).fillMaxHeight().padding(end = gap), verticalArrangement = Arrangement.spacedBy(gap)) {
            val style = OptionColors.style
            Row(
                verticalAlignment = Alignment.CenterVertically,
                // A MENU STYLE: the number and name on the style's section strip, like the summary's name bar.
                modifier = if (style == null) Modifier else Modifier.fillMaxWidth()
                    .sectionBand(OptionColors.tint(style.sectionFill), u)
                    .padding(horizontal = u * 4, vertical = u * 2),
            ) {
                if (style == null) {
                    GbaText(dexNo(shownNo), OptionColors.value, OptionColors.valueShadow, small)
                    Spacer(Modifier.width(u * 6))
                    GbaText(if (species > 0) speciesName(species) else "-----", OptionColors.label, OptionColors.labelShadow, m, Modifier.weight(1f))
                } else {
                    GbaText(dexNo(shownNo), style.sectionText, style.sectionShadow, small)
                    Spacer(Modifier.width(u * 6))
                    GbaText(if (species > 0) speciesName(species) else "-----", style.sectionText, style.sectionShadow, m, Modifier.weight(1f))
                }
                DexMark(caught, seen, Modifier.size(u * 12))
            }
            // The sprite gets whatever height the text below and the SORT button leave it.
            Box(Modifier.fillMaxWidth().weight(1f)) {
                val sprite = rememberRomBitmap(t, species, PokedexSource::cachedFrontSprite, PokedexSource::frontSprite)
                val paper = OptionColors.spritePaper
                if (paper != null) {
                    // Dark mode on Gen 1: the picture on its own white card, padded inside the dark well.
                    Box(Modifier.fillMaxSize().clip(PixelRoundedShape(u * 4)).background(OptionColors.well).padding(u * 4)) {
                        PixelImage(sprite, 64, Modifier.fillMaxSize().clip(PixelRoundedShape(u * 3)).background(paper).padding(u * 4))
                    }
                } else {
                    PixelImage(sprite, 64, Modifier.fillMaxSize().clip(PixelRoundedShape(u * 4)).background(OptionColors.well))
                }
            }
            FormStrip(t, n, species, dex, u) { ui.form = it }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (t.footprints != 0L) {
                    val print = rememberRomBitmap(t, species, PokedexSource::cachedFootprint, PokedexSource::footprint)
                    PixelImage(print, 16, Modifier.size(u * 16))
                    Spacer(Modifier.width(u * 5))
                }
                // A narrow column (a short screen's, the RG DS): the category takes a second line rather than being cut.
                GbaText(e?.let { dexCategoryLine(t, it) } ?: "", OptionColors.label, OptionColors.labelShadow, small, maxLines = 2)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { e?.types?.forEach { TypeBadge(it) } }
            val height = @Composable { Stat(tr("HT"), e?.let { formatDexHeight(t, it) } ?: "", small) }
            val weight = @Composable { Stat(tr("WT"), e?.let { formatDexWeight(t, it) } ?: "", small) }
            // A short screen: HT over WT (side by side, the weight's unit was cut off), the sprite a line smaller.
            if (LocalShortCompanion.current) {
                height()
                weight()
            } else Row(verticalAlignment = Alignment.CenterVertically) {
                height()
                Spacer(Modifier.width(u * 10))
                weight()
            }
        }
        Separator(m, Modifier.fillMaxHeight(), vertical = true)
        val sections = remember(t, guide) { dexSections(t, guide) }
        val section = ui.section.takeIf { it in sections } ?: DexSection.INFO
        // MOVES' place in its list, kept while a move's page is open over it (a new entry starts at the top).
        val movesScroll = remember(species) { androidx.compose.foundation.lazy.LazyListState() }
        // Another entry (stepping, a form, an EVOLVE link): a move page left open on the last one doesn't come back later.
        LaunchedEffect(species) { if (ui.move?.species != species) { ui.move = null; ui.moveReturn = null } }
        Column(Modifier.weight(0.58f).fillMaxHeight().padding(start = gap + u * 2)) { DenseText {
            // The pages a font pixel smaller where there's room (the Thor): more of them on screen.
            val m = rememberGbaTextMetrics()
            if (sections.size > 1) {
                DexSectionChips(sections, section, small, eggMoves = t.gen1 == null) { ui.section = it; ui.move = null }
                Spacer(Modifier.height(u * 3))
            }
            val body = Modifier.fillMaxWidth().weight(1f)
            when {
                section == DexSection.EVOLVE -> Box(body) { DexEvolveSection(t, species, m, small, known = { no, id -> Spoilers.seenNational(no, id, dex) }) { no, id -> ui.openForm(no, id) } }
                section == DexSection.AREA -> Box(body) { DexAreaSection(t, guide, n, species, m, small, ui) }
                section == DexSection.MOVES -> Box(body) {
                    val opened = ui.move?.takeIf { it.species == species }
                    if (opened != null) DexMovePage(opened, m, small) { ui.moveReturn = opened; ui.move = null }
                    else DexMovesSection(
                        t, guide, species, m, small, knownLevel = Spoilers.knownLevel(species), scroll = movesScroll,
                        returnTo = ui.moveReturn, onReturned = { ui.moveReturn = null },
                    ) { ui.moveReturn = null; ui.move = it }
                }
                else -> DexInfoSection(e, t, small, m, body)
            }
        } }
    }
}

/**
 * The forms of dex number [n] (regional ones, Mega Evolutions...), an icon each under the picture, the one on show
 * ([species]) marked: a tap shows that one's page. Nothing for a Pokémon with one form. It scrolls sideways past the
 * column's width.
 */
@Composable
private fun FormStrip(t: PokedexTables, n: Int, species: Int, dex: PokedexState, u: Dp, onPick: (Int) -> Unit) {
    val found by produceKeyedState<DexForms?>(PokedexSource.cachedForms(t, n), t, n) {
        if (value == null) value = withContext(Dispatchers.IO) { PokedexSource.formsOf(t, n) }
    }
    val all = found ?: return
    val on = all.shown(species)
    // SPOILERS on HIDE: only the forms that count as seen. The Pokédex marks a number, not a form, so past the number's
    // own species a form counts only once the companion has read it or it was tapped open (seenNational with no number).
    val base = all.species.firstOrNull()
    val forms = all.species.filter {
        it == on || !Spoilers.hiding || Spoilers.seenNational(if (it == base) n else 0, it, dex)
    }
    if (forms.size < 2) return
    val at = forms.indexOf(on)
    val row = rememberLazyListState(at.coerceAtLeast(0))
    // A short screen (the RG DS): smaller, so the picture above keeps its scale.
    val icon = u * if (LocalShortCompanion.current) 24 else 32
    val mark = OptionColors.style?.let { OptionColors.tint(it.sectionFill) } ?: OptionColors.value
    // A link to another form of the same Pokémon (EVOLVE's): its icon brought on screen.
    LaunchedEffect(at) { if (at >= 0 && row.layoutInfo.visibleItemsInfo.none { it.index == at }) row.scrollToItem(at) }
    LazyRow(
        Modifier.fillMaxWidth().background(OptionColors.well, PixelRoundedShape(u * 4)).padding(u * 2), state = row,
        horizontalArrangement = Arrangement.spacedBy(u * 2),
    ) {
        items(forms.size, key = { forms[it] }) { i ->
            val id = forms[i]
            val source = remember { MutableInteractionSource() }
            val focused by source.collectIsFocusedAsState()
            val shape = PixelRoundedShape(u * 3)
            Box(
                Modifier
                    .gbaFocusRing(focused, shape)
                    .drawBehind {
                        val px = u.toPx()
                        if (id == on) drawPixelRoundFrame(mark, Offset.Zero, size, radius = 3 * px, width = 2 * px, step = px)
                    }
                    .soundClickable(interactionSource = source, indication = null) { onPick(id) }
                    .semantics { contentDescription = tr("{0}: form {1}", speciesName(id), i + 1); selected = id == on },
            ) { SpeciesPicture(id, spriteAsset("pokemon", id), size = icon, fit = true) }
        }
    }
}

/** INFO: the dex text, base stats, abilities (a tap says what they do: [abilityTap]), egg groups, gender and catch rate. */
@Composable
private fun DexInfoSection(e: DexEntry?, t: PokedexTables, small: GbaTextMetrics, m: GbaTextMetrics, modifier: Modifier) {
    val u = m.u
    // One D-pad stop that scrolls (the companion's window), as before. Abilities that can be tapped are stops of their
    // own after it: DOWN at its end moves onto the first, UP from that one goes back to the page.
    val scroll = rememberScrollState()
    val abilities = rememberAbilityTexts(e?.let { it.abilitiesShown().zip(it.abilityIds).distinctBy { a -> a.second } }.orEmpty(), t)
    val hidden = rememberAbilityTexts(listOfNotNull(e?.hiddenAbilityShown()?.let { it to e.hiddenAbilityId }), t)
    val innates = rememberAbilityTexts(e?.innates.orEmpty().map { it.shown() to it.id }, t)
    val page = remember { FocusRequester() }
    val firstAbility = remember { FocusRequester() }
    val toAbilities = abilities.isNotEmpty() || hidden.isNotEmpty()
    // The first tappable row: UP goes back to the page while it's a stop (it scrolls), else on as usual.
    val firstRow = Modifier.focusRequester(firstAbility)
        .focusProperties { up = if (scroll.canScrollBackward || scroll.canScrollForward) page else FocusRequester.Default }
    // A on the page itself does nothing: Compose's center key would go into it and press the first ability.
    var pageFocused by remember { mutableStateOf(false) }
    Column(
        modifier.focusRequester(page).focusProperties { if (toAbilities) down = firstAbility }
            .onFocusChanged { pageFocused = it.isFocused }
            .onPreviewKeyEvent { pageFocused && (it.key == Key.DirectionCenter || it.key == Key.Enter || it.key == Key.NumPadEnter) }
            .dpadScroll(scroll, RectangleShape, m.lineHeight * 3).verticalScroll(scroll),
        verticalArrangement = Arrangement.spacedBy(u * 2),
    ) {
        GbaText(e?.description ?: "", OptionColors.label, OptionColors.labelShadow, small, maxLines = 6)
        // A MENU STYLE: the summary's labelled sections (STATS, PROFILE) instead of plain lines.
        val style = OptionColors.style
        val section = @Composable { label: String ->
            if (style != null) StyledGroupTitle(label, small, first = false, style = style, modifier = Modifier)
            else Separator(m, Modifier.fillMaxWidth())
        }
        section(tk("STATS"))
        if (e != null) {
            BaseStats(e.baseStats, small)
            section(tk("PROFILE"))
            // Gen 1 has none of these: no abilities, eggs or genders (genderRatio -1).
            // Two names outrun a line in a wide game font (Polished Crystal's): one a line there.
            val wide = com.pokedaisy.app.companion.ui.theme.LocalGameFont.current != null
            if (e.abilities.isNotEmpty()) {
                InfoLine(tr("ABILITY"), e.abilitiesShown().joinToString(if (wide) "\n" else " / "), small, maxLines = if (wide) e.abilities.size else 1,
                    modifier = (if (abilities.isNotEmpty()) firstRow else Modifier).abilityTap(abilities))
            }
            e.hiddenAbilityShown()?.let {
                InfoLine(tr("HIDDEN|ability"), it, small, modifier = (if (abilities.isEmpty() && hidden.isNotEmpty()) firstRow else Modifier).abilityTap(hidden))
            }
            // SoulGold: the abilities all of the species have, each from its level.
            if (e.innates.isNotEmpty()) InfoLine(
                tr("INNATE|ability"), e.innates.joinToString("\n") { "${it.shown()} (${tr("Lv.{0}", it.level)})" }, small, maxLines = e.innates.size,
                modifier = Modifier.abilityTap(innates),
            )
            if (e.eggGroups.isNotEmpty()) InfoLine(tr("EGG GROUP"), e.eggGroups.joinToString(" / ") { dexCase(it) }, small)
            if (e.genderRatio >= 0) InfoLine(tr("GENDER"), genderLabel(e.genderRatio), small)
            InfoLine(tr("CATCH RATE"), "${e.catchRate}", small)
        }
    }
}

/** The shared caps tables (egg groups) in the game's casing: FireRed / Emerald
 * print them in capitals, Unbound in Title Case ("Water 1"). */
internal fun dexCase(s: String): String = when (activeGame) {
    GameKind.FIRERED, GameKind.EMERALD -> s
    else -> s.lowercase().split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
        .split('-').joinToString("-") { w -> w.replaceFirstChar { it.uppercase() } }
}

private val STAT_LABELS = listOf(tk("HP"), tk("ATTACK"), tk("DEFENSE"), tk("SP. ATK"), tk("SP. DEF"), tk("SPEED"))
/** Gen 1's five, in its own order: one SPECIAL for both. */
private val STAT_LABELS_GEN1 = listOf(tk("HP"), tk("ATTACK"), tk("DEFENSE"), tk("SPEED"), tk("SPECIAL"))

/** Base stats as labelled bars (255 = full), then their total. */
@Composable
internal fun BaseStats(stats: List<Int>, small: GbaTextMetrics) {
    val u = small.u
    // Room for "DEFENSE" in a fixed-width game font (Gen 1's 8px letters).
    val gameFont = com.pokedaisy.app.companion.ui.theme.LocalGameFont.current != null
    val labelU = if (gameFont) 64 else 58
    // And for three digits in it (a base stat of 100 or more read "1..." there).
    val valueU = if (gameFont) 28 else 22
    Column(verticalArrangement = Arrangement.spacedBy(u)) {
        stats.forEachIndexed { i, v ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                GbaText(tr((if (stats.size == 5) STAT_LABELS_GEN1 else STAT_LABELS)[i]), OptionColors.label, OptionColors.labelShadow, small, Modifier.width(u * labelU))
                GbaText("$v", OptionColors.value, OptionColors.valueShadow, small, Modifier.width(u * valueU))
                StatBar(v, Modifier.weight(1f).height(u * 6), u)
            }
        }
        Row {
            GbaText(tr("TOTAL"), OptionColors.label, OptionColors.labelShadow, small, Modifier.width(u * labelU))
            GbaText("${stats.sum()}", OptionColors.value, OptionColors.valueShadow, small)
        }
    }
}

@Composable
private fun StatBar(value: Int, modifier: Modifier, u: Dp) {
    val color = when {
        value < 50 -> Color(0xFFF08030)
        value < 80 -> Color(0xFFF8D030)
        value < 110 -> Color(0xFF78C850)
        else -> Color(0xFF40B8F8)
    }
    Box(
        modifier.drawBehind {
            val px = u.toPx()
            drawPixelRoundRect(OptionColors.frameDark, radius = 2 * px, step = px)
            val inner = Size(size.width - 2 * px, size.height - 2 * px)
            drawPixelRoundRect(Color(0xFF506858), Offset(px, px), inner, radius = px, step = px)
            val fill = floor(inner.width * (value / 255f).coerceIn(0f, 1f) / px) * px
            if (fill > 0) drawPixelRoundRect(color, Offset(px, px), Size(fill, inner.height), radius = px, step = px)
        },
    )
}

@Composable
internal fun InfoLine(label: String, value: String, small: GbaTextMetrics, maxLines: Int = 1, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.Top) {
        // A fixed-width game font (Gen 1's 8px letters) needs a wider label column.
        val wide = com.pokedaisy.app.companion.ui.theme.LocalGameFont.current != null
        GbaText(label, OptionColors.label, OptionColors.labelShadow, small, Modifier.width(small.u * if (wide) 92 else 80))
        GbaText(value, OptionColors.value, OptionColors.valueShadow, small, Modifier.weight(1f), maxLines = maxLines)
    }
}

internal fun genderLabel(ratio: Int): String = when (ratio) {
    255 -> tr("UNKNOWN")
    254 -> tr("♀ ONLY")
    0 -> tr("♂ ONLY")
    else -> {
        // The data is PERCENT_FEMALE(x) = x * 255 / 100 and every Gen 3 ratio
        // is a multiple of 12.5%: round back to it (31 -> 12.5%, not 12.1%).
        val female = (ratio * 100 / 255.0 / 12.5).roundToInt() * 125 // tenths of a percent
        "♂ ${pct(1000 - female)}%  ♀ ${pct(female)}%"
    }
}

private fun pct(tenths: Int) = if (tenths % 10 == 0) "${tenths / 10}" else "${tenths / 10}.${tenths % 10}"

@Composable
internal fun rememberRomBitmap(
    t: PokedexTables, species: Int,
    cached: (PokedexTables, Int) -> RomArt.Image?, load: (PokedexTables, Int) -> RomArt.Image?,
): ImageBitmap? =
    produceKeyedState(cached(t, species)?.imageBitmap(), t, species) {
        if (value == null && species > 0) value = withContext(Dispatchers.IO) { load(t, species)?.imageBitmap() }
    }.value

/**
 * [bitmap] ([srcPx] square) scaled by the largest whole number of screen
 * pixels per sprite pixel that fits, centered - pixel art stays crisp.
 */
@Composable
internal fun PixelImage(bitmap: ImageBitmap?, srcPx: Int, modifier: Modifier) {
    val density = LocalDensity.current
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val room = with(density) { minOf(maxWidth, maxHeight).toPx() }
        val scale = floor(room / srcPx).coerceAtLeast(1f)
        val side = with(density) { (srcPx * scale).toDp() }
        if (bitmap != null) {
            Image(
                bitmap, contentDescription = null,
                modifier = Modifier.size(side), filterQuality = FilterQuality.None,
            )
        }
    }
}
