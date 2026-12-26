package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.pokedaisy.app.companion.CompanionSettings
import com.pokedaisy.app.companion.data.ChartType
import com.pokedaisy.app.companion.data.StandardChart
import com.pokedaisy.app.companion.data.TypeMatchup
import com.pokedaisy.app.companion.data.TypeTable
import com.pokedaisy.app.companion.data.activeReverseType
import com.pokedaisy.app.companion.data.activeTypeEffectiveness
import com.pokedaisy.app.companion.data.activeTypeNames
import com.pokedaisy.app.companion.data.typeLabel
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.theme.AppColors
import com.pokedaisy.app.companion.ui.theme.CellColors
import com.pokedaisy.app.companion.ui.theme.gbaFocusRing

/** The types picked on TYPES, by name, kept while the player goes through the other tabs (and into another game). */
internal object TypesPick {
    var names by mutableStateOf(emptyList<String>())

    /** A tap on [name]: off when it's on, else beside the first one; a third takes the second's place. */
    fun toggle(name: String, on: List<String>) {
        names = if (name in on) on - name else on.take(1) + name
    }
}

/** For screenshot tests: TYPES with [names] picked. */
fun pickTypes(names: List<String>) { TypesPick.names = names }

/**
 * The TYPES tab: the type chart, looked up for one type or two (players' requests, 2026-11-18 and 12-20). Every type on one
 * side; on the other what hits a Pokémon of the picked ones and what each one's moves hit. The chart is the running game's
 * own ([TypeTable.ofGame]); a ROM the companion can't read ([unsupported]) gets one of the official three, picked at the top.
 */
@Composable
fun TypesScreen(unsupported: Boolean, settings: CompanionSettings?, modifier: Modifier = Modifier) {
    val m = rememberGbaTextMetrics()
    val small = rememberGbaTextMetrics(1f)
    var standard by remember { mutableStateOf(settings?.standardTypeChart ?: StandardChart.GEN6) }
    var picking by remember { mutableStateOf(false) }
    // (By the tables themselves: another game's, or a 3DS game's once its session has read them.)
    val table = remember(unsupported, standard, activeTypeNames, activeTypeEffectiveness, activeReverseType) {
        TypeTable.ofGame(unsupported) ?: TypeTable.of(standard)
    }
    val picked = TypesPick.names.mapNotNull { n -> table.types.firstOrNull { it.name.equals(n, ignoreCase = true) } }
    CompanionBackHandler(enabled = picked.isNotEmpty()) { TypesPick.names = emptyList() }
    val onType = { t: ChartType -> TypesPick.toggle(t.name, picked.map { it.name }) }
    Column(modifier.fillMaxSize()) {
        OptionTitleWindow(tr("TYPE CHART"), m, trailing = if (table.own) tr("THIS GAME'S") else null, joined = true) {
            if (!table.own) {
                Spacer(Modifier.width(m.u * 6))
                OptionButton(tk(standard.label), small, onClick = { picking = true }, verticalPadding = 2, modifier = Modifier.testTag("types-chart"))
            }
            if (picked.isNotEmpty()) {
                Spacer(Modifier.width(m.u * 6))
                OptionButton(tk("CLEAR"), small, onClick = { TypesPick.names = emptyList() }, verticalPadding = 2)
            }
        }
        WindowGap(m)
        OptionListWindow(m, Modifier.fillMaxWidth().weight(1f)) {
            BoxWithConstraints(Modifier.fillMaxSize().padding(m.u * 4)) {
                val gap = m.u * 4
                if (maxWidth > maxHeight) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    TypeGrid(table.types, picked, small, Modifier.weight(0.42f).fillMaxHeight(), onType)
                    TypeFacts(table, picked, m, small, Modifier.weight(0.58f).fillMaxHeight())
                } else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
                    // Upright: the types across the top, at most half the page (a hack with sixty types scrolls them).
                    TypeGrid(table.types, picked, small, Modifier.fillMaxWidth().heightIn(max = this@BoxWithConstraints.maxHeight / 2), onType)
                    TypeFacts(table, picked, m, small, Modifier.fillMaxWidth().weight(1f))
                }
            }
        }
    }
    if (picking) OptionSelector(
        tk("TYPE CHART"), StandardChart.entries.toList(), standard, { tk(it.label) }, m,
        onPick = { standard = it; settings?.setStandardTypeChart(it); picking = false },
        onDismiss = { picking = false },
        note = tk("PokeDaisy can't read this game's own chart. Pick the one it uses."),
    )
}

/** Every type as its tag, in as many columns as fit, the rows sharing the height between [TYPE_ROW_MIN] and
 * [TYPE_ROW_MAX] so they're easy to tap (more types than fit scroll); the picked ones framed. */
@Composable
private fun TypeGrid(
    types: List<ChartType>, picked: List<ChartType>, small: GbaTextMetrics, modifier: Modifier, onType: (ChartType) -> Unit,
) {
    val u = small.u
    BoxWithConstraints(modifier) {
        val columns = (maxWidth / (u * TYPE_CELL_MIN)).toInt().coerceIn(2, 6)
        val rows = (types.size + columns - 1) / columns
        val row = ((maxHeight - u * 2 * (rows - 1)) / rows).coerceIn(u * (if (LocalShortCompanion.current) TYPE_ROW_SHORT else TYPE_ROW_MIN), u * TYPE_ROW_MAX)
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(u * 2)) {
            types.chunked(columns).forEachIndexed { r, line ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(u * 2)) {
                    line.forEachIndexed { i, t ->
                        val on = t in picked
                        val interaction = remember { MutableInteractionSource() }
                        val focused by interaction.collectIsFocusedAsState()
                        val shape = PixelRoundedShape(u * 3)
                        Box(
                            Modifier.weight(1f).height(row)
                                .focusStart(r == 0 && i == 0)
                                .gbaFocusRing(focused, shape)
                                .background(if (on) OptionColors.value else Color.Transparent, shape)
                                .soundClickable(interactionSource = interaction, indication = null) { onType(t) }
                                .semantics { selected = on }
                                .testTag("type-${t.name}")
                                .padding(u * 2),
                            contentAlignment = Alignment.Center,
                        ) {
                            GameTag(typeLabel(t.name), AppColors.typeColors[t.name] ?: AppColors.muted, Modifier.fillMaxSize())
                        }
                    }
                    repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** What the picked types take and deal: a block for a Pokémon of them, then one for each type's moves. */
@Composable
private fun TypeFacts(table: TypeTable, picked: List<ChartType>, m: GbaTextMetrics, small: GbaTextMetrics, modifier: Modifier) {
    if (picked.isEmpty()) {
        Box(modifier, contentAlignment = Alignment.Center) {
            GbaText(
                tr("Pick a type to see what it's weak to and what it beats. Pick a second one for a Pokémon with both."),
                OptionColors.label, OptionColors.labelShadow, m, maxLines = 6,
            )
        }
        return
    }
    val c = OptionColors.cells ?: CellColors(
        OptionColors.divider, OptionColors.listFill, OptionColors.well, OptionColors.value, Color.White, OptionColors.valueShadow,
    )
    val scroll = rememberScrollState()
    Column(
        modifier.dpadScroll(scroll, RectangleShape, m.lineHeight * 3).verticalScroll(scroll),
        verticalArrangement = Arrangement.spacedBy(m.u * 4),
    ) {
        val taken = remember(table, picked) { table.against(picked[0], picked.getOrNull(1)) }
        FactBlock(
            tr("A {0} POKéMON", picked.joinToString(" / ") { typeLabel(it.name) }), c, small,
            listOf(tr("WEAK TO") to taken.weaknesses, tr("RESISTS") to taken.resistances, tr("IMMUNE TO") to taken.immunities),
        )
        picked.forEach { t ->
            val dealt = remember(table, t) { table.from(t) }
            FactBlock(
                tr("{0} MOVES", typeLabel(t.name)), c, small,
                listOf(tr("SUPER EFFECTIVE ON") to dealt.weaknesses, tr("NOT VERY EFFECTIVE ON") to dealt.resistances, tr("NO EFFECT ON") to dealt.immunities),
            )
        }
    }
}

@Composable
private fun FactBlock(title: String, c: CellColors, small: GbaTextMetrics, groups: List<Pair<String, List<TypeMatchup>>>) {
    val u = small.u
    val shown = groups.filter { it.second.isNotEmpty() }
    Column(Modifier.fillMaxWidth()) {
        HeadCell(title, c, small)
        if (shown.isEmpty()) Box(Modifier.fillMaxWidth().cell(c.a, c.line, u, top = false, bottom = true).padding(horizontal = u * 5, vertical = u * 3)) {
            GbaText(tr("Normal damage all round."), OptionColors.label, OptionColors.labelShadow, small, maxLines = 2)
        }
        shown.forEachIndexed { i, (label, list) ->
            Box(Modifier.fillMaxWidth().cell(if (i % 2 == 0) c.a else c.b, c.line, u, top = false, bottom = i == shown.lastIndex)
                .padding(horizontal = u * 5, vertical = u * 3)) {
                MatchupGroup(label, list, small)
            }
        }
    }
}

/** A type's cell, in GBA pixels: its tag (32 at least, FIGHTING wider) and the frame round it. */
private const val TYPE_CELL_MIN = 48
private const val TYPE_ROW_MIN = 18
/** On a short screen (the RG DS): eighteen types in two columns still fit. */
private const val TYPE_ROW_SHORT = 14
private const val TYPE_ROW_MAX = 30
