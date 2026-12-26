package com.pokedaisy.app.companion.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import com.pokedaisy.app.companion.data.SnapshotView
import kotlin.time.TimeSource

/**
 * HUD > FADE WHILE WALKING ([com.pokedaisy.app.companion.FieldHudStyle.fade]): the HUD steps back to see-through once the player has
 * walked a moment, and stays so until the screen or the HUD is tapped (the user's call: standing still doesn't bring it
 * back). The hosts tell [tapped] of a finger on the screen, but not on a touch control: a phone's D-pad would wake it at
 * every step. All times in milliseconds of one steady clock.
 */
class HudFadeState(private val clock: () -> Long) {
    var faded by mutableStateOf(false)
        private set
    private var walkingSince = NEVER
    private var lastStep = NEVER
    private var tappedAt = NEVER

    /** The player was seen to move (a sample whose place isn't the last one's). */
    fun moved() {
        val now = clock()
        if (lastStep == NEVER || now - lastStep > PAUSE) walkingSince = now
        lastStep = now
        if (now - walkingSince >= WALK && (tappedAt == NEVER || now - tappedAt >= AFTER_TAP)) faded = true
    }

    /** A finger on the screen or the HUD: all of it back, for [AFTER_TAP] at least. */
    fun tapped() {
        tappedAt = clock()
        faded = false
    }

    /** Another game, or the setting off: from the start. */
    fun reset() {
        walkingSince = NEVER; lastStep = NEVER; tappedAt = NEVER
        faded = false
    }

    companion object {
        private const val NEVER = Long.MIN_VALUE

        /** Walked this long before it fades: a step or two to turn round doesn't. */
        const val WALK = 1500L

        /** Standing this long starts the walk over (the companion samples about once a second). */
        const val PAUSE = 2500L

        /** Whole for this long after a tap, walking or not: time to read it. */
        const val AFTER_TAP = 4000L
    }
}

private val started = TimeSource.Monotonic.markNow()

/** The running game's. */
val HudFade = HudFadeState { started.elapsedNow().inWholeMilliseconds }

/** How much of the HUD is left while walking. */
internal const val HUD_FADED = 0.35f
private const val FADE_OUT_MS = 1100
private const val FADE_IN_MS = 350

/** The HUD's alpha for FADE WHILE WALKING: read it while drawing. [hold]: something of the HUD's is open or being moved, so it's whole. */
@Composable
internal fun hudFadeAlpha(on: Boolean, hold: Boolean): State<Float> {
    LaunchedEffect(on) { if (!on) HudFade.reset() }
    val faded = on && !hold && HudFade.faded
    return animateFloatAsState(
        if (faded) HUD_FADED else 1f, tween(if (faded) FADE_OUT_MS else FADE_IN_MS, easing = FastOutSlowInEasing), label = "hud-fade",
    )
}

/** Tells [HudFade] of each sample the player's place changed in, while the HUD is [shown] (on the field). */
@Composable
internal fun HudFadeSteps(on: Boolean, shown: Boolean, snapshot: SnapshotView) {
    if (!on || !shown) return
    val place = listOf(snapshot.mapGroup, snapshot.mapNum, snapshot.x, snapshot.y)
    val last = remember { arrayOfNulls<List<Int>>(1) }
    LaunchedEffect(place) {
        if (last[0] != null && last[0] != place) HudFade.moved()
        last[0] = place
    }
}

/** A host whose whole screen is Compose (iOS): each finger down in this box taps [HudFade], unless it's on [skip]'s
 * controls. Takes nothing from what's under it. */
fun Modifier.hudFadeTaps(skip: (Offset) -> Boolean): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val e = awaitPointerEvent(PointerEventPass.Initial)
            if (e.changes.any { it.changedToDownIgnoreConsumed() && !skip(it.position) }) HudFade.tapped()
        }
    }
}
