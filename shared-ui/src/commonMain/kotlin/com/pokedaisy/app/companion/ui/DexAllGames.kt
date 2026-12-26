package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import com.pokedaisy.app.companion.CatchGame
import com.pokedaisy.app.companion.CatchGames
import com.pokedaisy.app.companion.data.AreaKind
import com.pokedaisy.app.companion.data.CatchFiles
import com.pokedaisy.app.companion.data.CatchIndex
import com.pokedaisy.app.companion.data.PokedexSource
import com.pokedaisy.app.companion.data.PokedexTables
import com.pokedaisy.app.companion.data.speciesName
import com.pokedaisy.app.companion.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

/** A game that has the Pokémon: its places, the likeliest first ([bestFirst]). */
internal class GameSpots(val game: CatchGame, val spots: List<Pair<CatchIndex.Spot, Boolean>>)

/** The wild places by their odds, then the gifts, eggs and trades; another form's after the usual one's. */
internal fun bestFirst(mons: List<CatchIndex.Mon>): List<Pair<CatchIndex.Spot, Boolean>> =
    mons.flatMap { m -> m.spots.map { it to m.form } }
        .sortedWith(compareBy({ it.second }, { it.first.method == null }, { -it.first.percent }))

/**
 * AREA > ALL MY GAMES: which of the player's games have dex number [national], and where, from the files [CatchGames]
 * keeps. A row a game with its likeliest place; a tap opens the rest. SPOILERS on HIDE: the places wait for the tap too,
 * they're other games' maps.
 */
@Composable
internal fun DexAllGames(t: PokedexTables, national: Int, m: GbaTextMetrics, small: GbaTextMetrics) {
    val source = CatchGames.source ?: return
    DisposableEffect(source) { source.open(); onDispose { source.close() } }
    val state by source.state.collectAsState()
    var found by remember(national) { mutableStateOf<List<GameSpots>?>(null) }
    var opened by remember(national) { mutableStateOf<String?>(null) }
    // Each game's file once a Pokémon: the list grows while the rest are read.
    val kept = remember(national) { HashMap<okio.Path, GameSpots?>() }
    LaunchedEffect(state, national) {
        found = withContext(Dispatchers.IO) {
            val name = speciesName(PokedexSource.speciesFor(t, national))
            val own = CatchIndex.ownPokemonOf(t)
            state.games.filter { it.read }.mapNotNull { g ->
                kept.getOrPut(g.file) {
                    CatchFiles.find(g.file, national, name, own)?.let(::bestFirst)?.takeIf { it.isNotEmpty() }?.let { GameSpots(g, it) }
                }
            }
        }
    }
    val list = found ?: return DexNote(tr("LOADING..."), small)
    val hiding = com.pokedaisy.app.companion.Spoilers.hiding
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(small.u * 2)) {
        if (state.reading > 0) item { DexNote(tr("Reading your games: {0} left", state.reading), small) }
        items(list.size, key = { list[it].game.file.toString() }) { i ->
            val g = list[i]
            val key = g.game.file.toString()
            val open = opened == key
            Column(
                Modifier.fillMaxWidth()
                    .drawBehind { drawRowDivider(OptionColors.divider, small.u.toPx(), 0f) }
                    .soundClickable { opened = if (open) null else key }
                    .padding(bottom = small.u * 3),
            ) {
                GbaText(g.game.title, OptionColors.label, OptionColors.labelShadow, m, maxLines = if (open) 3 else 1)
                val shown = if (open) g.spots else if (hiding) emptyList() else g.spots.take(1)
                shown.forEach { (s, form) -> SpotLine(s, form, small) }
                val more = g.spots.size - shown.size
                if (!open && more > 0) GbaText(
                    if (hiding) tr("Tap to show where") else tr("{0} more", more),
                    OptionColors.muted, OptionColors.mutedShadow, small, Modifier.padding(start = small.u * 6),
                )
            }
        }
        item {
            val without = state.games.count { it.read } - list.size
            Column {
                if (list.isEmpty() && state.reading == 0) DexNote(tr("None of your games have it."), small)
                else if (without > 0 && state.reading == 0) DexNote(tr("Not in your other games: {0}", without), small)
                val unknown = state.games.count { !it.read } - state.reading
                if (unknown > 0) DexNote(if (state.whenPlayed) tr("Not added yet: {0}. Open a game's DEX once to add it.", unknown) else tr("Games with no places known: {0}", unknown), small)
            }
        }
    }
}

/** "ROUTE 102" with its method, levels and odds under it. */
@Composable
private fun SpotLine(s: CatchIndex.Spot, form: Boolean, small: GbaTextMetrics) {
    val what = s.method?.let { methodLabel(it) + timesLabel(s.times) } ?: when (s.gift) {
        AreaKind.EGG -> tr("AN EGG")
        AreaKind.TRADE -> tr("TRADE")
        else -> tr("GIFT")
    }
    Column(Modifier.fillMaxWidth().padding(start = small.u * 6)) {
        GbaText(placeText(CatchIndex.placeName(s.place)).uppercase() + if (form) " (${tr("ANOTHER FORM")})" else "", OptionColors.value, OptionColors.valueShadow, small)
        Row(verticalAlignment = Alignment.CenterVertically) {
            GbaText(what, OptionColors.label, OptionColors.labelShadow, small, Modifier.weight(1f))
            if (s.method != null) GbaText("${levelsLabel(s.minLevel, s.maxLevel)}  ${s.percent}%", OptionColors.label, OptionColors.labelShadow, small)
        }
    }
}
