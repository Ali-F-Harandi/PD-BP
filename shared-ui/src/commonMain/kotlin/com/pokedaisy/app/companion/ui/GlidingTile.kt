package com.pokedaisy.app.companion.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import com.pokedaisy.app.companion.LightCompanion
import com.pokedaisy.app.companion.LivePosition
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs

/**
 * The player's tile on [mapGroup] / [mapNum] as an [Offset] (tiles, x / y), gliding: [LivePosition.current] while it's on
 * that map, else [sampleX] / [sampleY]. A move of up to [GLIDE_MAX_TILES] (a few tiles between two reads in fast-forward)
 * glides there over [GLIDE_MS] at a steady speed (a new read on the way carries on from where it is); a longer jump or
 * LIGHT COMPANION moves at once. While the live read is already on another map (a door or a border crossed, the sample not
 * there yet) the head stays where it is: falling back to the sample there slid it back to where the player was a second
 * before. The live read is followed inside an effect, never read in composition, so a new tile redraws the picture only;
 * read the value inside a draw block.
 */
@Composable
fun rememberGlidingTile(mapGroup: Int, mapNum: Int, sampleX: Int, sampleY: Int): State<Offset> {
    val sample = Offset(sampleX.toFloat(), sampleY.toFloat())
    val anim = remember(mapGroup, mapNum) { Animatable(sample, Offset.VectorConverter) }
    val sampleNow = rememberUpdatedState(sample)
    LaunchedEffect(anim) {
        snapshotFlow {
            val live = LivePosition.current
            val target = when {
                live == null -> sampleNow.value
                live.mapGroup == mapGroup && live.mapNum == mapNum -> Offset(live.x.toFloat(), live.y.toFloat())
                else -> null
            }
            target to LightCompanion.on
        }.collectLatest { (target, light) ->
            if (target == null) return@collectLatest
            val from = anim.value
            if (light || abs(target.x - from.x) > GLIDE_MAX_TILES || abs(target.y - from.y) > GLIDE_MAX_TILES) {
                anim.snapTo(target)
            } else if (target != from) {
                anim.animateTo(target, tween(GLIDE_MS, easing = LinearEasing))
            }
        }
    }
    return anim.asState()
}

/** How long a glide to the newest tile takes: a little over a read's gap, so a walk reads as one steady movement. */
private const val GLIDE_MS = (LivePosition.POLL_MS * 7 / 5).toInt()
/** Further than this (tiles on either axis) between two reads is a jump, not a walk: a bike at 4x covers about 3 in
 * [LivePosition.POLL_MS]. A warp to another map always jumps (the glide is kept per map). */
private const val GLIDE_MAX_TILES = 8f
