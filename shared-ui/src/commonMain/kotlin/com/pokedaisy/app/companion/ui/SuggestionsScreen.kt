package com.pokedaisy.app.companion.ui

import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.companion.data.MonView
import com.pokedaisy.app.companion.data.activeGame
import com.pokedaisy.app.companion.data.isN3ds
import com.pokedaisy.app.companion.data.MoveView
import com.pokedaisy.app.companion.data.MoveVsFoe
import com.pokedaisy.app.companion.data.TYPE_NONE
import com.pokedaisy.app.companion.data.formatMultiplier
import com.pokedaisy.app.companion.data.moveMultiplierPct
import com.pokedaisy.app.companion.data.moveTypeFor
import com.pokedaisy.app.companion.data.activeTypeIdByName
import com.pokedaisy.app.companion.data.DamageRange
import com.pokedaisy.app.companion.data.bestPick
import com.pokedaisy.app.companion.data.pickDamage
import com.pokedaisy.app.companion.data.SwitchRank
import com.pokedaisy.app.companion.data.switchRank
import com.pokedaisy.app.companion.ui.theme.AppColors

/**
 * "Who should I use, and with what move?" - ranks the player's whole living
 * party (not just whoever's currently sent out) against the current foe by a
 * heuristic combining offense (the party mon's single hardest-hitting usable
 * move, by power × type multiplier against the foe) and defense (the worst
 * multiplier the foe's own type(s) could land on that party mon), and shows
 * the top three.
 *
 * Built from BATTLE INFO's pieces so the two panes read as one: a line about
 * the foe on top, then per pick the same 50/50 split as INFO - the Pokémon's
 * card on the left ([BattlerCard]: 1ST/2ND/3RD over its icon, an OUT pill on
 * the one already in battle, the foe-types threat pill) and its best move on
 * the right ([BattleMoveRow], with its SUPER / RESISTED / NEUTRAL verdict).
 * The FOE TEAM strip sits in the bottom bar here too, so tapping another of
 * the trainer's Pokémon re-ranks against it.
 *
 * Pure client-side heuristic over data the telemetry already exports for the
 * whole party - [MonView.moves] already carries each move's own type/power,
 * and [MonView.weaknesses]/[resistances]/[immunities] already carry that
 * mon's full defensive chart (see `buildSnapshotView` in SnapshotView.kt) -
 * so this needed no ROM/protocol changes, just the same type-chart math
 * [TypeChartUtil] already does elsewhere, run against a different pairing.
 */
@Composable
fun SuggestionsScreen(
    party: List<MonView>,
    foe: MonView?,
    onBack: () -> Unit,
    onShowInfo: () -> Unit,
    modifier: Modifier = Modifier,
    /** The player's battlers, to mark the pick that's already out. */
    active: List<MonView> = emptyList(),
    foeHeading: String = "FOE",
    foeTeam: List<MonView> = emptyList(),
    seenFoes: Set<Int> = emptySet(),
    shownFoe: Int = -1,
    onSelectFoe: (Int) -> Unit = {},
    /** BATTLE HINTS on in a single battle: each pick's move shows its damage and hits to faint the foe, as INFO's do. */
    numbers: Boolean = false,
) {
    // Sized to fit a whole battle: a game font keeps Pixel Operator's metrics here.
    val m = rememberGbaTextMetrics(gameScaled = false)
    val small = rememberGbaTextMetrics(1f, gameScaled = false)
    val gap = m.u * 3
    SummaryFrame(
        m, onBack, modifier,
        buttons = { TextNavButton(tr("INFO"), InfoPurple, InfoPurpleDark, onClick = onShowInfo) },
        middle = if (foeTeam.size > 1) ({ FoeTeamStrip(foeTeam, seenFoes, shownFoe, small, onSelectFoe) }) else null,
        cells = true,
    ) {
        Column(Modifier.fillMaxSize()) {
            if (foe == null) {
                EmptyNote { GbaText(tr("NO FOE ON THE FIELD"), OptionColors.muted, OptionColors.mutedShadow, m) }
                return@Column
            }
            val styled = OptionColors.joined
            if (styled) {
                // The foe in a cell of its own colours, the picks under it one table of connected cells.
                val c = OptionColors.foeCellsOrPlain
                Box(Modifier.fillMaxWidth().cell(c.a, c.line, m.u, top = true, bottom = true).padding(horizontal = m.u * 4, vertical = m.u * 2)) {
                    FoeLine(foe, foeHeading.substringAfter(" · ", ""), m, small)
                }
                Spacer(Modifier.height(m.u * 3))
            } else {
                FoeLine(foe, foeHeading.substringAfter(" · ", ""), m, small)
                Separator(m, Modifier.fillMaxWidth().padding(vertical = m.u * 2))
            }
            val ranked = remember(party, foe, active) { rankSuggestions(party, foe, active) }
            if (ranked.isEmpty()) {
                EmptyNote { GbaText(tr("NO USABLE DAMAGING MOVES IN YOUR PARTY"), OptionColors.muted, OptionColors.mutedShadow, small, maxLines = 2) }
                return@Column
            }
            // Up to three picks sharing the window's height, ruled apart.
            val picks = ranked.take(3)
            if (styled) {
                // The picks' table under SUGGESTIONS where the pane has room for it.
                HeadedBlock(tr("SUGGESTIONS"), small, Modifier.fillMaxWidth().weight(1f), minBody = m.u * SUGGESTIONS_BODY_MIN) { headed ->
                    picks.forEachIndexed { i, s ->
                        SuggestionRow(i, s, isOut(s.mon, active, party), foe, gap, m, small, cappedRow(m.u, SUGGESTION_ROW_MAX).fillMaxWidth(),
                            styled = true, last = i == picks.lastIndex, headed = headed, numbered = suggestionDamage(s, foe, active, party, numbers))
                    }
                    repeat(3 - picks.size) { Spacer(Modifier.weight(1f)) }
                }
                return@Column
            }
            picks.forEachIndexed { i, s ->
                val out = isOut(s.mon, active, party)
                if (i > 0) Separator(m, Modifier.fillMaxWidth().padding(vertical = m.u * 2))
                SuggestionRow(i, s, out, foe, gap, m, small, cappedRow(m.u, SUGGESTION_ROW_MAX).fillMaxWidth(), numbered = suggestionDamage(s, foe, active, party, numbers))
            }
            repeat(3 - picks.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/**
 * "VS", then the foe on one line: icon, name, level, status, types, state and HP. A foe with three types (Too Many
 * Types 2) on a short companion (the RG DS) shows its HP as the bar alone: its numbers had no room left there.
 */
@Composable
private fun FoeLine(foe: MonView, state: String, m: GbaTextMetrics, small: GbaTextMetrics) {
    val u = m.u
    val types = foe.types.filter { it.isNotEmpty() }.distinct()
    val hpText = if (types.size > 2 && LocalShortCompanion.current) "" else "${foe.hp}/${foe.maxHp}"
    Row(verticalAlignment = Alignment.CenterVertically) {
        GbaText(tr("VS"), OptionColors.value, OptionColors.valueShadow, small)
        Spacer(Modifier.width(u * 4))
        Box(
            Modifier.dexLink(foe.species, foe.name, PixelRoundedShape(u * 4))
                .size(u * 24).clip(PixelRoundedShape(u * 4)).background(OptionColors.listFill),
            contentAlignment = Alignment.Center,
        ) { MonIcon(foe, size = u * 22, fit = true) }
        Spacer(Modifier.width(u * 4))
        GbaText(foe.name, OptionColors.label, OptionColors.labelShadow, m, Modifier.weight(1f, fill = false).dexNameLink(foe.species, foe.name))
        GenderMark(foe.genderSymbol, m, Modifier.padding(start = u * 2))
        Spacer(Modifier.width(u * 5))
        Stat(tr("Lv"), "${foe.level}", small)
        if (foe.status.isNotEmpty()) StatusBadge(foe.status, Modifier.padding(start = u * 4))
        Spacer(Modifier.width(u * 5))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            types.forEach { TypeBadge(it) }
        }
        if (state.isNotEmpty()) {
            Spacer(Modifier.width(4.dp))
            VerdictPill(tr(state), VerdictGrey)
        }
        Spacer(Modifier.width(u * 6))
        Box(Modifier.weight(1f)) {
            SummaryBar(tr("HP"), hpText, foe.hp, foe.maxHp, AppColors.hpColor(foe.hp, foe.maxHp), small)
        }
    }
}

/** One pick, split like BATTLE INFO: the Pokémon's card, then its best move vs the foe (no rule between). */
@Composable
private fun SuggestionRow(
    index: Int,
    s: Suggestion,
    out: Boolean,
    foe: MonView,
    gap: androidx.compose.ui.unit.Dp,
    m: GbaTextMetrics,
    small: GbaTextMetrics,
    modifier: Modifier,
    /** A menu style: the card and the move two connected cells, a row of the picks' table ([last] closes it). */
    styled: Boolean = false,
    last: Boolean = false,
    /** The table has a heading cell over its first row. */
    headed: Boolean = false,
    /** BATTLE HINTS' numbers: the pick's move (BEST's) and what it does ([suggestionDamage]). */
    numbered: Pair<MoveView, DamageRange>? = null,
) {
    val damage = numbered?.second
    val move = numbered?.first
        ?: if (s.bestMove.power == 0) s.bestMove.copy(vs = emptyList()) else s.bestMove.copy(vs = listOf(MoveVsFoe(foe.name, formatMultiplier(s.movePct), s.movePct)))
    if (styled) {
        val c = OptionColors.cellsOrPlain
        val u = m.u
        val fill = if (index % 2 == 0) c.a else c.b
        Row(modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.weight(1f).fillMaxHeight().cell(fill, c.line, u, top = index == 0 && !headed, bottom = last, right = false)
                .padding(horizontal = u * 4, vertical = u * 2), contentAlignment = Alignment.CenterStart) {
                BattlerCard(s.mon, compact = false, side = RankLabels[index], state = if (out) tk("OUT") else "", m, small, threats = listOf(foe),
                    sideColor = c.head, sideShadow = c.headShadow)
            }
            val short = LocalShortCompanion.current
            MoveCell(move, m, small, Modifier.weight(1f).fillMaxHeight().cell(fill, c.line, u, top = index == 0 && !headed, bottom = last, left = false),
                showPower = damage == null) { mv ->
                MoveVerdict(mv, 1)
                damage?.let { DamageLabel(it, small, hits = !short) }
            }
        }
        return
    }
    Row(modifier.height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).padding(end = gap)) {
            BattlerCard(s.mon, compact = false, side = RankLabels[index], state = if (out) tk("OUT") else "", m, small, threats = listOf(foe))
        }
        BattleMoveRow(move, showHints = true, foeCount = 1, m, small, Modifier.weight(1f).fillMaxHeight().padding(start = gap), damage = damage)
    }
}

/**
 * A pick's move and its numbers with [numbers] on: the move the move screens tag BEST ([bestPick]) where the numbers can
 * pick one, else the type chart's pick with its damage. The one out at its battle stats, the others at their party stats.
 */
@Composable
private fun suggestionDamage(s: Suggestion, foe: MonView, active: List<MonView>, party: List<MonView>, numbers: Boolean): Pair<MoveView, DamageRange>? {
    if (!numbers) return null
    val battler = active.firstOrNull { isOut(s.mon, listOf(it), party) } ?: s.mon
    return remember(battler, foe, s.bestMove) {
        bestPick(battler, foe)
            ?: pickDamage(battler, foe, s.bestMove)?.let { s.bestMove to it }
    }
}

/** English ids; [BattlerCard] translates them. */
private val RankLabels = listOf(tk("1ST"), tk("2ND"), tk("3RD"))

/** Prefer the game's stable identity; older readers without it retain the existing appearance fallback. A 3DS party edited
 * outside the game can share one identity between several Pokemon, and a 3DS battler only carries one when its species
 * is its party record's, so there the species has to agree too.
 *
 * [party]: the rest of [mon]'s party. A Ninjask and the Shedinja left behind as it evolved share one identity (so do clones),
 * and the battler is whichever of them it's most like; its species alone can't say, as Transform changes it. */
internal fun isOut(mon: MonView, active: List<MonView>, party: List<MonView> = emptyList()) = active.any {
    if (mon.personality != 0L && it.personality != 0L) {
        it.personality == mon.personality && (!activeGame.isN3ds || it.species == mon.species) &&
            party.none { twin -> twin.personality == mon.personality && likeness(twin, it) > likeness(mon, it) }
    }
    else it.species == mon.species && it.level == mon.level && it.maxHp == mon.maxHp
}

/** How well [battler] fits [mon]'s party record, among Pokémon with one identity: its species first, then its level and HP. */
private fun likeness(mon: MonView, battler: MonView): Int =
    (if (mon.species == battler.species) 4 else 0) + (if (mon.level == battler.level) 2 else 0) + (if (mon.maxHp == battler.maxHp) 1 else 0)

/** The best Pokémon against [foe] - SUGGESTIONS' top pick - or null: the one already out when staying in beats every
 *  switch (the party screens tag it BEST then, not a Pokémon on the bench). */
internal fun recommendedSwitch(party: List<MonView>, foe: MonView?, active: List<MonView>): MonView? =
    // (In a double, [active] the two out and the other's pick, only one that can come in.)
    foe?.let { f -> rankSuggestions(party, f, active).firstOrNull { !it.mon.isEgg && !(active.size > 1 && it.out) }?.mon }

private data class Suggestion(
    val mon: MonView,
    val bestMove: MoveView,
    val movePct: Int,
    val effectivePower: Int,
    val defenseRiskPct: Int,
    /** The switch-in race in real damage ([switchRank]); null where it can't be worked out. */
    val rank: SwitchRank? = null,
    /** Already out: ranked as staying in. */
    val out: Boolean = false,
)

/** Ranks living party mons by the switch-in race in real damage ([switchRank]), and
 * where that can't be worked out by (best usable move's effective power against
 * the foe) minus (the foe's own worst-case multiplier against that mon) -
 * favoring a hard-hitting attacker that doesn't just faint to a resisted
 * counter-hit. Mons with no usable damaging move (status-only sets, or every
 * damaging move at 0 PP) are left out - there's nothing to suggest for them. */
private fun rankSuggestions(party: List<MonView>, foe: MonView, active: List<MonView>): List<Suggestion> {
    val foeTypes = foe.types.filter { it.isNotEmpty() }
    return party.mapNotNull { mon ->
        if (mon.hp <= 0) return@mapNotNull null
        val best = mon.moves
            .filter { it.power > 0 && it.pp > 0 }
            .maxByOrNull { mv -> mv.power * matchupPct(mv, mon, foeTypes) }
            ?: return@mapNotNull null
        val pct = matchupPct(best, mon, foeTypes)
        val risk = foeTypes.maxOfOrNull { ft -> defenseRiskFor(mon, ft) } ?: 100
        // The one out ranks as itself in battle (its stats, its stages), staying in: no free hit to take.
        val battler = active.firstOrNull { isOut(mon, listOf(it), party) }
        val rank = switchRank(battler ?: mon, foeForPreview(foe), staying = battler != null)
        Suggestion(mon, best, pct, best.power * pct / 100, risk, rank, out = battler != null)
    }.sortedWith(
        // The real race first (switchRank: damage both ways, the free hit coming in, who's faster); where it can't be
        // worked out (stats unread), the type chart's old score, after every Pokémon it could rank.
        compareByDescending<Suggestion> { it.rank != null }
            .thenByDescending { it.rank }
            // A tie: stay in rather than switch for nothing.
            .thenByDescending { it.rank != null && it.out }
            .thenByDescending { it.effectivePower - it.defenseRiskPct },
    )
}

/** A move vs a (possibly dual- or triple-typed) defender, the types given as the
 * display names this app already carries end to end (MonView.types,
 * MoveView.type) - resolved back to the int type ids [moveMultiplierPct]
 * wants via [activeTypeNames]' reverse lookup. [user]'s types decide a move that takes them (Revelation Dance). */
private fun matchupPct(move: MoveView, user: MonView, defTypeNames: List<String>): Int {
    val atk = moveTypeFor(move.name, typeIdByName[move.type] ?: return 100, user.types.mapNotNull { typeIdByName[it] })
    val def1 = defTypeNames.getOrNull(0)?.let { typeIdByName[it] } ?: TYPE_NONE
    val def2 = defTypeNames.getOrNull(1)?.let { typeIdByName[it] } ?: TYPE_NONE
    val def3 = defTypeNames.getOrNull(2)?.let { typeIdByName[it] } ?: TYPE_NONE
    return moveMultiplierPct(move.name, atk, def1, def2, def3)
}

/** How hard `attackerTypeName` (one of the foe's own types) could hit `mon` -
 * read straight off the per-mon defensive chart [SnapshotView.buildSnapshotView]
 * already computed for every party member, rather than re-deriving it. A
 * multiplier of exactly 100 (neutral) is never listed in any of the three
 * buckets, hence the 100 fallback. */
private fun defenseRiskFor(mon: MonView, attackerTypeName: String): Int {
    mon.weaknesses.firstOrNull { it.type == attackerTypeName }?.let { return it.pct }
    mon.resistances.firstOrNull { it.type == attackerTypeName }?.let { return it.pct }
    mon.immunities.firstOrNull { it.type == attackerTypeName }?.let { return it.pct }
    return 100
}

// Per active game, not a one-time lazy over vanilla typeNames: hacks renumber
// types (Too Many Types 2: Fire = 11, 60 custom types) or add them (Unbound's
// Fairy = 23), and a vanilla-only map silently mis-resolved or dropped those.
private val typeIdByName: Map<String, Int> get() = activeTypeIdByName()

/** A pane's one line when there's nothing to rank: in its own cell under a menu style (no window behind it there). */
@Composable
private fun EmptyNote(content: @Composable () -> Unit) {
    val c = OptionColors.cells
    if (c == null) content()
    else Box(Modifier.fillMaxWidth().padding(12.dp)) { content() }
}

/** What SUGGESTIONS' three picks need under their heading for it to show, in GBA pixels. */
internal const val SUGGESTIONS_BODY_MIN = 3 * SUGGESTION_ROW_MAX
