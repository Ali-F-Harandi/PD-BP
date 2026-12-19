package com.pokedaisy.app.companion.ui

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.delay

/** Whether the companion UI hosting step/blink animations is currently visible on screen. */
val LocalCompanionVisible = compositionLocalOf { true }

/**
 * Steps of [stepMs] counted from 0, for the companion's never-ending step animations (blinks, ticking clocks, pixel pulses,
 * backdrops moving a few times a second). Between steps it sleeps rather than waiting on every frame: on iOS each frame a
 * coroutine waits on is a whole redraw of the Compose screen, up to 120 a second on a ProMotion iPhone, whether or not
 * anything changed. It reads the time on the frame clock (an infinite transition followed the device's animation speed
 * setting) through [withInfiniteAnimationFrameNanos], so a Compose test's infinite-animation policy stops it before it ever
 * sleeps and screenshot tests still go idle.
 */
@Composable
fun rememberSteps(stepMs: Int, enabled: Boolean = true): State<Long> {
    val step = remember { mutableLongStateOf(0L) }
    // When the count started, kept while the companion is hidden: shown again, it goes on where the time puts it
    // rather than from 0 (Long.MIN_VALUE = not started).
    val started = remember(stepMs) { longArrayOf(Long.MIN_VALUE) }
    val visible = LocalCompanionVisible.current
    if (enabled && visible && stepMs > 0) {
        LaunchedEffect(stepMs) {
            val len = stepMs * 1_000_000L
            val start = withInfiniteAnimationFrameNanos { t -> if (started[0] == Long.MIN_VALUE) started[0] = t; started[0] }
            while (true) {
                val now = withInfiniteAnimationFrameNanos { t -> step.longValue = (t - start) / len; t }
                delay((len - (now - start) % len) / 1_000_000L + 1)
            }
        }
    } else if (!enabled || stepMs <= 0) {
        SideEffect { step.longValue = 0L; started[0] = Long.MIN_VALUE }
    }
    return step
}

/**
 * Where a [cycleMs] loop is, 0 .. 1 in [steps] steps ([reverse]: out and back, each way [cycleMs]), for an animation
 * that would otherwise run every frame: [steps] a cycle is all it's drawn.
 */
@Composable
fun rememberLoopPhase(cycleMs: Int, steps: Int, reverse: Boolean = false, enabled: Boolean = true): State<Float> {
    val count = rememberSteps(cycleMs / steps, enabled)
    return remember(count, steps, reverse) {
        derivedStateOf {
            if (!reverse) (count.value % steps).toFloat() / steps
            else {
                val i = (count.value % (2L * steps)).toInt()
                (if (i < steps) i else 2 * steps - i).toFloat() / steps
            }
        }
    }
}

/**
 * A flag that flips every [halfPeriodMs] (false first) - the game's two-frame sprite animations (party icons, the map
 * cursor). It changes only on a flip, so whatever draws from it redraws then, not every frame (a 60 Hz frame counter read
 * in a Canvas redrew the whole companion screen 60 times a second).
 */
@Composable
fun rememberBlink(halfPeriodMs: Int, enabled: Boolean = true): State<Boolean> {
    val steps = rememberSteps(halfPeriodMs, enabled)
    return remember(steps) { derivedStateOf { steps.value % 2 == 1L } }
}

/** GBA frames (60 per second) to milliseconds. */
fun gbaFramesMs(frames: Int): Int = frames * 1000 / 60

/** How long a party icon holds a pose, for [PartySlotLayout.ICON_FRAME_TICKS]' [ticks]. UpdateMonIconFrame shows a pose, then
 * counts its duration down to 0 before it looks again, and the loop's jump takes a frame of its own: a cycle is 2 x ticks + 3
 * frames (15 at full HP, a quarter longer than the table's 12). */
fun partyIconPoseMs(ticks: Int): Int = (2 * ticks + 3) * 1000 / 120
