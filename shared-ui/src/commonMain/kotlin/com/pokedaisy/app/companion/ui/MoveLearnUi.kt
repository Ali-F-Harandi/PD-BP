package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.companion.data.GuideTables
import com.pokedaisy.app.companion.data.ItemView
import com.pokedaisy.app.companion.data.LearnOption
import com.pokedaisy.app.companion.data.MonView
import com.pokedaisy.app.companion.data.MoveAdvice
import com.pokedaisy.app.companion.data.MoveLearning
import com.pokedaisy.app.companion.data.PokedexTables
import com.pokedaisy.app.companion.data.TmFit
import com.pokedaisy.app.companion.data.TmLearner
import com.pokedaisy.app.companion.data.Verdict
import com.pokedaisy.app.companion.data.lookupMove
import com.pokedaisy.app.companion.data.moveStats
import com.pokedaisy.app.companion.data.typeName
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.theme.AppColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.IO

/**
 * What the move advice needs from the running game: its dex / guide [tables] (learnsets, TMs),
 * the [bag] (which TMs there are), and [showHints] - BATTLE HINTS off leaves the facts (what it
 * can learn, ABLE / NOT ABLE) and drops the verdicts.
 */
data class LearnContext(val tables: PokedexTables, val guide: GuideTables?, val bag: List<ItemView>, val showHints: Boolean)

private val LearnGreen = Color(0xFF389830)
private val ForgetRed = Color(0xFFD04030)
private val LearnedBlue = Color(0xFF4878C8)

/**
 * A value read off the UI thread for [keys]: [cached] at once (something seen before draws
 * immediately), else [load] on IO. A new key starts over from nothing - produceState keeps
 * the last key's value, which once left a TM's party row showing the TM picked before.
 */
@Composable
internal fun <T> rememberLoaded(vararg keys: Any?, cached: () -> T?, load: () -> T?): T? {
    val state = remember(*keys) { mutableStateOf(cached()) }
    LaunchedEffect(*keys) { if (state.value == null) state.value = withContext(Dispatchers.IO) { load() } }
    return state.value
}

/** [mon]'s CAN LEARN options, read off the UI thread. */
@Composable
internal fun rememberLearnOptions(ctx: LearnContext, mon: MonView): List<LearnOption>? = rememberLoaded(
    ctx, mon,
    cached = { MoveLearning.cachedOptions(ctx.tables, ctx.guide, mon, ctx.bag) },
    load = { MoveLearning.options(ctx.tables, ctx.guide, mon, ctx.bag) },
)

/**
 * The summary's CAN LEARN list: the next level-up moves, then the TMs / HMs in the bag it can learn,
 * each with what it is (type, power, accuracy, PP) and - hints on - the verdict: LEARN (a free
 * slot), FORGET <move> (worth it, in that one's place) or SKIP. [selected] (a move id) also lists why;
 * a tap picks a row, another closes it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CanLearnSection(
    options: List<LearnOption>?,
    selected: Int,
    onSelect: (Int) -> Unit,
    showHints: Boolean,
    m: GbaTextMetrics,
    small: GbaTextMetrics,
    modifier: Modifier = Modifier,
    /** SPOILERS on HIDE: the Pokémon's species and level - its next levels' moves stay "a new move" until tapped. */
    species: Int = 0,
    level: Int = 0,
) {
    val u = m.u
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(u * 3)) {
        when {
            options == null -> GbaText(tr("LOADING"), optionLook.muted, optionLook.mutedShadow, small)
            options.isEmpty() -> GbaText(tr("NOTHING TO LEARN FOR NOW"), optionLook.muted, optionLook.mutedShadow, small, maxLines = 2)
            else -> {
                val (levels, tms) = options.partition { it.tm.isEmpty() }
                if (levels.isNotEmpty()) GbaText(tr("NEXT LEVELS"), optionLook.value, optionLook.valueShadow, small)
                levels.forEach { o ->
                    if (species > 0 && com.pokedaisy.app.companion.Spoilers.moveAhead(species, o.level, o.move, level)) {
                        HiddenLearnRow(o, m, small) {
                            com.pokedaisy.app.companion.Spoilers.reveal(com.pokedaisy.app.companion.Spoilers.moveKey(species, o.level, o.move))
                        }
                    } else LearnRow(o, o.move == selected, onSelect, showHints, m, small)
                }
                if (tms.isNotEmpty()) GbaText(tr("TMs IN THE BAG"), optionLook.value, optionLook.valueShadow, small)
                tms.forEach { LearnRow(it, it.move == selected, onSelect, showHints, m, small) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LearnRow(o: LearnOption, open: Boolean, onSelect: (Int) -> Unit, showHints: Boolean, m: GbaTextMetrics, small: GbaTextMetrics) {
    val u = m.u
    val info = lookupMove(o.move)
    val type = typeName(info.type)
    val stats = moveStats(o.move)
    val edge = AppColors.typeColors[type] ?: optionLook.muted
    val openFill = optionLook.listFill
    Column(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                val px = u.toPx()
                if (open) drawPixelRoundRect(openFill, radius = 3 * px, step = px)
                drawPixelRoundRect(edge, Offset(0f, 2 * px), Size(3 * px, size.height - 4 * px), radius = px, step = px)
            }
            .soundClickable { onSelect(if (open) 0 else o.move) }
            .padding(start = u * 8, end = u * 3, top = u * 2, bottom = u * 2),
        verticalArrangement = Arrangement.spacedBy(u * 2),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GbaText(if (o.tm.isEmpty()) "${tr("Lv")} ${o.level}" else o.tm, optionLook.muted, optionLook.mutedShadow, small)
            Spacer(Modifier.width(u * 4))
            GbaText(info.name, optionLook.label, optionLook.labelShadow, m, Modifier.weight(1f))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TypeBadge(type)
            Spacer(Modifier.weight(1f))
            Stat(tr("PWR"), powerLabel(info.power), small)
            if (stats != null) {
                Spacer(Modifier.width(u * 6))
                Stat(tr("ACC"), if (stats.accuracy == 0) "—" else "${stats.accuracy}", small)
                Spacer(Modifier.width(u * 6))
                Stat(tr("PP"), "${stats.pp}", small)
            }
        }
        // The verdict on a line of its own (a long name keeps the first); picked, why.
        if (showHints) FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            VerdictBadge(o.advice)
            if (open) o.advice.reasons.forEach { r -> VerdictPill(tr(r.text, *r.args.toTypedArray()), if (r.good) LearnGreen else ForgetRed) }
        }
    }
}

/** A level's move still to come (SPOILERS on HIDE): its level and A NEW MOVE; a tap shows it. */
@Composable
private fun HiddenLearnRow(o: LearnOption, m: GbaTextMetrics, small: GbaTextMetrics, onShow: () -> Unit) {
    val u = m.u
    val edge = optionLook.muted
    Row(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                val px = u.toPx()
                drawPixelRoundRect(edge, Offset(0f, 2 * px), Size(3 * px, size.height - 4 * px), radius = px, step = px)
            }
            .soundClickable(onClick = onShow)
            .padding(start = u * 8, end = u * 3, top = u * 2, bottom = u * 2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GbaText("${tr("Lv")} ${o.level}", optionLook.muted, optionLook.mutedShadow, small)
        Spacer(Modifier.width(u * 4))
        GbaText(tr("A NEW MOVE"), optionLook.label, optionLook.labelShadow, m, Modifier.weight(1f))
        GbaText(tr("SHOW"), optionLook.muted, optionLook.mutedShadow, small)
    }
}

/** LEARN / FORGET <move> / SKIP, as a pill. */
@Composable
private fun VerdictBadge(a: MoveAdvice) {
    when (a.verdict) {
        Verdict.LEARN -> VerdictPill(tr("LEARN"), LearnGreen)
        Verdict.REPLACE -> VerdictPill(tr("FORGET {0}", lookupMove(a.forget).name), LearnGreen)
        Verdict.SKIP -> VerdictPill(tr("SKIP"), VerdictGrey)
        Verdict.KNOWN -> VerdictPill(tr("LEARNED"), LearnedBlue)
        Verdict.UNSURE -> {}   // a move the advice can't value: the facts alone
    }
}

/** The summary's FORGET tag, on the move a picked CAN LEARN option would replace. */
@Composable
internal fun ForgetTag() = VerdictPill(tr("FORGET"), ForgetRed)

/** Who in [party] TM / HM [item] suits, read off the UI thread; null = not a TM (or not read). */
@Composable
internal fun rememberTmLearners(ctx: LearnContext, party: List<MonView>, item: ItemView): List<TmLearner>? = rememberLoaded(
    ctx, party, item.itemId,
    cached = { MoveLearning.cachedLearners(ctx.tables, ctx.guide, party, item.itemId) },
    load = { MoveLearning.learners(ctx.tables, ctx.guide, party, item.itemId) },
)

/**
 * A TM's party row on ITEMS, like the game's own party screen when it's used: each Pokémon's icon over
 * ABLE / NOT ABLE / LEARNED, and - hints on - BEST on the one it suits most, with what that one should
 * forget. Drawn inside the item's description bar, in its [text] colours.
 */
@Composable
fun TmLearnersRow(ctx: LearnContext, party: List<MonView>, item: ItemView, text: Color, shadow: Color, m: GbaTextMetrics) {
    if (!MoveLearning.isTm(item.itemId) || party.isEmpty()) return
    val learners = rememberTmLearners(ctx, party, item) ?: return
    val u = m.u
    val small = rememberGbaTextMetrics(1f)
    val best = if (ctx.showHints) MoveLearning.best(learners) else null
    Column(Modifier.padding(top = u * 4), verticalArrangement = Arrangement.spacedBy(u * 3)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            learners.forEach { l ->
                val mon = party[l.index]
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(u * 1)) {
                    MonIcon(mon, size = u * 40)
                    when {
                        l.index == best -> VerdictPill(tr("BEST"), LearnGreen)
                        l.fit == TmFit.ABLE -> VerdictPill(tr("ABLE"), LearnedBlue)
                        l.fit == TmFit.LEARNED -> VerdictPill(tr("LEARNED"), LearnedBlue)
                        else -> VerdictPill(tr("NOT ABLE"), VerdictGrey)
                    }
                }
            }
        }
        if (best != null) {
            val a = learners.first { it.index == best }.advice!!
            val name = party[best].name
            GbaText(
                if (a.verdict == Verdict.REPLACE) tr("BEST FOR {0}: FORGET {1}", name, lookupMove(a.forget).name) else tr("BEST FOR {0}", name),
                text, shadow, small, maxLines = 2,
            )
        }
    }
}

/** BAG's FOUND IN: where the item lies or is handed out in this game (GUIDE's area data, [itemPlaces]), the first few by
 *  name, under its description. Nothing where the game has no area data or the item isn't in it. */
@Composable
fun ItemPlacesRow(guide: com.pokedaisy.app.companion.data.GuideId?, item: com.pokedaisy.app.companion.data.ItemView, text: Color, shadow: Color, m: GbaTextMetrics) {
    val names = remember(guide, item.itemId) {
        com.pokedaisy.app.companion.data.itemPlaces(guide, item.itemId)
            .mapNotNull { com.pokedaisy.app.companion.data.activeMapSecData[it]?.name?.uppercase() }.distinct()
    }
    if (names.isEmpty()) return
    val shown = names.take(2).joinToString(", ")
    val line = if (names.size > 2) com.pokedaisy.app.companion.i18n.tr("FOUND IN {0} AND {1} MORE", shown, names.size - 2)
        else com.pokedaisy.app.companion.i18n.tr("FOUND IN {0}", shown)
    GbaText(line, text, shadow, m, maxLines = 2, modifier = Modifier.padding(top = m.u * 3))
}

/**
 * [TmLearnersRow] on a 3DS game: under an open TM / HM in the bag, the party with who can use it, from the cart's own
 * lists ([XyDexNow]). No BEST pick: the 3DS games have no move advice yet.
 */
@Composable
fun XyTmLearnersRow(party: List<MonView>, item: ItemView, m: GbaTextMetrics) {
    if (item.itemId !in XyDexNow.machineItems || party.isEmpty()) return
    val fits = androidx.compose.runtime.produceState<List<TmFit>?>(null, item.itemId, party.map { it.species to it.moves.map { mv -> mv.name } }) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { xyTmFits(party, item.itemId) { XyDexNow.load(it) } }
    }
    val list = fits.value ?: return
    val u = m.u
    Row(Modifier.fillMaxWidth().padding(top = u * 4), horizontalArrangement = Arrangement.SpaceEvenly) {
        party.forEachIndexed { i, mon ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(u * 1)) {
                MonIcon(mon, size = u * 40)
                when (list.getOrNull(i)) {
                    TmFit.ABLE -> VerdictPill(tr("ABLE"), LearnedBlue)
                    TmFit.LEARNED -> VerdictPill(tr("LEARNED"), LearnedBlue)
                    else -> VerdictPill(tr("NOT ABLE"), VerdictGrey)
                }
            }
        }
    }
}

