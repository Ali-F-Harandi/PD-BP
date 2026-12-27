package com.pokedaisy.app.companion.ui

import com.pokedaisy.app.companion.data.pad
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.pokedaisy.app.companion.data.MoveView
import com.pokedaisy.app.companion.data.typeInText
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.unit.sp
import com.pokedaisy.app.companion.data.AreaKind
import com.pokedaisy.app.companion.data.CatchSpot
import com.pokedaisy.app.companion.data.DexDetails
import com.pokedaisy.app.companion.data.EvoLink
import com.pokedaisy.app.companion.data.EvoReq
import com.pokedaisy.app.companion.data.EvoTime
import com.pokedaisy.app.companion.data.GuideTables
import com.pokedaisy.app.companion.data.LevelMove
import com.pokedaisy.app.companion.data.PokedexSource
import com.pokedaisy.app.companion.data.PokedexTables
import com.pokedaisy.app.companion.data.OtherMoves
import com.pokedaisy.app.companion.data.TeachMove
import com.pokedaisy.app.companion.data.WildMethod
import com.pokedaisy.app.companion.data.activeTypeNames
import com.pokedaisy.app.companion.data.allAreaThings
import com.pokedaisy.app.companion.data.hasCatchSpots
import com.pokedaisy.app.companion.data.hasEvolutions
import com.pokedaisy.app.companion.data.hasLearnsets
import com.pokedaisy.app.companion.data.itemName
import com.pokedaisy.app.companion.data.sectionName
import com.pokedaisy.app.companion.data.lookupMove
import com.pokedaisy.app.companion.data.speciesName
import com.pokedaisy.app.companion.data.spriteAsset
import com.pokedaisy.app.companion.data.typeName
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.CatchGames
import com.pokedaisy.app.companion.NewFeatures
import com.pokedaisy.app.companion.data.CatchIndex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.pokedaisy.app.companion.ui.theme.gbaFocusRing
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import kotlinx.coroutines.IO

/*
 * The DEX page's sections past INFO (GitHub #28): EVOLVE (the whole family, both
 * ways, with each method in plain words), AREA (the maps whose wild tables hold
 * it, plus gifts / trades from the GUIDE's area data) and MOVES (level-up, then
 * TMs / HMs or the expansion games' teachable list). Data from [DexDetails].
 */

/** A section of the dex page; [label] is English (the chip translates it). */
enum class DexSection(val label: String) { INFO(tk("INFO|dex section")), EVOLVE(tk("EVOLVE")), AREA(tk("AREA")), MOVES(tk("MOVES|dex section")) }

/** The sections [t] / [g] have data for - INFO always. */
fun dexSections(t: PokedexTables, g: GuideTables?): List<DexSection> = buildList {
    add(DexSection.INFO)
    if (hasEvolutions(t)) add(DexSection.EVOLVE)
    // Without GuideTables (a DS game) the guide's own world lists its wild sets.
    if (hasAreas(g) || CatchGames.source != null) add(DexSection.AREA)
    if (hasLearnsets(t, g)) add(DexSection.MOVES)
}

/** The running game's own places: its wild headers, or its guide world's. */
private fun hasAreas(g: GuideTables?) = hasCatchSpots(g) || g == null && DexDetails.hasWorldSpots(CatchIndex.world())

/** The section switcher: one chip per section in the tab bar's look, the open one white. */
@Composable
internal fun DexSectionChips(sections: List<DexSection>, selected: DexSection, small: GbaTextMetrics, eggMoves: Boolean = false, onPick: (DexSection) -> Unit) =
    DexChips(sections, selected, { it.label }, small,
        badge = { if (eggMoves && it == DexSection.MOVES) NewFeatures.badge(NewFeatures.DEX_EGG_MOVES) else null }, onPick = onPick)

/** A row of chips, [label] in English. */
@Composable
internal fun <T> DexChips(choices: List<T>, selected: T, label: (T) -> String, small: GbaTextMetrics, badge: (T) -> String? = { null }, onPick: (T) -> Unit) {
    val u = small.u
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(u * 3)) {
        choices.forEach { s ->
            val on = s == selected
            val noRipple = remember { MutableInteractionSource() }
            val focused by noRipple.collectIsFocusedAsState()
            Box(
                Modifier
                    // Shared out by the words' lengths: EVOLVE got INFO's room and was cut off on a narrow screen (the RG DS).
                    .weight(tr(label(s)).length + (if (badge(s) != null) 7f else 2f))
                    // The D-pad's focus (the companion's window), flush inside the chip's 3u corner, like the tab bar's.
                    .gbaFocusRing(focused, if (modernButtons) androidx.compose.foundation.shape.RoundedCornerShape(BUTTON_CORNER) else PixelRoundedShape(u * 3))
                    .drawBehind {
                        if (modernButtons) { modernButton(ModernButtons.accent.takeIf { on }); return@drawBehind }
                        val px = u.toPx()
                        drawLayeredBox(OptionColors.chipLayers.inPx(px), if (on) OptionColors.tabSelectedFill else OptionColors.tabIdleFill, radius = 3 * px, twoTone = true)
                    }
                    .soundClickable(interactionSource = noRipple, indication = null) { onPick(s) }
                    .padding(vertical = u * 4, horizontal = u * 2)
                    .then(if (modernButtons) Modifier.padding(bottom = ModernButtons.lift) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (modernButtons) androidx.compose.runtime.CompositionLocalProvider(LocalButtonText provides true) {
                        GbaText(tr(label(s)), if (on) Color.White else ModernButtons.text, Color.Transparent, small)
                    } else GbaText(
                        tr(label(s)),
                        if (on) OptionColors.value else OptionColors.label,
                        if (on) OptionColors.valueShadow else OptionColors.labelShadow,
                        small, bold = gameBoldLabels(),
                    )
                    badge(s)?.let { OptionBadge(it, small, Modifier.padding(start = u * 4), fill = OptionColors.newBadge) }
                }
            }
        }
    }
}

// ---- EVOLVE ------------------------------------------------------------------

private class FamilyRow(val link: EvoLink, val fromNo: Int, val toNo: Int)

/**
 * The family, grouped by the Pokémon that evolves: its name, then a line per
 * evolution ("→ [icon] TO") over how (method + parameter). The open species
 * is in the value red; a tap on another opens its page ([onOpen], with its
 * dex number and species id: a regional form's family is its own).
 */
@Composable
internal fun DexEvolveSection(
    t: PokedexTables, species: Int, m: GbaTextMetrics, small: GbaTextMetrics,
    /** SPOILERS: whether a family member (dex number, species) has been seen; an unseen one is ??? while hiding. */
    known: (Int, Int) -> Boolean = { _, _ -> true },
    onOpen: (Int, Int) -> Unit,
) {
    val rows by produceKeyedState(DexDetails.cachedFamily(t, species)?.let { rowsOf(t, it) }, t, species) {
        if (value == null && species > 0) value = withContext(Dispatchers.IO) {
            DexDetails.family(t, species).orEmpty().let { rowsOf(t, it) }
        }
    }
    val list = rows
    when {
        list == null -> DexNote(tr("LOADING..."), small)
        list.isEmpty() -> DexNote(tr("Doesn't evolve."), small)
        else -> {
            val groups = remember(list) { list.groupBy { it.link.from }.toList() }
            LazyColumn(Modifier.fillMaxSize()) {
                items(groups.size) { i ->
                    val (from, links) = groups[i]
                    val u = small.u
                    Column(Modifier.fillMaxWidth().drawBehind { drawRowDivider(OptionColors.divider, u.toPx(), 0f) }.padding(vertical = u * 2)) {
                        FamilyMon(from, links.first().fromNo, species, m, onOpen, Modifier.fillMaxWidth(), known)
                        links.forEach { r ->
                            Row(Modifier.padding(start = u * 6), verticalAlignment = Alignment.CenterVertically) {
                                GbaText("→", OptionColors.muted, OptionColors.mutedShadow, small)
                                Spacer(Modifier.width(u * 3))
                                FamilyMon(r.link.to, r.toNo, species, small, onOpen, Modifier.weight(1f), known)
                            }
                            GbaText(evolutionHow(r.link.reqs), OptionColors.value, OptionColors.valueShadow, small, Modifier.padding(start = u * 18), maxLines = 3)
                        }
                    }
                }
            }
        }
    }
}

private fun rowsOf(t: PokedexTables, links: List<EvoLink>) =
    links.map { FamilyRow(it, PokedexSource.nationalOf(t, it.from), PokedexSource.nationalOf(t, it.to)) }

@Composable
private fun FamilyMon(
    species: Int, national: Int, current: Int, m: GbaTextMetrics, onOpen: (Int, Int) -> Unit, modifier: Modifier,
    known: (Int, Int) -> Boolean = { _, _ -> true },
) {
    val here = species == current
    // SPOILERS on HIDE: a family member the game hasn't shown is ???, no picture, no page to open.
    if (!here && com.pokedaisy.app.companion.Spoilers.hiding && !known(national, species)) {
        Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.size(m.lineHeight * 1.5f))
            Spacer(Modifier.width(m.u * 2))
            GbaText("???", OptionColors.muted, OptionColors.mutedShadow, m, Modifier.weight(1f))
        }
        return
    }
    val noRipple = remember { MutableInteractionSource() }
    val focused by noRipple.collectIsFocusedAsState()
    Row(
        // The D-pad's cursor (the companion's window): the white row.
        modifier.background(if (focused) OptionColors.rowSelected else Color.Transparent)
            .soundClickable(interactionSource = noRipple, indication = null, enabled = !here && national > 0) { onOpen(national, species) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SpeciesPicture(species, spriteAsset("pokemon", species), size = m.lineHeight * 1.5f, fit = true)
        Spacer(Modifier.width(m.u * 2))
        GbaText(
            speciesName(species),
            if (here) OptionColors.value else OptionColors.label,
            if (here) OptionColors.valueShadow else OptionColors.labelShadow,
            m, Modifier.weight(1f),
        )
    }
}

/** An evolution's requirements in plain words: "LV 16", "Use FIRE STONE", "Level up, high friendship, by day". */
fun evolutionHow(reqs: List<EvoReq>): String {
    val trade = reqs.any { it is EvoReq.TradeFor }
    return reqs.filterNot { trade && it == EvoReq.Trade }.joinToString(", ") { evoReqText(it) }.replaceFirstChar { it.uppercase() }
}

fun evoReqText(r: EvoReq): String = when (r) {
    is EvoReq.Level -> tr("LV {0}", r.level)
    EvoReq.LevelUp -> tr("Level up")
    EvoReq.Friendship -> tr("high friendship")
    is EvoReq.Time -> when (r.time) {
        EvoTime.MORNING -> tr("in the morning")
        EvoTime.DAY -> tr("by day")
        EvoTime.DUSK -> tr("at dusk")
        EvoTime.NIGHT -> tr("at night")
    }
    EvoReq.Trade -> tr("Trade")
    is EvoReq.TradeFor -> tr("Trade for {0}", speciesName(r.species))
    is EvoReq.UseItem -> tr("Use {0}", itemName(r.item))
    is EvoReq.Hold -> tr("holding {0}", itemName(r.item))
    is EvoReq.Gender -> if (r.female) "♀" else "♂"
    is EvoReq.Stats -> when {
        r.cmp > 0 -> tr("ATTACK > DEFENSE")
        r.cmp < 0 -> tr("ATTACK < DEFENSE")
        else -> tr("ATTACK = DEFENSE")
    }
    EvoReq.Random -> tr("by chance (personality)")
    is EvoReq.Beauty -> tr("BEAUTY {0}+", r.min)
    is EvoReq.KnowsMove -> tr("knows {0}", lookupMove(r.move).name)
    is EvoReq.KnowsMoveType -> tr("knows a {0} move", typeInText(typeName(r.type)))
    is EvoReq.SpeciesInParty -> tr("{0} in the party", speciesName(r.species))
    is EvoReq.TypeInParty -> tr("a {0} type in the party", typeInText(typeName(r.type)))
    EvoReq.DarkInParty -> tr("a {0} type in the party", activeTypeNames.values.firstOrNull { it.equals("DARK", ignoreCase = true) } ?: "DARK")
    is EvoReq.AtPlace -> tr("at {0}", placeName(r.mapsec))
    EvoReq.SomePlace -> tr("at a special place")
    is EvoReq.Weather -> when (r.kind) {
        EvoReq.WEATHER_RAIN -> tr("in the rain")
        EvoReq.WEATHER_FOG -> tr("in fog")
        EvoReq.WEATHER_RAIN_OR_FOG -> tr("in rain or fog")
        else -> tr("in a certain weather")
    }
    is EvoReq.Nature -> when {
        r.kind > 0 -> tr("an amped nature")
        r.kind < 0 -> tr("a low-key nature")
        else -> tr("a certain nature")
    }
    is EvoReq.Crits -> if (r.count > 0) tr("{0} critical hits in one battle", r.count) else tr("critical hits in one battle")
    is EvoReq.HpLost -> tr("{0}+ HP lost", r.hp)
    is EvoReq.Recoil -> tr("{0}+ recoil damage taken", r.hp)
    is EvoReq.Scroll -> if (r.dark) tr("Scroll of Darkness") else tr("Scroll of Waters")
    is EvoReq.Steps -> tr("walk {0} steps", r.steps)
    is EvoReq.BagCount -> tr("{0} {1} in the bag", r.count, itemName(r.item))
    is EvoReq.Defeat -> if (r.species > 0) tr("defeat {0} {1} holding {2}", r.count, speciesName(r.species), itemName(r.item))
        else tr("defeat {0} holding {1}", r.count, itemName(r.item))
    is EvoReq.UsedMove -> tr("use {0} {1} times", lookupMove(r.move).name, r.times)
    is EvoReq.Region -> (if (r.not) tr("outside {0}", regionName(r.region)) else tr("in {0}", regionName(r.region)))
    is EvoReq.Hours -> "${r.from.pad(2)}:00-${r.to.pad(2)}:00"
    EvoReq.Spin -> tr("Spin around")
    EvoReq.AfterBattle -> tr("After a battle")
    EvoReq.InBattle -> tr("in battle")
    EvoReq.OverworldTrigger -> tr("Special spot")
    EvoReq.SpareSlot -> tr("a free slot and a POKé BALL")
    is EvoReq.SplitFrom -> tr("When it becomes {0}", speciesName(r.species))
    EvoReq.Special -> tr("Special condition")
}

/** expansion's enum Region - the games' own words, so not translated. */
private fun regionName(id: Int): String =
    listOf("", "KANTO", "JOHTO", "HOENN", "SINNOH", "UNOVA", "KALOS", "ALOLA", "GALAR", "HISUI", "PALDEA").getOrNull(id)?.takeIf { it.isNotEmpty() } ?: "?"

/** A region map section's name, as the MAP tab has it ("MAP 3.43" for a map with no section table). */
private fun placeName(mapsec: Int): String =
    if (mapsec < 0) tr("MAP {0}", "${(-1 - mapsec) shr 8}.${(-1 - mapsec) and 0xFF}")
    else placeText(sectionName(mapsec)).ifBlank { tr("AREA {0}", mapsec) }

// ---- AREA --------------------------------------------------------------------

private class AreaPlace(val name: String, val lines: List<Pair<String, String>>)

/**
 * Where it's met: one block per map section, a line per method ("GRASS / CAVE
 * LV 2-5 50%", with the times of day when it's only out at some), then gifts,
 * eggs and trades from the GUIDE's area data.
 */
@Composable
internal fun DexAreaSection(t: PokedexTables, g: GuideTables?, national: Int, species: Int, m: GbaTextMetrics, small: GbaTextMetrics, ui: DexUiState) {
    if (CatchGames.source == null) return DexGameArea(g, species, m, small)
    val here = remember(g) { hasAreas(g) }
    val all = ui.allGames || !here
    Column(Modifier.fillMaxSize()) {
        // A game with no places of its own has only the other games' to show.
        if (here) DexChips(listOf(false, true), all, { if (it) tk("ALL MY GAMES") else tk("THIS GAME") }, small,
            badge = { if (it) NewFeatures.badge(NewFeatures.DEX_ALL_GAMES) else null }) { ui.allGames = it }
        else GbaText(tr("ALL MY GAMES"), OptionColors.muted, OptionColors.mutedShadow, small)
        Spacer(Modifier.height(small.u * 3))
        Box(Modifier.fillMaxWidth().weight(1f)) { if (all) DexAllGames(t, national, m, small) else DexGameArea(g, species, m, small) }
    }
}

@Composable
private fun DexGameArea(g: GuideTables?, species: Int, m: GbaTextMetrics, small: GbaTextMetrics) {
    val game = com.pokedaisy.app.companion.data.activeGame
    val world = if (g == null) CatchIndex.world() else null
    val spots by produceKeyedState(if (g != null) DexDetails.cachedCatchSpots(g, species) else world?.let { DexDetails.cachedWorldSpots(it, game, species) }, g, world, species) {
        if (value == null && species > 0) value = withContext(Dispatchers.IO) {
            if (g != null) DexDetails.catchSpots(g, species).orEmpty() else world?.let { DexDetails.worldCatchSpots(it, game, species) }.orEmpty()
        }
    }
    val list = spots
    if (list == null) {
        DexNote(tr("Reading the map..."), small)
        return
    }
    val places = remember(list, species, g) { areaPlaces(list, com.pokedaisy.app.companion.data.guideId(game, g), g == null, species) }
    if (places.isEmpty()) {
        DexNote(tr("Not found in the wild."), small)
        return
    }
    // Nothing to tap: one D-pad stop that scrolls (the companion's window).
    val scroll = rememberLazyListState()
    LazyColumn(Modifier.fillMaxSize().dpadScroll(scroll, RectangleShape, small.lineHeight * 3), state = scroll, verticalArrangement = Arrangement.spacedBy(small.u * 2)) {
        items(places.size) { i ->
            val p = places[i]
            Column(Modifier.fillMaxWidth().drawBehind { drawRowDivider(OptionColors.divider, small.u.toPx(), 0f) }.padding(bottom = small.u * 3)) {
                GbaText(p.name, OptionColors.label, OptionColors.labelShadow, m)
                p.lines.forEach { (what, detail) ->
                    Row(Modifier.padding(start = small.u * 6), verticalAlignment = Alignment.CenterVertically) {
                        GbaText(what, OptionColors.label, OptionColors.labelShadow, small, Modifier.weight(1f))
                        GbaText(detail, OptionColors.value, OptionColors.valueShadow, small)
                    }
                }
            }
        }
    }
}

internal fun levelsLabel(min: Int, max: Int): String = if (min == max) tr("LV {0}", min) else tr("LV {0}", "$min-$max")

/** " MORNING/DAY": the times a Pokémon is out, "" for all of them. */
internal fun timesLabel(times: Int): String = if (times == 0) "" else " " + listOf(tr("MORNING"), tr("DAY"), tr("EVENING"), tr("NIGHT"))
    .filterIndexed { i, _ -> times shr i and 1 != 0 }.joinToString("/")

/** [byPlace]: the spots' sections are the area data's places (a guide world's: [areaSectionName]). */
private fun areaPlaces(spots: List<CatchSpot>, guide: com.pokedaisy.app.companion.data.GuideId?, byPlace: Boolean, species: Int): List<AreaPlace> {
    // Map section -> its lines, in the wild headers' order (roughly the story's), then the area data's.
    val lines = LinkedHashMap<Int, MutableList<Pair<String, String>>>()
    spots.forEach { lines.getOrPut(it.mapsec) { ArrayList() } }
    for (s in spots.sortedBy { it.method.ordinal }) {
        lines.getOrPut(s.mapsec) { ArrayList() }
            .add(methodLabel(s.method) + timesLabel(s.times) to "${levelsLabel(s.minLevel, s.maxLevel)}  ${s.percent}%")
    }
    // Gifts, eggs and in-game trades for this species, from the GUIDE's per-area data.
    for ((sec, things) in guide?.let { allAreaThings(it) }.orEmpty()) {
        for (th in things) {
            if (th.id != species || th.kind !in setOf(AreaKind.MON, AreaKind.EGG, AreaKind.TRADE)) continue
            val what = when (th.kind) {
                AreaKind.EGG -> tr("AN EGG")
                AreaKind.TRADE -> tr("TRADE FOR {0}", speciesName(th.wants))
                else -> tr("GIFT")
            }
            lines.getOrPut(sec) { ArrayList() }.add(what to th.where)
        }
    }
    return lines.map { (sec, l) ->
        val name = if (byPlace) com.pokedaisy.app.companion.data.areaSectionName(com.pokedaisy.app.companion.data.activeGame, sec) ?: placeName(sec) else placeName(sec)
        AreaPlace(name.uppercase(), l)
    }
}

internal fun methodLabel(m: WildMethod): String = when (m) {
    WildMethod.GRASS -> tr("GRASS / CAVE")
    WildMethod.SURF -> tr("SURFING")
    WildMethod.ROCK_SMASH -> tr("ROCK SMASH")
    WildMethod.OLD_ROD -> tr("OLD ROD")
    WildMethod.GOOD_ROD -> tr("GOOD ROD")
    WildMethod.SUPER_ROD -> tr("SUPER ROD")
    WildMethod.SAND -> tr("SAND")
    WildMethod.HEADBUTT -> tr("HEADBUTT")
    WildMethod.HEADBUTT_RARE -> tr("HEADBUTT (RARE TREES)")
}

// ---- MOVES -------------------------------------------------------------------

private class DexMoves(val levelUp: List<LevelMove>, val teach: List<TeachMove>?, val other: OtherMoves)

/** A move opened from the DEX's MOVES list: the entry's [species], the move and how it's learned there ([label]: LV 13,
 * TM24), so BACK finds the row again. */
data class DexMoveOpen(val species: Int, val move: Int, val label: String)

/**
 * LEVEL UP (level, move, type), then TM / HM - or the expansion games' TM / TUTOR list, by name - the original games' MOVE
 * TUTORS and the EGG MOVES. A tap on a move opens
 * its page ([onOpen]: [DexMovePage]); every row is a D-pad stop (the companion's window), white while focused. [scroll]
 * is kept by the entry, so the list comes back where it was; [returnTo] is the row a closed move page was opened from,
 * which takes the focus back.
 */
@Composable
internal fun DexMovesSection(
    t: PokedexTables, g: GuideTables?, species: Int, m: GbaTextMetrics, small: GbaTextMetrics,
    /** SPOILERS: the player's best level of it ([com.pokedaisy.app.companion.Spoilers.knownLevel]); moves past it are ???. */
    knownLevel: Int = 0,
    scroll: LazyListState = rememberLazyListState(),
    returnTo: DexMoveOpen? = null,
    /** [returnTo]'s row has taken the focus back: done. */
    onReturned: () -> Unit = {},
    onOpen: ((DexMoveOpen) -> Unit)? = null,
) {
    val moves by produceKeyedState(
        DexDetails.cachedLevelUp(t, g, species)?.let { lu ->
            DexDetails.cachedOtherMoves(t, g, species)?.let { DexMoves(lu, DexDetails.cachedTeachable(t, g, species), it) }
        }?.takeIf { it.teach != null || !DexDetails.hasTeachable(t) },
        t, g, species,
    ) {
        if (value == null && species > 0) value = withContext(Dispatchers.IO) {
            DexMoves(DexDetails.levelUp(t, g, species).orEmpty(), DexDetails.teachable(t, g, species), DexDetails.otherMoves(t, g, species))
        }
    }
    val mv = moves
    if (mv == null) {
        DexNote(tr("LOADING..."), small)
        return
    }
    val expansionList = mv.teach?.all { it.label.isEmpty() } == true
    val teach = mv.teach?.let { list -> if (expansionList) list.sortedBy { lookupMove(it.move).name } else list }
    fun open(move: Int, label: String) = onOpen?.let { { it(DexMoveOpen(species, move, label)) } }
    fun back(move: Int, label: String) = returnTo?.takeIf { it.species == species && it.move == move && it.label == label } != null
    // Rows to tap: each a D-pad stop. Without them (nothing opens), one stop that scrolls, as before.
    LazyColumn(Modifier.fillMaxSize().then(if (onOpen == null) Modifier.dpadScroll(scroll, RectangleShape, small.lineHeight * 3) else Modifier), state = scroll) {
        header(tr("LEVEL UP"), small)
        if (mv.levelUp.isEmpty()) item { DexNote(tr("NONE"), small) }
        items(mv.levelUp) { lm ->
            val label = if (lm.level == 0) tr("EVO.") else tr("LV {0}", lm.level)
            // SPOILERS on HIDE: a move still to come is ???; a tap shows that one.
            if (com.pokedaisy.app.companion.Spoilers.moveAhead(species, lm.level, lm.move, knownLevel)) {
                HiddenMoveLine(label, small) { com.pokedaisy.app.companion.Spoilers.reveal(com.pokedaisy.app.companion.Spoilers.moveKey(species, lm.level, lm.move)) }
            } else MoveLine(label, lm.move, small, back(lm.move, label), onReturned, open(lm.move, label))
        }
        when {
            teach == null -> item { DexNote(tr("This game's TMs aren't read yet: level-up moves only."), small, Modifier.padding(top = small.u * 6)) }
            else -> {
                header(if (expansionList) tr("TM / TUTOR") else tr("TM / HM"), small)
                if (teach.isEmpty()) item { DexNote(tr("NONE"), small) }
                items(teach) { tm -> MoveLine(tm.label, tm.move, small, back(tm.move, tm.label), onReturned, open(tm.move, tm.label)) }
            }
        }
        // The original games' tutors, then what it can hatch with: each its own list, where the game's are read.
        fun others(title: String, label: String, list: List<Int>?) {
            if (list == null) return
            header(title, small)
            if (list.isEmpty()) item { DexNote(tr("NONE"), small) }
            items(list) { move -> MoveLine(label, move, small, back(move, label), onReturned, open(move, label)) }
        }
        others(tr("MOVE TUTORS"), tr("TUTOR"), mv.other.tutors)
        others(tr("EGG MOVES"), tr("EGG"), mv.other.eggs)
    }
}

/**
 * The DEX's page for one move ([open], tapped in MOVES): the summary's move panel ([MoveFacts]) for the move itself, its
 * PP the move's own, with how this Pokémon learns it. Its heading and BACK go back to the list.
 */
@Composable
internal fun DexMovePage(open: DexMoveOpen, m: GbaTextMetrics, small: GbaTextMetrics, onBack: () -> Unit) {
    CompanionBackHandler(onBack = onBack)
    val info = lookupMove(open.move)
    val mv = MoveView(info.name, typeName(info.type), 0, info.power, id = open.move)
    MoveFacts(mv, m, small, Modifier.fillMaxSize(), ownPp = false, learned = open.label.takeIf { it.isNotEmpty() }, onBack = onBack)
}

private fun LazyListScope.header(text: String, small: GbaTextMetrics) = item {
    OptionColors.style?.let { style -> StyledGroupTitle(text, small, first = false, style = style, modifier = Modifier.padding(bottom = small.u * 2)); return@item }
    GbaText(text, OptionColors.muted, OptionColors.mutedShadow, small, Modifier.padding(top = small.u * 4, bottom = small.u * 2))
}

/** A move in the list: a tap opens its page ([onClick], null = plain). White while the D-pad is on it; [refocus] takes
 * the focus back (the row a move page was opened from). */
@Composable
private fun MoveLine(
    label: String, move: Int, small: GbaTextMetrics, refocus: Boolean = false, onRefocused: () -> Unit = {}, onClick: (() -> Unit)? = null,
) {
    val u = small.u
    val info = lookupMove(move)
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val focus = remember { FocusRequester() }
    if (refocus && onClick != null) LaunchedEffect(Unit) {
        runCatching { focus.requestFocus() }
        onRefocused()
    }
    Row(
        Modifier.fillMaxWidth()
            .background(if (focused) OptionColors.rowSelected else Color.Transparent)
            .drawBehind { drawRowDivider(OptionColors.divider, u.toPx(), 0f) }
            .then(if (onClick != null) Modifier.focusRequester(focus).soundClickable(interactionSource = source, indication = null, onClick = onClick) else Modifier)
            .padding(vertical = u * 2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 40 GBA pixels, as wide again as a game's font is drawn larger (Gen 1's 9/7): "LV 13" kept off the name.
        val labelWidth = u * 40 * com.pokedaisy.app.companion.ui.theme.LocalGameTextScale.current
        if (label.isNotEmpty()) GbaText(label, OptionColors.value, OptionColors.valueShadow, small, Modifier.width(labelWidth))
        GbaText(info.name, OptionColors.label, OptionColors.labelShadow, small, Modifier.weight(1f))
        typeName(info.type).takeIf { it.isNotEmpty() }?.let { TypeBadge(it, fontSize = 11.sp) }
    }
}

/** A move still to come (SPOILERS on HIDE): its level and ???, a tap shows it. White while the D-pad is on it. */
@Composable
private fun HiddenMoveLine(label: String, small: GbaTextMetrics, onShow: () -> Unit) {
    val u = small.u
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    Row(
        Modifier.fillMaxWidth()
            .background(if (focused) OptionColors.rowSelected else Color.Transparent)
            .drawBehind { drawRowDivider(OptionColors.divider, u.toPx(), 0f) }
            .soundClickable(interactionSource = source, indication = null, onClick = onShow)
            .padding(vertical = u * 2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GbaText(label, OptionColors.value, OptionColors.valueShadow, small, Modifier.width(u * 40))
        GbaText("???", OptionColors.muted, OptionColors.mutedShadow, small, Modifier.weight(1f))
        GbaText(tr("SHOW"), OptionColors.muted, OptionColors.mutedShadow, small)
    }
}

@Composable
internal fun DexNote(text: String, small: GbaTextMetrics, modifier: Modifier = Modifier) {
    GbaText(text, OptionColors.muted, OptionColors.mutedShadow, small, modifier.padding(top = small.u * 2), maxLines = 3)
}
