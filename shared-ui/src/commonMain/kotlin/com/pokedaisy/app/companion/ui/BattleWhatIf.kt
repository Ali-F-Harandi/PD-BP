package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import com.pokedaisy.app.companion.Spoilers
import com.pokedaisy.app.companion.data.MonView
import com.pokedaisy.app.companion.data.MoveView
import com.pokedaisy.app.companion.data.moveWhatIf
import com.pokedaisy.app.companion.data.switchWhatIf
import com.pokedaisy.app.companion.data.TurnOutcome
import com.pokedaisy.app.companion.data.WhatIf
import com.pokedaisy.app.companion.i18n.tr

/*
 * Hold to preview (the Battle Cockpit's second slice): a finger held on a move or a teammate shows what it would lead
 * to - what you'd do to the foe, its hardest hit back and whether you'd live through the turn - in a card over the
 * list, gone when the finger lifts. A tap still acts at once; a hold never does.
 */

/**
 * A hold on this element: [onHold] true once the finger has stayed [PREVIEW_HOLD_MS] without moving off, false when it lifts.
 * The hold's own lift is taken here, so the element's tap doesn't fire after a preview. Read on the Initial pass, ahead
 * of the element's own click.
 */
internal fun Modifier.holdToPreview(enabled: Boolean, onHold: (Boolean) -> Unit): Modifier =
    if (!enabled) this else composed {
        val hold by rememberUpdatedState(onHold)
        pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val slop = viewConfiguration.touchSlop
                // Lifted (or slid off) before the hold: the element's own tap or scroll has it.
                var early = false
                withTimeoutOrNull(PREVIEW_HOLD_MS) {
                    while (!early) {
                        val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                        if (c == null || !c.pressed || (c.position - down.position).getDistance() > slop) early = true
                    }
                }
                if (early) return@awaitEachGesture
                hold(true)
                try {
                    while (true) {
                        val e = awaitPointerEvent(PointerEventPass.Initial)
                        e.changes.forEach { it.consume() }
                        if (e.changes.none { it.pressed }) break
                    }
                } finally {
                    hold(false)
                }
            }
        }
    }

/** How long a finger stays before the preview shows: a touch over the usual long press, so a slow tap isn't one. */
internal const val PREVIEW_HOLD_MS = 350L

/** [foe] with its moves hidden while SPOILERS hides the foe's facts: the what-if then says only what you'd do. */
internal fun foeForPreview(foe: MonView): MonView = if (Spoilers.hiding) foe.copy(moves = emptyList()) else foe

/** The preview card: [title] (the move, or who comes in), then what you'd do, its hardest hit back and the outcome. */
@Composable
internal fun WhatIfCard(title: String, w: WhatIf, m: GbaTextMetrics, modifier: Modifier = Modifier, switching: Boolean = false) {
    OptionListWindow(m, modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(m.u)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(m.u * 3)) {
                GbaText(title, OptionColors.label, OptionColors.labelShadow, m)
                w.outcome?.let { o -> VerdictPill(outcomeWords(o, switching), outcomeColor(o)) }
            }
            w.dealt?.let { d ->
                GbaText(tr("YOU HIT {0}", damageWords(d)), OptionColors.value, OptionColors.valueShadow, m)
            }
            w.hitBack?.let { d ->
                val words = w.hitBackMove?.let { "${d.label} ($it)" } ?: d.label
                GbaText(tr("FOE HITS BACK {0}", words), OptionColors.value, OptionColors.valueShadow, m)
            }
        }
    }
}

internal fun outcomeWords(o: TurnOutcome, switching: Boolean): String = when (o) {
    TurnOutcome.KO_FIRST -> tr("KO FIRST")
    TurnOutcome.SURVIVE -> if (switching) tr("TAKES IT") else tr("YOU SURVIVE")
    TurnOutcome.MAY_FAINT -> tr("MAY FAINT")
    TurnOutcome.FAINT -> tr("FAINTS")
}

internal fun outcomeColor(o: TurnOutcome) = when (o) {
    TurnOutcome.KO_FIRST, TurnOutcome.SURVIVE -> verdictColor(200)
    TurnOutcome.MAY_FAINT -> SuggestGold
    TurnOutcome.FAINT -> verdictColor(50)
}

/**
 * A list's held row (null = none; one per list, so a second finger's lift doesn't take the first finger's card) and the
 * row whose card shows: the held one, else [previewHeld] (the screenshot tests can't hold a finger), only while
 * [canPreview].
 */
@Composable
internal fun rememberHeldRow(canPreview: Boolean, previewHeld: Int?): Pair<MutableState<Int?>, Int?> {
    val held = remember { mutableStateOf<Int?>(null) }
    return held to (held.value ?: previewHeld)?.takeIf { canPreview }
}

/** Where the card goes: over the rows away from the held [row], the list's first [firstHalf] rows being the top half. */
internal fun awayFrom(row: Int, firstHalf: Int): Alignment = if (row < firstHalf) Alignment.BottomCenter else Alignment.TopCenter

/** [holdToPreview] for row [index] of a list whose held row is [held]: set while held, cleared only if still this row. */
internal fun Modifier.holdRow(enabled: Boolean, index: Int, held: MutableState<Int?>): Modifier =
    holdToPreview(enabled) { on -> if (on) held.value = index else if (held.value == index) held.value = null }

/** The card for move [index] of [moves], [you] against [foe]: nothing when there's nothing to say. */
@Composable
internal fun MoveWhatIfCard(moves: List<MoveView>, index: Int, you: MonView?, foe: MonView?, m: GbaTextMetrics, modifier: Modifier = Modifier) {
    val mv = moves.getOrNull(index) ?: return
    if (you == null || foe == null) return
    val w = remember(mv, you, foe, Spoilers.hiding) { moveWhatIf(you, foeForPreview(foe), mv, speedKnown = !Spoilers.hiding) } ?: return
    WhatIfCard(mv.name, w, m, modifier)
}

/** The card for sending [mate] in against [foe]: nothing when there's nothing to say. */
@Composable
internal fun SwitchWhatIfCard(mate: MonView, foe: MonView?, m: GbaTextMetrics, modifier: Modifier = Modifier) {
    if (foe == null) return
    val w = remember(mate, foe, Spoilers.hiding) { switchWhatIf(mate, foeForPreview(foe)) } ?: return
    WhatIfCard(mate.shownName, w, m, modifier, switching = true)
}
