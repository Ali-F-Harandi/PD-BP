package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.companion.data.save.LivingDex
import com.pokedaisy.app.companion.data.save.SaveCollection
import com.pokedaisy.app.companion.data.save.VaultSide
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

/** A species' sprite by its National number, from whichever of the player's ROMs has it, or null. Blocking: off the UI thread. */
fun interface DexIcons { fun load(national: Int): ImageBitmap? }

/** [DexIcons] out of the games read here: the newest generation's first, which knows the most of them; never a ROM hack's. */
fun dexIcons(from: List<Pair<VaultSide, MonIconLoader>>): DexIcons {
    val retail = from.filter { (side, _) -> ':' !in side.save.facts.family }.sortedByDescending { it.first.save.facts.generation }
    return DexIcons { n -> retail.firstNotNullOfOrNull { (side, loader) -> speciesAt(side, n)?.let { loader.load(it, false) } } }
}

/**
 * LIVING DEX on screen: one region's species at a time, the ones that live in a save or the Vault in colour, the missing as
 * shadows. A tap says where each one is. [where]: the line for that. [named] false (a player hiding spoilers): a missing
 * one is its number alone.
 */
class LivingDexState(val dex: LivingDex, val where: (SaveCollection.Entry) -> String, val named: Boolean = true) {
    enum class Show { ALL, MISSING, CAUGHT }

    var region by mutableStateOf(dex.regions.first())
    var show by mutableStateOf(Show.ALL)
    /** Only a shiny one counts. */
    var shiny by mutableStateOf(false)
    var pickingRegion by mutableStateOf(false)
    var pickingShow by mutableStateOf(false)
    /** The species whose window is up. */
    var picked by mutableStateOf<Int?>(null)

    fun shown(): List<Int> = region.numbers.filter { n ->
        when (show) { Show.ALL -> true; Show.MISSING -> !dex.has(n, shiny); Show.CAUGHT -> dex.has(n, shiny) }
    }

    /** BACK: the window up closed; false when there was none. */
    fun back(): Boolean = when {
        picked != null -> { picked = null; true }
        pickingRegion || pickingShow -> { pickingRegion = false; pickingShow = false; true }
        else -> false
    }
}

@Composable
fun LivingDexScreen(
    state: LivingDexState, m: GbaTextMetrics, onBack: () -> Unit,
    icon: @Composable (SaveCollection.Entry, Dp) -> Unit, shadows: DexIcons?, onPick: (SaveCollection.Entry) -> Unit,
) {
    val dex = state.dex
    val small = rememberGbaTextMetrics(textScale = 1f)
    val cell = rememberGbaTextMetrics(textScale = 0.8f)
    val shown = state.shown()
    val have = if (state.shiny) dex.regions.sumOf { dex.count(it, shiny = true) } else dex.count
    Box(Modifier.fillMaxSize()) {
        AppBackdrop()
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            ToolHeader(tk("LIVING DEX"), "COLLECTION", m, trailing = "$have / ${dex.total}", onBack = onBack)
            Spacer(Modifier.height(m.u * 4))
            Row(horizontalArrangement = Arrangement.spacedBy(m.u * 4), verticalAlignment = Alignment.CenterVertically) {
                OptionButton(
                    "${regionLabel(state.region)}  ${dex.count(state.region, state.shiny)} / ${state.region.size}", m,
                    onClick = { state.pickingRegion = true }, Modifier.weight(1f).focusLanding(Unit, take = false),
                )
                OptionButton(showLabel(state.show), m, onClick = { state.pickingShow = true })
                OptionButton(tk("SHINY"), m, onClick = { state.shiny = !state.shiny }, emphasis = state.shiny)
            }
            Spacer(Modifier.height(m.u * 4))
            OptionListWindow(m, Modifier.weight(1f).fillMaxWidth()) {
                if (shown.isEmpty()) GbaText(
                    if (state.show == LivingDexState.Show.MISSING) tr("Nothing is missing here!") else tr("None of these live in your saves yet."),
                    OptionColors.label, OptionColors.labelShadow, m, Modifier.padding(m.u * 4), maxLines = Int.MAX_VALUE,
                ) else {
                    val grid = rememberLazyGridState()
                    LaunchedEffect(state.region, state.show, state.shiny) { grid.scrollToItem(0) }
                    LazyVerticalGrid(
                        GridCells.Adaptive(m.u * 34), Modifier.fillMaxSize(), state = grid, contentPadding = PaddingValues(m.u * 2),
                        horizontalArrangement = Arrangement.spacedBy(m.u), verticalArrangement = Arrangement.spacedBy(m.u),
                    ) {
                        items(shown.size, key = { shown[it] }) { i ->
                            val n = shown[i]
                            val one = if (dex.has(n, state.shiny)) dex.of(n).first() else null
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                SlotCell(
                                    SlotMon("", "", one?.isShiny == true) { size -> if (one != null) icon(one, size) else DexShadow(shadows, n, size) },
                                    cell, Modifier.fillMaxWidth().aspectRatio(1.1f), selected = false, onClick = { state.picked = n },
                                )
                                GbaText(number(n), if (one != null) OptionColors.label else OptionColors.muted, if (one != null) OptionColors.labelShadow else OptionColors.mutedShadow, cell)
                            }
                        }
                    }
                }
            }
        }
        state.picked?.let { n -> SpeciesWindow(state, n, m, icon, shadows) { e -> state.picked = null; onPick(e) } }
        if (state.pickingRegion) OptionSelector(
            tk("REGION"), dex.regions, state.region, { "${regionLabel(it)}  ${dex.count(it, state.shiny)} / ${it.size}" }, m,
            onPick = { state.region = it; state.pickingRegion = false }, onDismiss = { state.pickingRegion = false },
        )
        if (state.pickingShow) OptionSelector(
            tk("SHOW"), LivingDexState.Show.entries, state.show, ::showLabel, m,
            onPick = { state.show = it; state.pickingShow = false }, onDismiss = { state.pickingShow = false },
        )
    }
}

private fun regionLabel(r: LivingDex.Region): String = when (r) {
    LivingDex.Region.KANTO -> tr("KANTO")
    LivingDex.Region.JOHTO -> tr("JOHTO")
    LivingDex.Region.HOENN -> tr("HOENN")
    LivingDex.Region.SINNOH -> tr("SINNOH")
    LivingDex.Region.UNOVA -> tr("UNOVA")
    LivingDex.Region.KALOS -> tr("KALOS")
    LivingDex.Region.ALOLA -> tr("ALOLA")
    LivingDex.Region.GALAR -> tr("GALAR")
    LivingDex.Region.PALDEA -> tr("PALDEA")
}

private fun showLabel(s: LivingDexState.Show): String = when (s) {
    LivingDexState.Show.ALL -> tk("ALL")
    LivingDexState.Show.MISSING -> tk("MISSING")
    LivingDexState.Show.CAUGHT -> tk("CAUGHT")
}

private fun number(n: Int) = n.toString().padStart(3, '0')

/** A missing species: its shape alone, in the menus' grey. */
@Composable
private fun DexShadow(from: DexIcons?, national: Int, size: Dp) = DexIcon(from, national, size, shadow = true)

/** A species' sprite by its number. */
@Composable
internal fun DexIcon(from: DexIcons?, national: Int, size: Dp, shadow: Boolean = false) {
    val bmp by produceState<ImageBitmap?>(null, from, national) {
        value = withContext(Dispatchers.IO) { runCatching { from?.load(national) }.getOrNull()?.let { cropToFirstFrame(it) } }
    }
    Box(Modifier.size(size)) {
        bmp?.let { Image(it, contentDescription = null, modifier = Modifier.size(size), alpha = if (shadow) 0.45f else 1f, colorFilter = if (shadow) ColorFilter.tint(OptionColors.label) else null, filterQuality = FilterQuality.None) }
    }
}

/** A species: everyone of it the player has, each with where it is; a tap goes there. */
@Composable
private fun SpeciesWindow(
    state: LivingDexState, national: Int, m: GbaTextMetrics, icon: @Composable (SaveCollection.Entry, Dp) -> Unit, shadows: DexIcons?, onPick: (SaveCollection.Entry) -> Unit,
) {
    val them = state.dex.of(national)
    val name = if (them.isEmpty() && !state.named) null else LivingDex.name(national)?.let(::caps)
    OptionOverlay({ state.picked = null }, Modifier.widthIn(min = 320.dp, max = 560.dp)) {
        Column {
            OptionTitleWindow(listOfNotNull("No.${number(national)}", name).joinToString(" "), m, trailing = if (them.size > 1) them.size.toString() else null, onBack = { state.picked = null })
            Spacer(Modifier.height(m.u * 4))
            OptionListWindow(m, Modifier.fillMaxWidth()) {
                if (them.isEmpty()) Row(Modifier.fillMaxWidth().padding(m.u * 4), verticalAlignment = Alignment.CenterVertically) {
                    if (shadows != null) { DexShadow(shadows, national, m.lineHeight * 3); Spacer(Modifier.size(m.u * 4)) }
                    GbaText(tr("None of your saves has one, and neither does the Vault."), OptionColors.label, OptionColors.labelShadow, m, Modifier.weight(1f), maxLines = Int.MAX_VALUE)
                } else LazyColumn(Modifier.heightIn(max = 600.dp)) {
                    items(them.size) { i ->
                        val e = them[i]
                        OptionLine(
                            entryLabel(e), tr("Lv{0}", e.level), false, m, labelWeight = 0.75f, divider = i < them.lastIndex, stripe = i % 2 == 1,
                            valueBadge = if (e.isShiny) tk("SHINY") else null, subtitle = state.where(e), leading = { icon(e, m.rowHeight) },
                        ) { onPick(e) }
                    }
                }
            }
        }
    }
}

/** A Pokémon's name, in a save or in the Vault. */
internal fun entryLabel(e: SaveCollection.Entry): String = when (e) {
    is SaveCollection.Item -> monLabel(e.mon)
    is SaveCollection.Kept -> cardLabel(e.mon.card)
}

/** Its species as its game writes it. */
internal fun entrySpecies(e: SaveCollection.Entry): String = when (e) {
    is SaveCollection.Item -> speciesLabel(e.mon.species, e.mon.game)
    is SaveCollection.Kept -> caps(e.mon.card.speciesName)
}

/** Whether [query] is part of its name or its species'; "" is in all of them. */
internal fun matches(e: SaveCollection.Entry, query: String): Boolean {
    val q = query.trim().lowercase()
    return q.isEmpty() || entryLabel(e).lowercase().contains(q) || (!e.isEgg && (entrySpecies(e).lowercase().contains(q) || (e.national > 0 && q.toIntOrNull() == e.national)))
}
