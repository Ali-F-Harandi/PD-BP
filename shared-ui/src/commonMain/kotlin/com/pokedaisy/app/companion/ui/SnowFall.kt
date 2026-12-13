package com.pokedaisy.app.companion.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Snow in front of the app's own pages ([SnowOver]) while a theme with [com.pokedaisy.app.companion.ui.theme.ThemeSpec.snow] is worn
 * (CHRISTMAS; the user's request, 2026-12-01): pixel flakes falling at their own speeds and swaying, in whole pixel
 * steps, each a little pixel snowflake (three sizes: a star, a bigger star, a flake with side branches). A layer of its own, moved [TICKS_PER_S] times a second (the backdrop under it keeps its 4), so a step redraws
 * the flakes alone. Never in a game, and not with LIGHT COMPANION (a weak device). Each flake has a soft blue shadow a pixel
 * down and right, so it shows on a white window too. The sprites are made once, so a step is one image a flake.
 */
/**
 * [content] with a theme's snow falling in front of it (CHRISTMAS; the user's call, 2026-12-01: in front, not behind): the
 * app's own screens wrap their content in it (the library, Settings, the save editor, CUSTOMIZE, the launcher). Off in a
 * game ([OptionColors.inGame]) and with LIGHT COMPANION. The snow takes no touches: a drawing with no pointer input of its
 * own, every tap goes through to what's under it.
 */
@Composable
fun SnowOver(content: @Composable () -> Unit) {
    val snow = com.pokedaisy.app.companion.ui.theme.AppColors.theme.snow && !OptionColors.inGame &&
        !com.pokedaisy.app.companion.LightCompanion.on
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
        content()
        if (snow) SnowFall()
    }
}

@Composable
fun SnowFall(modifier: Modifier = Modifier.fillMaxSize()) {
    val sprites = SPRITES
    val clock = rememberInfiniteTransition(label = "snow")
    val raw = clock.animateFloat(
        0f, LOOP_S, infiniteRepeatable(tween((LOOP_S * 1000).toInt(), easing = LinearEasing), RepeatMode.Restart),
        label = "snow-clock",
    )
    // Read in the draw only, in steps: nothing is composed again, and the layer is drawn TICKS_PER_S times a second.
    val stepped = remember(raw) { derivedStateOf { floor(raw.value * TICKS_PER_S) / TICKS_PER_S } }
    Canvas(modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
        val t = stepped.value
        val u = max(1, (PIXEL_DP.dp.toPx()).roundToInt())
        val per = (CELL_DP.dp.toPx()).let { it * it }
        val count = (size.width * size.height / per).toInt().coerceIn(MIN_FLAKES, FLAKES.size)
        val margin = 12f * u
        for (i in 0 until count) {
            val f = FLAKES[i]
            val fall = f.speed.dp.toPx()
            val span = size.height + 2 * margin
            val y = ((f.y0 * span + fall * t) % span) - margin
            val sway = f.sway.dp.toPx() * sin(2 * PI * (t / f.period + f.phase)).toFloat()
            val x = f.x0 * size.width + sway
            val sprite = sprites[f.kind]
            // Whole pixel steps, like the rest of the pixel look; the sprite drawn at u screen pixels a pixel, unsmoothed.
            drawImage(
                sprite, dstOffset = IntOffset((floor(x / u) * u).toInt(), (floor(y / u) * u).toInt()),
                dstSize = IntSize(sprite.width * u, sprite.height * u), filterQuality = FilterQuality.None,
            )
        }
    }
}

private class Flake(val x0: Float, val y0: Float, val speed: Float, val sway: Float, val period: Float, val phase: Float, val kind: Int)

/** Every flake's place, speed (dp a second), sway (dp) and its period (s): made once from a fixed sequence, the same on every run. */
private val FLAKES: List<Flake> = run {
    var seed = 0x2545F491L
    fun next(): Float {
        seed = (seed * 6364136223846793005L + 1442695040888963407L)
        return ((seed ushr 33) and 0xFFFFFF).toFloat() / 0x1000000
    }
    List(MAX_FLAKES) {
        // Mostly small ones; the bigger the flake, the faster it falls (it's nearer).
        val r = next()
        val kind = when { r < 0.5f -> 0; r < 0.82f -> 1; else -> 2 }
        Flake(
            x0 = next(), y0 = next(),
            speed = 14f + kind * 8f + next() * 12f,
            sway = 4f + next() * 10f, period = 3f + next() * 4f, phase = next(),
            kind = kind,
        )
    }
}

/** The flakes, small to big: a five-pixel star, a seven-pixel one, a nine-pixel flake with side branches (ours). */
private val FLAKE_ROWS = listOf(
    listOf(
        "X.X.X",
        ".XXX.",
        "XXOXX",
        ".XXX.",
        "X.X.X",
    ),
    listOf(
        "...X...",
        ".X.X.X.",
        "..XXX..",
        "XXXOXXX",
        "..XXX..",
        ".X.X.X.",
        "...X...",
    ),
    listOf(
        "...X.X...",
        ".X..X..X.",
        "X.X.X.X.X",
        "...XXX...",
        ".XXXOXXX.",
        "...XXX...",
        "X.X.X.X.X",
        ".X..X..X.",
        "...X.X...",
    ),
)

/** A sprite a pixel bigger each way: the flake in white over its shadow, a pixel down and right. */
private fun sprite(rows: List<String>, shadow: Color): ImageBitmap {
    val n = rows.size + 1
    val px = IntArray(n * n)
    val snow = SNOW.toArgb()
    val ice = ICE.toArgb()
    val shade = shadow.toArgb()
    for ((y, row) in rows.withIndex()) for ((x, ch) in row.withIndex()) if (ch != '.') px[(y + 1) * n + x + 1] = shade
    for ((y, row) in rows.withIndex()) for ((x, ch) in row.withIndex()) when (ch) {
        'X' -> px[y * n + x] = snow
        'O' -> px[y * n + x] = ice
    }
    return imageBitmapOf(px, n, n)
}

private val SPRITES: List<ImageBitmap> by lazy { FLAKE_ROWS.map { sprite(it, SHADOW) } }

private val SNOW = Color(0xF2FFFFFF)
/** A flake's centre: a touch of ice blue. */
private val ICE = Color(0xFFD8ECFF)
/** A soft blue-grey a pixel down and right: enough to show a white flake on a white window, faint on a dark page. */
private val SHADOW = Color(0x9C7894BE)

/** The loop the clock runs round: long, so the snow's one jump back (every 10 minutes) is rare. */
private const val LOOP_S = 600f
private const val TICKS_PER_S = 15f
/** A snow pixel, in dp (a flake is 5 to 9 of them across). */
private const val PIXEL_DP = 1.5f
/** One flake for every square of this side (dp), between [MIN_FLAKES] and [MAX_FLAKES]. */
private const val CELL_DP = 90f
private const val MIN_FLAKES = 20
private const val MAX_FLAKES = 140
