package com.pokedaisy.app.companion.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import kotlin.test.*
import kotlin.time.TimeSource
import kotlinx.coroutines.*

/**
 * A looping animation asks Compose for a frame only when its step changes: on iOS every frame asked for is a Metal redraw,
 * at up to 120 a second on a ProMotion screen. Drives a 120 Hz clock in real time for a second and counts the frames
 * something waited for.
 */
class LoopRedrawTest {
    private class EmptyApplier : AbstractApplier<Unit>(Unit) {
        override fun insertBottomUp(index: Int, instance: Unit) {}
        override fun insertTopDown(index: Int, instance: Unit) {}
        override fun move(from: Int, to: Int, count: Int) {}
        override fun remove(index: Int, count: Int) {}
        override fun onClear() {}
    }

    /** Where the content puts what it read, so the read happens in composition. */
    private var seen: Any? = null

    /** Frames something waited for during one second of a 120 Hz display. */
    private fun framesWanted(content: @Composable () -> Unit): Int = runBlocking {
        val clock = BroadcastFrameClock()
        val recomposer = Recomposer(coroutineContext + clock)
        val composition = Composition(EmptyApplier(), recomposer)
        val runner = launch(clock, start = CoroutineStart.UNDISPATCHED) { recomposer.runRecomposeAndApplyChanges() }
        try {
            composition.setContent(content)
            val start = TimeSource.Monotonic.markNow()
            var wanted = 0
            var time = 0L
            // Let the composition start its loops before counting.
            repeat(4) { Snapshot.sendApplyNotifications(); yield(); time += 8_333_333; clock.sendFrame(time) }
            val counting = TimeSource.Monotonic.markNow()
            while (counting.elapsedNow().inWholeMilliseconds < 1000) {
                delay(8)
                Snapshot.sendApplyNotifications()
                yield()
                time = 1_000_000L * start.elapsedNow().inWholeMilliseconds
                if (clock.hasAwaiters) { wanted++; clock.sendFrame(time) }
            }
            wanted
        } finally { composition.dispose(); recomposer.cancel(); runner.join() }
    }

    @Test fun anInfiniteTransitionWantsEveryFrame() {
        val frames = framesWanted {
            val t = rememberInfiniteTransition().animateFloat(0f, 1f, infiniteRepeatable(tween(1000, easing = LinearEasing), RepeatMode.Restart)).value
            SideEffect { seen = t }
        }
        println("baseline: $frames frames a second"); assertTrue(frames > 60, "baseline: $frames frames")
    }

    @Test fun aBlinkWantsAFrameOnlyWhenItFlips() {
        val frames = framesWanted { val on = rememberBlink(500).value; SideEffect { seen = on } }
        println("blink: $frames frames a second"); assertTrue(frames <= 6, "blink: $frames frames")
    }

    @Test fun aLoopPhaseWantsAFrameAStep() {
        // 10 steps a second: about 10 frames, never one a refresh.
        val frames = framesWanted { val p = rememberLoopPhase(1000, 10).value; SideEffect { seen = p } }
        println("loop phase: $frames frames a second"); assertTrue(frames in 5..25, "loop phase: $frames frames")
    }
}
