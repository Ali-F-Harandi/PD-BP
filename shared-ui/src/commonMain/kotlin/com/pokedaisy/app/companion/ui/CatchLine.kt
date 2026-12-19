package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.pokedaisy.app.companion.data.BallChance
import com.pokedaisy.app.companion.data.CatchChance
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.theme.gbaFocusRing

/**
 * Battle INFO's CATCH line ([CatchChance]): each kind of ball in the bag with the game's chance to catch the foe, best
 * first. What fits the line shows; past that a "+N" tag says how many more, and a tap on the line lists them all (a tap
 * again folds it back).
 */
@Composable
internal fun CatchLine(
    chances: List<BallChance>, m: GbaTextMetrics, small: GbaTextMetrics, modifier: Modifier = Modifier,
    /** Inside the line's tappable area: the D-pad's ring goes round it, not over the words. */
    padding: androidx.compose.foundation.layout.PaddingValues = androidx.compose.foundation.layout.PaddingValues(),
) {
    if (chances.isEmpty()) return
    val u = m.u
    var open by remember(chances.map { it.itemId }) { mutableStateOf(false) }
    var hidden by remember(chances.map { it.itemId }) { mutableStateOf(0) }
    val tappable = open || hidden > 0
    // No ripple (it greyed the cell); the D-pad's focus gets the ring.
    val noRipple = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val focused by noRipple.collectIsFocusedAsState()
    Row(
        modifier
            .then(if (tappable) Modifier.gbaFocusRing(focused, PixelRoundedShape(u * 3))
                .soundClickable(noRipple, null) { open = !open } else Modifier)
            .semantics { if (tappable) contentDescription = tr(if (open) "Show fewer balls" else "Show every ball") }
            .padding(padding),
        verticalAlignment = Alignment.Top,
    ) {
        // Level with the first line of balls, however many lines they take.
        androidx.compose.foundation.layout.Box(Modifier.height(u * CATCH_ICON), contentAlignment = Alignment.CenterStart) {
            GbaText(tr("CATCH"), OptionColors.label, OptionColors.labelShadow, small, maxLines = 1)
        }
        Spacer(Modifier.width(u * 4))
        CatchChips(chances, open, small, u, onHidden = { hidden = it })
    }
}

/** The balls laid out along the line: all of them wrapped onto more lines when [open], else those that fit and a "+N" tag
 * for the rest ([onHidden] hears how many that is). */
@Composable
private fun CatchChips(
    chances: List<BallChance>, open: Boolean, small: GbaTextMetrics, u: androidx.compose.ui.unit.Dp, onHidden: (Int) -> Unit,
) {
    val more = remember { intArrayOf(-1) }
    Layout(
        content = {
            chances.forEachIndexed { i, c -> CatchChip(c, best = i == 0, small, u) }
            // One "+N" tag per count it could show; the layout keeps the one it needs.
            for (n in 1 until chances.size) VerdictPill("+$n", VerdictGrey)
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val chips = measurables.take(chances.size).map { it.measure(loose) }
        val tags = measurables.drop(chances.size).map { it.measure(loose) }
        val gap = (u * 6).roundToPx()
        val max = constraints.maxWidth
        val lineH = chips.maxOf { it.height }
        if (open) {
            // Every ball, wrapped.
            var x = 0
            var y = 0
            val places = chips.map { p ->
                if (x > 0 && x + p.width > max) { x = 0; y += lineH + gap / 2 }
                (x to y).also { x += p.width + gap }
            }
            if (more[0] != 0) { more[0] = 0; onHidden(0) }
            layout(max, y + lineH) { chips.forEachIndexed { i, p -> p.place(places[i].first, places[i].second) } }
        } else {
            // As many as fit, keeping room for the "+N" tag when some don't.
            fun fits(k: Int): Boolean {
                val w = chips.take(k).sumOf { it.width } + gap * (k - 1).coerceAtLeast(0)
                val tag = if (k < chips.size) gap + tags[chips.size - k - 1].width else 0
                return w + tag <= max
            }
            val shown = (chips.size downTo 1).firstOrNull { fits(it) } ?: 1
            val left = chips.size - shown
            if (more[0] != left) { more[0] = left; onHidden(left) }
            layout(max, lineH) {
                var x = 0
                for (i in 0 until shown) { chips[i].place(x, 0); x += chips[i].width + gap }
                if (left > 0) tags[left - 1].let { it.place(x, (lineH - it.height) / 2) }
            }
        }
    }
}

/** One ball: its icon, then its chance (the best one in the value colour, the others plainer). */
@Composable
private fun CatchChip(c: BallChance, best: Boolean, small: GbaTextMetrics, u: androidx.compose.ui.unit.Dp) {
    Row(
        Modifier.semantics { contentDescription = "${c.name} ${CatchChance.percent(c.chance)}" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ItemIcon(c.iconAsset, u * CATCH_ICON, centerArt = true)
        GbaText(
            CatchChance.percent(c.chance),
            if (best) OptionColors.value else OptionColors.label,
            if (best) OptionColors.valueShadow else OptionColors.labelShadow,
            small, maxLines = 1,
        )
    }
}

/** A ball's icon on the line, in GBA pixels (the bag's are 24: two thirds keeps the line a text line and a bit). */
private const val CATCH_ICON = 16

/** Room inside the CATCH line's tappable area: the D-pad's ring ([gbaFocusRing], 4 dp flush inside the edge) and a little
 * more, so the ring never sits on the label or the first ball. */
internal fun catchLinePadding(m: GbaTextMetrics): androidx.compose.foundation.layout.PaddingValues =
    androidx.compose.foundation.layout.PaddingValues(horizontal = FOCUS_RING + m.u * 2, vertical = FOCUS_RING + m.u)

/** [gbaFocusRing]'s width. */
private val FOCUS_RING = androidx.compose.ui.unit.Dp(4f)
