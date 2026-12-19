package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import com.pokedaisy.app.companion.data.MoveView
import com.pokedaisy.app.companion.data.typeLabel
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr

/*
 * Sun / Moon's battle buttons on one screen (Ultra Sun / Ultra Moon have the same touch screen), in the top screen's
 * bottom-right corner over the battle with nothing behind it, as [XyBattleCorner] does for X. Shapes and colours are
 * the game's (Ultra Sun headless, 2026-12-13/14), smooth, in its modern look: octagons on an ellipse, each in a thick
 * dark edge with a white line and a rim of its own darker tone inside it, a bevel and a gloss, its face in two tones
 * parted by a soft wave (FIGHT magenta over coral, POKéMON green over teal, BAG orange over yellow, RUN sky over deep
 * blue), the game's kind of emblem big and pale on it (flames, a ball, a swirl, paw prints: drawn here) and its word
 * white and italic in a dark edge. The game spreads them round its touch screen; in a corner FIGHT is a wide octagon
 * centred on top, the ball button right of it, and POKéMON, BAG and RUN three wider ones under it (the user's picks,
 * 2026-12-14). The moves are the game's cards: one column running off the screen's right edge, each card's left end a
 * point, the type's bright tone over its dark one, the name, the type's chip and "PP 35 / 35", the multiplier on the
 * foe in a dark tab hanging under the card as the game's "Effective"; the way back a round blue button at the bottom
 * left. The cursor is the game's red arrow, bobbing, the picked plate ringed in a breathing white glow. Run by
 * [DsBattleMenuState] with its `sm` keys ([smStep]).
 */

/** The actions' corner and its margin, in the 3DS top screen's pixels (of its 400 x 240): X's corner's height, wider
 * (the row under FIGHT wants the room); its scale goes by X's width ([SM_SCALE_W]), so a pixel here is one of X's. */
private const val SM_W = 174f
private const val SM_SCALE_W = 124f
private const val SM_H = 100f
/** The actions' height: RUN's flat bottom sits on the picture's bottom edge (its outline runs past it and is cut). */
private const val SM_ACT_H = 88f
private const val SM_MARGIN = 4f
/** A move card's height and the gap between two (four fill [SM_H]); its width, wider with each move's power on it. */
private const val SM_CARD_H = 22f
private const val SM_CARD_GAP = 3f
private const val SM_CARD_W = 116f
private const val SM_CARD_W_POWER = 136f
/** How far the move cards run past the picture's right edge (cut there): flush with the screen's edge, as the game's. */
private const val SM_BLEED = 6f
/** The way back's size, and the room left of the cards for it. */
private const val SM_BACK = 18f
private const val SM_BACK_ROOM = 20f
/** X's corner's least width in dp, which sets the least scale ([SM_SCALE_W] of these). */
private const val SM_MIN_DP = 170
/** The most of the picture's width [SM_MIN_DP] may stretch the actions to (X / Y's corner is about this on 4:3). */
private const val SM_MIN_SHARE = 0.38f

/** The plate shapes: a polygon of its own (the actions), or a card pointed on the left only (the move cards, which run
 * off the screen's right edge). */
private enum class SmShape { POLYGON, POINT_LEFT }

/** An action's place in the corner: its outline's corners (3DS pixels, in the corner), its box round them, its word's size. */
private class SmPlace(val action: Int, val corners: List<Offset>, val word: Float) {
    val rect = Rect(corners.minOf { it.x }, corners.minOf { it.y }, corners.maxOf { it.x }, corners.maxOf { it.y })
    /** The corners as shares of [rect] (0..1), to fit any box (the plate's layers inset it). */
    val shares = corners.map { Offset((it.x - rect.left) / rect.width, (it.y - rect.top) / rect.height) }
    /** The part of the plate on screen (RUN runs off the bottom). */
    val shown = Rect(rect.left, rect.top, rect.right, minOf(rect.bottom, SM_ACT_H))
    /** Its word's height: halfway between its upper slanted corners and its lower ones (or the picture's bottom edge,
     * which cuts RUN): the middle for a whole plate, below the slopes of its top for RUN (the user's call, 2026-12-14). */
    val wordY = (corners[1].y + minOf(corners[5].y, SM_ACT_H)) / 2f
}

/** An octagon round the oval centred at [cx], [cy], [a] across and [b] down each way: a corner at each end, at the top and
 * at the bottom, and four between, [diag] degrees round the oval from the ends; symmetric both ways. As the game's RUN
 * (measured off a picture of it, 2026-12-14): two shallow slopes up to a corner in the middle of the top, steep sides
 * below its slanted corners at about 50 degrees. */
private fun smOctagon(action: Int, word: Float, cx: Float, cy: Float, a: Float, b: Float, diag: Float) = SmPlace(
    action,
    listOf(0f, diag, 90f, 180f - diag, 180f, 180f + diag, 270f, 360f - diag).map {
        val t = it * kotlin.math.PI.toFloat() / 180f
        Offset(cx + a * kotlin.math.cos(t), cy - b * kotlin.math.sin(t))
    },
    word,
)

/** As the game's command screen, every plate that octagon (the user's picks, 2026-12-14: octagons first, even gaps
 * second): RUN centred at the bottom, its lower half off the picture's bottom edge (so it sits on it); FIGHT over it,
 * wider, its slanted corners at 40 degrees so its ends aren't sharp; POKéMON and BAG either side of RUN, under FIGHT's
 * ends. RUN shows about 2.7 times as wide as tall, its top corners a quarter of the way down (the user's picture, 2026-12-14).
 * The gaps between them are 4 to 6 pixels at their narrowest. The ball button ([SM_BALL]) sits right of FIGHT,
 * over BAG. */
private val SM_PLACES = listOf(
    smOctagon(0, 15f, 87f, 26f, 56f, 26f, 40f),
    smOctagon(2, 9f, 28f, 64f, 28f, 22f, 50f),
    smOctagon(3, 10f, 87f, SM_ACT_H, 41f, 30f, 48f),
    smOctagon(1, 10f, 146f, 64f, 28f, 22f, 50f),
)

/** The ball button's action (after FIGHT 0, BAG 1, POKéMON 2, RUN 3): the game's own, a round button with a Y on it at
 * the top left of its touch screen, which opens its ball panel; here right of FIGHT (the user's pick). */
const val SM_BALL = 4
private val SM_BALL_RECT = Rect(148f, 4f, 172f, 28f)

/** Where the D-pad goes from action [c], as the plates lie (FIGHT over POKéMON, RUN, BAG): the first of these that's
 * on (none: it stays), so DOWN from FIGHT finds POKéMON when there's no RUN, and the row steps over it. */
internal fun smStep(c: Int, k: MenuKey): List<Int> = when (c) {
    0 -> mapOf(MenuKey.DOWN to listOf(3, 2, 1), MenuKey.RIGHT to listOf(SM_BALL))
    SM_BALL -> mapOf(MenuKey.LEFT to listOf(0), MenuKey.DOWN to listOf(1))
    2 -> mapOf(MenuKey.UP to listOf(0), MenuKey.RIGHT to listOf(3, 1))
    3 -> mapOf(MenuKey.UP to listOf(0), MenuKey.LEFT to listOf(2), MenuKey.RIGHT to listOf(1))
    else -> mapOf(MenuKey.UP to listOf(0), MenuKey.LEFT to listOf(3, 2))
}[k].orEmpty()

/** An action's plate (FIGHT 0, BAG 1, POKéMON 2, RUN 3): its face's upper and lower tones, its word's edge. Sampled off
 * the game's command screen. */
private class SmAction(val word: String, val top: Color, val bottom: Color, val ink: Color)
private val SM_ACTIONS = listOf(
    SmAction(tk("FIGHT"), Color(0xFFFF4CF0), Color(0xFFFF6A5E), Color(0xFF6A0C2E)),
    SmAction(tk("BAG"), Color(0xFFF79A3C), Color(0xFFF7DE24), Color(0xFF5A3004)),
    SmAction(tk("POKéMON"), Color(0xFF5CC812), Color(0xFF00C88A), Color(0xFF0E4A22)),
    SmAction(tk("RUN"), Color(0xFF26B0F7), Color(0xFF1F52B8), Color(0xFF0E2A66)),
)
private val SM_EDGE = Color(0xFF14141A)
private val SM_ARROW = Color(0xFFE8303A)
private val SM_BACK_LIGHT = Color(0xFF84CFFF)
private val SM_BACK_DARK = Color(0xFF2E8AE8)

/** The move cards' upper tone by type, the game's own where sampled (Normal, Grass, Psychic, Water); the lower tone is
 * this darkened ([smCardDark]). */
private val SM_TYPES = mapOf(
    "NORMAL" to Color(0xFF8E7654), "FIRE" to Color(0xFFE0502A), "WATER" to Color(0xFF149E9D), "GRASS" to Color(0xFF96A605),
    "ELECTRIC" to Color(0xFFE2B000), "ICE" to Color(0xFF3EBCCC), "FIGHTING" to Color(0xFFCC5A1E), "POISON" to Color(0xFF9240B0),
    "GROUND" to Color(0xFFB07E2E), "FLYING" to Color(0xFF6A8ED8), "PSYCHIC" to Color(0xFFD9384D), "BUG" to Color(0xFF8C9E10),
    "ROCK" to Color(0xFF9C8648), "GHOST" to Color(0xFF5A48A0), "DRAGON" to Color(0xFF4A58C8), "DARK" to Color(0xFF4E4040),
    "STEEL" to Color(0xFF6A92A2), "FAIRY" to Color(0xFFE06CBE),
)

/** A card's lower tone: its upper one darkened, as the game's (Grass 0x96A605 over 0x1B4C00). */
private fun smCardDark(bright: Color): Color = lerp(bright, Color.Black, 0.62f)

/**
 * [state]'s menu as Sun / Moon's buttons in [picture]'s bottom-right corner (px in this box): [mode] 1 the actions, 2 the
 * moves; [idle] = nothing takes a tap now; [pulse] the cursor's bob, 0 .. 1.
 */
@Composable
fun SmBattleCorner(
    state: DsBattleMenuState, picture: Rect, mode: Int, idle: Boolean, moves: List<MoveView>, pulse: Float,
    /** BATTLE HINTS: each move's power on its card too. */
    power: Boolean = false,
    /** On the corner's own box: DsBattleMenu reports it to the touch controls. */
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val minP = with(density) { androidx.compose.ui.unit.Dp(SM_MIN_DP.toFloat()).toPx() } / SM_SCALE_W
    val cardW = if (power) SM_CARD_W_POWER else SM_CARD_W
    val cornerW = if (mode == 2) SM_BACK_ROOM + cardW else SM_W
    // The game's own scale (the picture's height), raised to the least size for touch, but never so far that the actions
    // take over [SM_MIN_SHARE] of the picture's width: on a 4:3 screen (the picture letterboxed, low) the least size made
    // them half the picture, over the player's Pokémon (the user's call, 2026-12-14). Never over half the picture.
    val p = maxOf(picture.height / 240f, minP.coerceAtMost(picture.width * SM_MIN_SHARE / SM_W))
        .coerceAtMost(picture.width * 0.5f / cornerW)
    fun dp(n: Float): Dp = with(density) { (n * p).toDp() }
    // The actions keep a margin from the picture's edge; the moves run off it.
    val left = picture.right - (cornerW + if (mode == 2) 0f else SM_MARGIN) * p
    // The moves keep a margin from the bottom; the actions sit on it (RUN cut there).
    val cornerH = if (mode == 2) SM_H else SM_ACT_H
    val top = picture.bottom - (cornerH + if (mode == 2) SM_MARGIN else 0f) * p
    val cut = Modifier.drawWithContent {
        if (mode == 2) clipRect(-size.width, -size.height, size.width, size.height * 2) { this@drawWithContent.drawContent() }
        else clipRect(-size.width, -size.height, size.width + SM_MARGIN * p, size.height) { this@drawWithContent.drawContent() }
    }
    Box(Modifier.offset(x = with(density) { left.toDp() }, y = with(density) { top.toDp() }).size(dp(cornerW), dp(cornerH)).then(cut).then(modifier)) {
        @Composable
        fun Place(x: Float, y: Float, w: Float, h: Float, content: @Composable () -> Unit) {
            Box(Modifier.offset(x = dp(x), y = dp(y)).size(dp(w), dp(h))) { content() }
        }
        if (mode == 1) {
            for (place in SM_PLACES) {
                val i = place.action
                if (i == 3 && state.second) {
                    // A double battle's second: the way back to the first, in RUN's place (whole: RUN's plate is cut by the edge).
                    Place(place.rect.center.x - SM_BACK / 2f, SM_ACT_H - SM_BACK - SM_MARGIN, SM_BACK, SM_BACK) { SmBackButton(!idle, p) { state.back() } }
                } else Place(place.rect.left, place.rect.top, place.rect.width, place.rect.height) {
                    SmPlate(i, place, state.actionCursor == i, state.actionEnabled(i) && !idle, p, pulse) {
                        state.actionCursor = i; state.pickAction(i)
                    }
                }
            }
            // The game's ball button (wild battles only, as the game's): right of FIGHT.
            if (state.actionEnabled(SM_BALL)) {
                Place(SM_BALL_RECT.left, SM_BALL_RECT.top, SM_BALL_RECT.width, SM_BALL_RECT.height) {
                    SmBallButton(state.actionCursor == SM_BALL, !idle, p, pulse, (SM_W + SM_MARGIN - SM_BALL_RECT.right + SM_BLEED) * p) {
                        state.actionCursor = SM_BALL; state.pickAction(SM_BALL)
                    }
                }
            }
        } else {
            for (i in 0..3) {
                Place(SM_BACK_ROOM, i * (SM_CARD_H + SM_CARD_GAP), cardW + SM_BLEED, SM_CARD_H) {
                    val move = moves.getOrNull(i)
                    SmMoveCard(move, state.moveCursor == i, move != null && state.moveEnabled(i) && !idle, p, pulse, power, SM_BLEED) {
                        state.moveCursor = i; state.pickMove(i)
                    }
                }
            }
            Place(0f, SM_H - SM_BACK, SM_BACK, SM_BACK) { SmBackButton(!idle, p) { state.back() } }
        }
    }
}

/** [shape]'s outline in [r] (px): [corners] (shares of the box, [SmPlace.shares]) with rounded corners, or a card whose
 * left end is a point [t] deep. */
private fun smPath(shape: SmShape, r: Rect, t: Float = 0f, corners: List<Offset> = emptyList()): Path = Path().apply {
    val mid = r.top + r.height * 0.5f
    when (shape) {
        SmShape.POLYGON -> {
            // Its corners rounded: each side stops short of a corner by a share of the shorter side there, a curve
            // through the corner joins it to the next (the user's call, 2026-12-14: sharp corners looked harsh).
            val v = corners.map { Offset(r.left + it.x * r.width, r.top + it.y * r.height) }
            fun cut(from: Offset, to: Offset, by: Float) = from + (to - from) * (by / (to - from).getDistance().coerceAtLeast(1e-6f))
            val n = v.size
            for (i in 0 until n) {
                val prev = v[(i + n - 1) % n]
                val at = v[i]
                val next = v[(i + 1) % n]
                val by = minOf((at - prev).getDistance(), (next - at).getDistance()) * SM_CORNER
                val inn = cut(at, prev, by)
                val out = cut(at, next, by)
                if (i == 0) moveTo(inn.x, inn.y) else lineTo(inn.x, inn.y)
                quadraticBezierTo(at.x, at.y, out.x, out.y)
            }
        }
        SmShape.POINT_LEFT -> {
            moveTo(r.left + t, r.top); lineTo(r.right, r.top); lineTo(r.right, r.bottom); lineTo(r.left + t, r.bottom)
            lineTo(r.left, mid)
        }
    }
    close()
}

/** How much of a side each rounded corner takes, from each end: a little, so they're soft but still corners (0.3 was
 * too round, the user's call, 2026-12-14). */
private const val SM_CORNER = 0.12f

/** Where [place]'s outline is leftmost at height [y] (3DS pixels in the corner): its arrow points there. */
private fun smLeftAt(place: SmPlace, y: Float): Float {
    val v = place.corners
    var best = Float.MAX_VALUE
    for (i in v.indices) {
        val a = v[i]
        val b = v[(i + 1) % v.size]
        if ((a.y - y) * (b.y - y) > 0f || a.y == b.y) continue
        best = minOf(best, a.x + (b.x - a.x) * (y - a.y) / (b.y - a.y))
    }
    return if (best == Float.MAX_VALUE) place.rect.left else best
}

/** A plate's layers, as the game's: a soft shadow; an edge; the face in [top]'s tone with [bottom]'s rising under it in a
 * soft wave toward the right; a bevel (light along the top edge, dark along the bottom) and a gloss in the upper left.
 * [thick]: the actions' edge, measured off the game's RUN (the user's call, 2026-12-14: the thin one read too light): a
 * band of the plate's own deep tone about 2.2 pixels wide, then a bright line of its light tone; a white ring outside it. Else the move
 * cards' thin one: near-black, a white line, a rim of the plate's darker tone. [shape] gives the outline for a box; the
 * face's outline back. */
private fun DrawScope.drawSmPlate(top: Color, bottom: Color, p: Float, shape: (Rect) -> Path, thick: Boolean = false): Path {
    val all = Rect(0f, 0f, size.width, size.height)
    val outer = Stroke(2.8f * p, join = StrokeJoin.Round)
    translate(0.6f * p, 1.4f * p) {
        drawPath(shape(all), Color.Black.copy(alpha = 0.38f))
        if (thick) drawPath(shape(all), Color.Black.copy(alpha = 0.38f), style = outer)
    }
    val f = if (thick) {
        // A white ring round it all, as the game's (the user's call, 2026-12-14), half of it outside the outline.
        drawPath(shape(all), Color(0xFFF4F8FC), style = outer)
        drawPath(shape(all), lerp(lerp(top, bottom, 0.5f), Color(0xFF0A0A28), 0.62f))
        drawPath(shape(all.deflate(2.2f * p)), lerp(top, Color.White, 0.4f))
        all.deflate(2.9f * p)
    } else {
        drawPath(shape(all), SM_EDGE)
        drawPath(shape(all.deflate(1.1f * p)), Color.White)
        drawPath(shape(all.deflate(1.7f * p)), lerp(bottom, Color.Black, 0.35f))
        all.deflate(2.2f * p)
    }
    val face = shape(f)
    drawPath(face, Brush.verticalGradient(listOf(lerp(top, Color.White, 0.08f), top), f.top, f.bottom))
    clipPath(face) {
        val w = f.width
        val h = f.height
        drawPath(Path().apply {
            moveTo(f.left, f.top + h * 0.74f)
            cubicTo(f.left + w * 0.3f, f.top + h * 0.82f, f.left + w * 0.5f, f.top + h * 0.3f, f.right, f.top + h * 0.44f)
            lineTo(f.right, f.bottom); lineTo(f.left, f.bottom); close()
        }, Brush.verticalGradient(listOf(bottom, lerp(bottom, Color.White, 0.1f)), f.top + h * 0.3f, f.bottom))
        // The bevel: the face's own outline again, light where it runs along the top, dark along the bottom.
        drawPath(face, Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.75f), 0.3f to Color.White.copy(alpha = 0f),
            0.7f to Color.Black.copy(alpha = 0f), 1f to Color.Black.copy(alpha = 0.4f), startY = f.top, endY = f.bottom,
        ), style = Stroke(2.4f * p))
        // The gloss: a soft light patch in the upper left.
        drawOval(
            Brush.radialGradient(listOf(Color.White.copy(alpha = 0.32f), Color.White.copy(alpha = 0f)), Offset(f.left + w * 0.25f, f.top + h * 0.12f), maxOf(w * 0.4f, 1f)),
            Offset(f.left - w * 0.15f, f.top - h * 0.3f), androidx.compose.ui.geometry.Size(w * 0.8f, h * 0.8f),
        )
    }
    return face
}

/** FIGHT, BAG, POKéMON or RUN ([i]) at [place]: its plate with its emblem, its word white and italic; [on] the arrow at
 * its left and a white glow round it. */
@Composable
private fun SmPlate(i: Int, place: SmPlace, on: Boolean, enabled: Boolean, p: Float, pulse: Float, onClick: () -> Unit) {
    val a = SM_ACTIONS[i]
    val outline = { r: Rect -> smPath(SmShape.POLYGON, r, corners = place.shares) }
    Box(
        Modifier.fillMaxSize().alpha(if (enabled) 1f else 0.5f)
            .drawBehind {
                if (on) drawSmGlow(outline(Rect(0f, 0f, size.width, size.height)), p, pulse)
                val face = drawSmPlate(a.top, a.bottom, p, outline, thick = true)
                clipPath(face) { drawSmEmblem(i, face.getBounds(), p) }
            }
            .drawWithContent {
                drawContent()
                // At the outline's left edge, halfway down the part on screen.
                val y = place.shown.center.y
                if (on) drawSmArrow(Offset((smLeftAt(place, y) - place.rect.left + 1f) * p, (y - place.rect.top) * p), p, pulse)
            },
    ) {
        // Taps inside the outline only: the plates' boxes overlap where they fit into each other.
        Box(
            Modifier.matchParentSize().clip(GenericShape { size, _ -> addPath(outline(Rect(0f, 0f, size.width, size.height))) })
                .clickable(remember { MutableInteractionSource() }, null, enabled = enabled, onClick = onClick),
        )
        // The word at [SmPlace.wordY].
        XyText(
            tr(a.word).uppercase(), place.word * p, Color.White, a.ink, 0.9f * p,
            Modifier.align(Alignment.Center).offset(y = with(LocalDensity.current) { ((place.wordY - place.rect.center.y) * p).toDp() }),
            italic = true,
        )
    }
}

/** The picked plate's glow: white round its outline, breathing with [pulse]. */
private fun DrawScope.drawSmGlow(outline: Path, p: Float, pulse: Float) {
    drawPath(outline, Color.White.copy(alpha = 0.25f + 0.25f * pulse), style = Stroke(5f * p, join = StrokeJoin.Round))
    drawPath(outline, Color.White.copy(alpha = 0.6f + 0.35f * pulse), style = Stroke(2.4f * p, join = StrokeJoin.Round))
}

/** An action's emblem, big and pale on [face] toward its right end, cut by the plate's edge as the game's are: FIGHT a
 * flame, POKéMON a ball, BAG a swirl, RUN two paw prints. Our own drawings of the game's kind of emblem. */
private fun DrawScope.drawSmEmblem(i: Int, face: Rect, p: Float) {
    val ink = Color.White.copy(alpha = 0.3f)
    // Its size from the plate's height, but never past most of its width (a tall FIGHT would be all flame).
    val h = minOf(face.height, face.width * 0.55f)
    when (i) {
        0 -> {
            // A row of tongues of flame rising along the right half, the middle ones tallest.
            val cx = face.right - h * 1.05f
            for ((dx, tall, wide) in listOf(
                Triple(-1.3f, 0.6f, 0.26f), Triple(-0.8f, 0.9f, 0.34f), Triple(-0.25f, 1.15f, 0.42f), Triple(0.35f, 1.0f, 0.38f), Triple(0.9f, 0.75f, 0.3f),
            )) {
                val x = cx + dx * h
                val base = face.bottom + h * 0.08f
                val tip = base - tall * h
                drawPath(Path().apply {
                    moveTo(x - wide * h, base)
                    quadraticBezierTo(x - wide * h * 1.1f, base - tall * h * 0.55f, x + wide * h * 0.15f, tip)
                    quadraticBezierTo(x + wide * h * 0.35f, base - tall * h * 0.45f, x + wide * h, base)
                    close()
                }, ink)
            }
        }
        2 -> {
            // A ball: its ring, the band across and the button in the middle.
            val r = h * 1.05f
            val c = Offset(face.right - r * 0.55f, face.center.y + h * 0.15f)
            val line = Stroke(r * 0.16f)
            drawCircle(ink, r, c, style = line)
            drawLine(ink, Offset(c.x - r, c.y), Offset(c.x - r * 0.34f, c.y), r * 0.16f)
            drawLine(ink, Offset(c.x + r * 0.34f, c.y), Offset(c.x + r, c.y), r * 0.16f)
            drawCircle(ink, r * 0.26f, c, style = line)
        }
        1 -> {
            // A swirl: a disc with six curved blades turning round it.
            val r = h * 1.05f
            val c = Offset(face.right - r * 0.55f, face.center.y + h * 0.1f)
            drawCircle(ink, r * 0.28f, c)
            for (k in 0 until 6) {
                val a0 = k * kotlin.math.PI.toFloat() / 3f
                fun pt(rad: Float, ang: Float) = Offset(c.x + rad * kotlin.math.cos(ang), c.y + rad * kotlin.math.sin(ang))
                drawPath(Path().apply {
                    val s0 = pt(r * 0.38f, a0)
                    moveTo(s0.x, s0.y)
                    val m = pt(r * 0.95f, a0 + 0.25f); val e = pt(r * 1.02f, a0 + 0.85f)
                    quadraticBezierTo(m.x, m.y, e.x, e.y)
                    val m2 = pt(r * 0.7f, a0 + 0.55f); val s1 = pt(r * 0.38f, a0 + 0.55f)
                    quadraticBezierTo(m2.x, m2.y, s1.x, s1.y)
                    close()
                }, ink)
            }
        }
        3 -> {
            // Two paw prints walking off to the right: a pad and three toes each.
            val u = minOf(h * 0.3f, face.width * 0.11f)
            for ((cx, cy) in listOf(face.left + face.width * 0.3f to face.center.y + u * 1.6f, face.left + face.width * 0.75f to face.center.y + u * 0.6f)) {
                drawOval(ink, Offset(cx - u * 1.1f, cy - u * 0.2f), androidx.compose.ui.geometry.Size(u * 2.2f, u * 1.7f))
                for ((tx, ty) in listOf(-1.15f to -1.05f, 0f to -1.6f, 1.15f to -1.05f)) {
                    drawCircle(ink, u * 0.5f, Offset(cx + tx * u, cy + ty * u))
                }
            }
        }
    }
}

/** A move as the game's card: its left end a point, the type's bright tone over its dark one parted by a soft wave, the
 * name in white, then the type's chip and "PP 35 / 35" (and its power, BATTLE HINTS); its multiplier on the foe in a dark
 * tab hanging under the card's right end, as the game's "Effective"; [on] the arrow at its point and a white glow. */
@Composable
private fun SmMoveCard(move: MoveView?, on: Boolean, enabled: Boolean, p: Float, pulse: Float, power: Boolean, bleed: Float, onClick: () -> Unit) {
    val type = move?.let { SM_TYPES[it.type.uppercase()] ?: com.pokedaisy.app.companion.ui.theme.AppColors.typeColors[it.type] } ?: Color(0xFF8E8E8E)
    val density = LocalDensity.current
    fun dp(n: Float) = with(density) { (n * p).toDp() }
    val tip = SM_CARD_H * 0.3f
    val outline = { r: Rect -> smPath(SmShape.POINT_LEFT, r, tip * p) }
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize().alpha(if (move != null && enabled) 1f else 0.45f)
                .drawBehind {
                    if (on) drawSmGlow(outline(Rect(0f, 0f, size.width, size.height)), p, pulse)
                    drawSmPlate(type, smCardDark(type), p, outline)
                }
                .drawWithContent {
                    drawContent()
                    if (on) drawSmArrow(Offset(1f * p, size.height * 0.5f), p, pulse)
                }
                .clickable(remember { MutableInteractionSource() }, null, enabled = move != null && enabled, onClick = onClick)
                .padding(start = dp(tip + 1f), end = dp(4f + bleed), top = dp(2f), bottom = dp(2.4f)),
        ) {
            if (move == null) return@Box
            val ink = lerp(type, Color.Black, 0.75f)
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxWidth().weight(0.5f), contentAlignment = Alignment.CenterStart) {
                    XyText(move.name, 8.6f * p, Color.White, ink, 0.55f * p)
                }
                Row(Modifier.fillMaxWidth().weight(0.5f), verticalAlignment = Alignment.CenterVertically) {
                    // The type's chip: a white rim round the type's colour paled, its word white in a dark edge.
                    Box(
                        Modifier.drawBehind {
                            drawRoundRect(Color(0xFFF6F6F6), cornerRadius = CornerRadius(size.height / 2))
                            val i = insetRect(0.6f * p)
                            drawRoundRect(Brush.verticalGradient(listOf(lerp(type, Color.White, 0.45f), lerp(type, Color.White, 0.15f)), i.top, i.bottom), i.topLeft, i.size, CornerRadius(i.height / 2))
                        }.padding(horizontal = dp(2.4f), vertical = dp(0.3f)),
                    ) { XyText(typeLabel(move.type), 4.8f * p, Color.White, lerp(type, Color.Black, 0.55f), 0.45f * p, spacing = 0.05f) }
                    val pp = if (move.maxPp > 0) "${move.pp} / ${move.maxPp}" else "${move.pp}"
                    Box(Modifier.padding(start = dp(2.5f))) {
                        XyText(tr("PP {0}", pp), 7f * p, Color.White, ink, 0.45f * p, weight = FontWeight.Medium)
                    }
                    if (power) Box(Modifier.weight(1f).padding(start = dp(2f)), contentAlignment = Alignment.CenterEnd) {
                        XyText(tr("PWR {0}", powerLabel(move.power)), 6.4f * p, Color.White, ink, 0.45f * p, weight = FontWeight.Medium)
                    }
                }
            }
        }
        // The multiplier on the foe (BATTLE HINTS) in a dark tab hanging under the card's right end.
        if (move != null) androidx.compose.foundation.layout.Row(Modifier.align(Alignment.BottomEnd).offset(x = dp(-5f - bleed), y = dp(3.6f))) {
            for (v in foeMarks(move.vs)) Box(
                Modifier
                    .drawBehind {
                        val r = CornerRadius(size.height * 0.5f)
                        drawRoundRect(SM_EDGE, cornerRadius = r)
                        val f = insetRect(0.6f * p)
                        drawRoundRect(Color(0xFF34343E), f.topLeft, f.size, CornerRadius(f.height * 0.5f))
                        drawRect(verdictColor(v.pct), Offset(f.left + f.height * 0.4f, f.bottom - 0.8f * p), androidx.compose.ui.geometry.Size(f.width - f.height * 0.8f, 0.8f * p))
                    }.padding(horizontal = dp(3.4f), vertical = dp(0.4f)),
            ) { XyText(v.label, 6f * p, Color.White, Color.Black.copy(alpha = 0.45f), 0.35f * p, weight = FontWeight.Medium) }
        }
    }
}

/** The ball button: a round button in the plates' build (dark edge, white line, a deep blue face) holding a ball of our
 * own drawing, red over white with its band and button, the game's Y badge at its lower right; [on] the white glow (an
 * arrow at its left would point into FIGHT). */
@Composable
private fun SmBallButton(on: Boolean, enabled: Boolean, p: Float, pulse: Float, tail: Float, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxSize().alpha(if (enabled) 1f else 0.5f)
            .drawBehind {
                val c = center
                val r = size.minDimension / 2
                // Its container, as the game's (sampled off a picture of it, 2026-12-14): a box with round corners, a
                // white edge (the user's call), sky blue from teal at the top to pale at the bottom over a lighter band and a white
                // line; running on [tail] past its box to the picture's right edge (cut there), the ball where it was.
                val k = r * 0.85f  // nearly the ball's own curve (the user's call)
                fun body(by: Float) = Path().apply {
                    addRoundRect(androidx.compose.ui.geometry.RoundRect(
                        Rect(by - 1.5f * p, by, size.width + tail, size.height - by),
                        topLeft = CornerRadius(k - by), bottomLeft = CornerRadius(k - by),
                    ))
                }
                if (on) {
                    drawPath(body(0f), Color.White.copy(alpha = 0.25f + 0.25f * pulse), style = Stroke(5f * p))
                    drawPath(body(0f), Color.White.copy(alpha = 0.6f + 0.35f * pulse), style = Stroke(2.4f * p))
                }
                translate(0.6f * p, 1.4f * p) { drawPath(body(0f), Color.Black.copy(alpha = 0.38f)) }
                drawPath(body(0f), Color(0xFFF4F8FC))
                val f = body(1.3f * p)
                drawPath(f, Brush.verticalGradient(
                    0f to Color(0xFF2BC6C4), 0.14f to Color(0xFF3CAFEA), 0.3f to Color(0xFF4BAAFB), 0.65f to Color(0xFF74C0FC),
                    0.8f to Color(0xFF96D2FD), 0.82f to Color(0xFF63B5FB), 0.86f to Color(0xFF9FD0FD), 0.93f to Color(0xFFA4D4FD),
                    0.95f to Color(0xFFE9F1E4), 1f to Color(0xFFE9F1E4), startY = 1.3f * p, endY = size.height - 1.3f * p,
                ))
                // A little shade down its left side, as the game's.
                clipPath(f) {
                    drawRect(Brush.horizontalGradient(listOf(Color(0xFF1C4C80).copy(alpha = 0.45f), Color.Transparent), 0f, 3f * p))
                }
                // The ball.
                val b = r * 0.62f
                val bc = c + Offset(0f, 0.3f * p)
                drawCircle(Color(0xFF14141A), b + 0.9f * p, bc)
                clipPath(Path().apply { addRect(Rect(bc.x - b, bc.y - b, bc.x + b, bc.y)) }) {
                    drawCircle(Brush.verticalGradient(listOf(Color(0xFFFF6A5A), Color(0xFFD8202A)), bc.y - b, bc.y), b, bc)
                }
                clipPath(Path().apply { addRect(Rect(bc.x - b, bc.y, bc.x + b, bc.y + b)) }) {
                    drawCircle(Brush.verticalGradient(listOf(Color.White, Color(0xFFD8D8E0)), bc.y, bc.y + b), b, bc)
                }
                drawLine(Color(0xFF14141A), Offset(bc.x - b, bc.y), Offset(bc.x + b, bc.y), 1.3f * p)
                drawCircle(Color(0xFF14141A), b * 0.36f, bc)
                drawCircle(Color.White, b * 0.22f, bc)
                drawCircle(Color.White.copy(alpha = 0.55f), b * 0.22f, bc + Offset(-b * 0.42f, -b * 0.5f))
            }
            .clickable(remember { MutableInteractionSource() }, null, enabled = enabled, onClick = onClick),
    ) {
        // The game's Y on it, an orange disc at its lower right (the Y button presses it too: [DsBattleMenuState]).
        val density = LocalDensity.current
        Box(
            Modifier.align(Alignment.BottomEnd).offset(x = with(density) { (3f * p).toDp() }, y = with(density) { (3f * p).toDp() })
                .size(with(density) { (11f * p).toDp() })
                .drawBehind {
                    val r = size.minDimension / 2
                    drawCircle(SM_EDGE, r)
                    drawCircle(Color.White, r - 0.8f * p)
                    drawCircle(Brush.verticalGradient(listOf(Color(0xFFFFB648), Color(0xFFE8801C))), r - 1.4f * p)
                },
            contentAlignment = Alignment.Center,
        ) { XyText("Y", 7f * p, Color.White, Color(0xFF7A3A04), 0.5f * p, weight = FontWeight.Bold) }
    }
}

/** The way back: the game's blue button with the white return arrow, round here. */
@Composable
private fun SmBackButton(enabled: Boolean, p: Float, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxSize().alpha(if (enabled) 1f else 0.5f)
            .drawBehind {
                val face = drawRoundButton(XyAction("", SM_BACK_LIGHT, SM_BACK_DARK, Color(0xFF2A78D8), Color.White), p, ring = 0.8f * p, silver = 1.4f * p)
                drawGloss(face, 0.16f, 0.5f)
                val w = size.width
                val h = size.height
                val line = Stroke(w * 0.12f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                val path = Path().apply {
                    moveTo(w * 0.64f, h * 0.30f)
                    lineTo(w * 0.64f, h * 0.46f)
                    quadraticBezierTo(w * 0.64f, h * 0.60f, w * 0.50f, h * 0.60f)
                    lineTo(w * 0.40f, h * 0.60f)
                }
                val head = Path().apply {
                    moveTo(w * 0.24f, h * 0.60f)
                    lineTo(w * 0.43f, h * 0.45f)
                    lineTo(w * 0.43f, h * 0.75f)
                    close()
                }
                for ((c, dy) in listOf(Color(0xFF173E80) to 0.8f * p, Color.White to 0f)) translate(0f, dy) {
                    drawPath(path, c, style = line)
                    drawPath(head, c)
                }
            }
            .clickable(remember { MutableInteractionSource() }, null, enabled = enabled, onClick = onClick),
    )
}

/** The game's cursor: a red arrow pointing right, its tip at [tip], in a white edge, bobbing towards it with [pulse]. */
private fun DrawScope.drawSmArrow(tip: Offset, p: Float, pulse: Float) {
    val s = 9f * p
    val bob = (1f - pulse) * 2f * p
    val x = tip.x - bob
    val path = Path().apply {
        moveTo(x, tip.y)
        lineTo(x - s, tip.y - s * 0.5f)
        lineTo(x - s * 0.72f, tip.y)
        lineTo(x - s, tip.y + s * 0.5f)
        close()
    }
    drawPath(path, Color.Black.copy(alpha = 0.4f), style = Stroke(2.6f * p, join = StrokeJoin.Round))
    drawPath(path, Color.White, style = Stroke(1.4f * p, join = StrokeJoin.Round))
    drawPath(path, SM_ARROW)
}
