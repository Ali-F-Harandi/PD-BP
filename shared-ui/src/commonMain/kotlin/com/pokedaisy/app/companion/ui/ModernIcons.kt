package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * VIEW MODERN's icons (the user's ask, 2026-11-19: "new modern icons"): our own drawings, smooth, on a 24-unit grid - a
 * glyph in one colour ([ModernIcon]: the nav rail, the header) or white on a gradient rounded square, like an app icon
 * ([ModernTile]: TOOLS, MORE). RETRO keeps the pixel drawings ([TabIcons], [ToolIcons]). No game's art or logo.
 */
enum class ModernGlyph(val top: Color, val low: Color) {
    GAMES(Color(0xFF6A9BF4), Color(0xFF3463D6)),
    TOOLS(Color(0xFFFFAE5C), Color(0xFFEE6A1E)),
    SETTINGS(Color(0xFF97A3BC), Color(0xFF5C6780)),
    /** The library's CLOUD. */
    CLOUD(Color(0xFF7CC8FF), Color(0xFF2F86E0)),
    PATCH(Color(0xFF5ED49A), Color(0xFF1F9E62)),
    LINK(Color(0xFFB08AF5), Color(0xFF7246D6)),
    EDIT(Color(0xFF5CCBF8), Color(0xFF1E7FE0)),
    /** LOOK AT A SAVE. */
    VIEW(Color(0xFF52D6C8), Color(0xFF00897B)),
    TRADE(Color(0xFFFF9474), Color(0xFFE2471F)),
    PALPARK(Color(0xFF86D263), Color(0xFF3A9A2C)),
    TRANSFER(Color(0xFF52D6C8), Color(0xFF00897B)),
    COLLECTION(Color(0xFFF69BBE), Color(0xFFD5205F)),
    /** TOOLS > VAULT. */
    VAULT(Color(0xFF7F9CF5), Color(0xFF3550C0)),
    PCGAME(Color(0xFF8E9CFF), Color(0xFF4652D6)),
    KITS(Color(0xFFFFD45C), Color(0xFFE09A1E)),
    /** TOOLS > RANDOMIZE. */
    RANDOM(Color(0xFF7ADB86), Color(0xFF2F8A3E)),
    HOME(Color(0xFF7FB2FF), Color(0xFF3D6FE0)),
    PARTY(Color(0xFFFF7A7A), Color(0xFFD63838)),
    DEX(Color(0xFFFF9466), Color(0xFFDD4A26)),
    MAP(Color(0xFF66D2A4), Color(0xFF1C9A6A)),
    BAG(Color(0xFFFFC85C), Color(0xFFEE861A)),
    BOXES(Color(0xFF7AB0FF), Color(0xFF3B6CE0)),
    GUIDE(Color(0xFFA596FF), Color(0xFF5848DE)),
    NUZLOCKE(Color(0xFFA2AABB), Color(0xFF5E6676)),
    HUNT(Color(0xFFFFE07A), Color(0xFFE8A010)),
    MISSIONS(Color(0xFF8FE08A), Color(0xFF2E9E46)),
    CARD(Color(0xFF5AD8EC), Color(0xFF169ABD)),
    STATES(Color(0xFFCB96F4), Color(0xFF8A48D6)),
    ACHIEVEMENTS(Color(0xFFFFD866), Color(0xFFE09C14)),
    BATTLE(Color(0xFFFF8A6B), Color(0xFFD23A2A)),
    /** Pokemon Conquest's LINKS tab. */
    LINKS(Color(0xFFF0B830), Color(0xFF3858C8)),
    /** Mystery Dungeon's DUNGEON and JOBS tabs. */
    DUNGEON(Color(0xFFE0A468), Color(0xFF9C5A24)),
    JOBS(Color(0xFF7FC8FF), Color(0xFF2E7FD8)),
    TYPES(Color(0xFFFFAE5C), Color(0xFFD9467A)),
    MORE(Color(0xFF97A3BC), Color(0xFF5C6780)),
    /** The QUICK MENU's actions on HOME. */
    PC(Color(0xFF8E9CFF), Color(0xFF4652D6)),
    HEAL(Color(0xFFFF8FA8), Color(0xFFDD3566)),
    TAKE_OFF(Color(0xFF7CC8FF), Color(0xFF2F86E0)),
    LAND(Color(0xFF7CC8FF), Color(0xFF2F86E0)),
    FLASH(Color(0xFFFFD866), Color(0xFFE09C14)),
    GRASS(Color(0xFF7ADB86), Color(0xFF2F8A3E)),
    GAME_SAVE(Color(0xFF7FB2FF), Color(0xFF3D6FE0)),
    GAME_CLOCK(Color(0xFF8FB4FF), Color(0xFF3F66C8)),
    STATE_SAVE(Color(0xFFCB96F4), Color(0xFF8A48D6)),
    STATE_LOAD(Color(0xFFCB96F4), Color(0xFF8A48D6)),
    FAST(Color(0xFFFFAE5C), Color(0xFFEE6A1E)),
    TURBO(Color(0xFFFF8A6B), Color(0xFFD23A2A)),
    TOUCH(Color(0xFF52D6C8), Color(0xFF00897B)),
    COMPANION(Color(0xFF7FB2FF), Color(0xFF3D6FE0)),
    HUD(Color(0xFF6FD08C), Color(0xFF2C9A55)),
    RESET(Color(0xFF97A3BC), Color(0xFF5C6780)),
    VOICE(Color(0xFFB08AF5), Color(0xFF7246D6)),
    SAY_AGAIN(Color(0xFFB08AF5), Color(0xFF7246D6)),
    /** HOME's EDIT. */
    PENCIL(Color.Unspecified, Color.Unspecified),
    SORT(Color.Unspecified, Color.Unspecified),
    SEARCH(Color.Unspecified, Color.Unspecified),
    GRID(Color.Unspecified, Color.Unspecified),
    LIST(Color.Unspecified, Color.Unspecified),
    ADD(Color.Unspecified, Color.Unspecified),
    REFRESH(Color.Unspecified, Color.Unspecified),
    HELP(Color.Unspecified, Color.Unspecified),
    BACK(Color.Unspecified, Color.Unspecified),
    STAR(Color.Unspecified, Color.Unspecified),
    STAR_OUTLINE(Color.Unspecified, Color.Unspecified),
    SAVE(Color.Unspecified, Color.Unspecified),
    CHEVRON(Color.Unspecified, Color.Unspecified),
    CLOSE(Color.Unspecified, Color.Unspecified),
    CHECK(Color.Unspecified, Color.Unspecified),
    FILTER(Color.Unspecified, Color.Unspecified),
    ARROW_UP(Color.Unspecified, Color.Unspecified),
    INFO(Color.Unspecified, Color.Unspecified),
    ZOOM_IN(Color.Unspecified, Color.Unspecified),
    ZOOM_OUT(Color.Unspecified, Color.Unspecified),
    EXPAND(Color.Unspecified, Color.Unspecified),
    SHRINK(Color.Unspecified, Color.Unspecified),
    HEART(Color.Unspecified, Color.Unspecified),
    LOCK(Color.Unspecified, Color.Unspecified),
    CLOCK(Color.Unspecified, Color.Unspecified),
    CURSOR_LEFT(Color.Unspecified, Color.Unspecified),
    CURSOR_RIGHT(Color.Unspecified, Color.Unspecified),
    ROTATE(Color.Unspecified, Color.Unspecified),
    RESIZE(Color.Unspecified, Color.Unspecified),
    ARROW_DOWN(Color.Unspecified, Color.Unspecified),
    MALE(Color.Unspecified, Color.Unspecified),
    FEMALE(Color.Unspecified, Color.Unspecified),
    PIN(Color.Unspecified, Color.Unspecified),
    PUSH_PIN(Color.Unspecified, Color.Unspecified),
    SPARKLE(Color.Unspecified, Color.Unspecified),
    BALL(Color.Unspecified, Color.Unspecified),
    OUT(Color.Unspecified, Color.Unspecified),
    DRAG(Color.Unspecified, Color.Unspecified),
    BULB(Color.Unspecified, Color.Unspecified),
    EYE(Color.Unspecified, Color.Unspecified),
    EYE_OFF(Color.Unspecified, Color.Unspecified),
    LOCK_OPEN(Color.Unspecified, Color.Unspecified),
    CHEVRON_LEFT(Color.Unspecified, Color.Unspecified),
    /** The bag's items and the field's actions, in their pixel drawings' colours. */
    BIRD(Color(0xFF7FB2FF), Color(0xFF3D6FE0)),
    SPRAY(Color(0xFFF2B84B), Color(0xFFD07A16)),
    BIKE(Color(0xFFFF8A6B), Color(0xFFD23A2A)),
    ROD(Color(0xFFD9A066), Color(0xFF9A5F2B)),
    RUN(Color(0xFF7FB2FF), Color(0xFF3D6FE0));

    companion object {
        /** A companion tab's glyph (its id, `"ITEMS"`...), null for one without. */
        fun forTab(id: String): ModernGlyph? = when (id) {
            "HOME" -> HOME; "PARTY" -> PARTY; "DEX" -> DEX; "MAP" -> MAP; "ITEMS" -> BAG; "BOXES" -> BOXES; "GUIDE" -> GUIDE
            "NUZLOCKE" -> NUZLOCKE; "HUNT" -> HUNT; "TYPES" -> TYPES; "MISSIONS" -> MISSIONS; "CARD" -> CARD; "STATES" -> STATES; "ACHIEVEMENTS" -> ACHIEVEMENTS
            "BATTLE" -> BATTLE; "SETTINGS" -> SETTINGS; "MORE" -> MORE; "DUNGEON" -> DUNGEON; "JOBS" -> JOBS; "LINKS" -> LINKS
            else -> null
        }

        /** The smooth twin of one of [PixelIcons]' one-colour drawings (by identity), drawn in its place in MODERN; null =
         * the pixel one stays. */
        fun forPixel(bitmap: List<String>): ModernGlyph? = PIXEL_TWINS.firstOrNull { it.first === bitmap }?.second

        // By identity: a drawing's twin, not any drawing with the same pixels.
        private val PIXEL_TWINS: List<Pair<List<String>, ModernGlyph>> by lazy {
            buildList<Pair<List<String>, ModernGlyph>> {
                fun put(k: List<String>, v: ModernGlyph) = add(k to v)
                put(PixelIcons.gear, SETTINGS); put(PixelIcons.more, MORE); put(PixelIcons.home, HOME); put(PixelIcons.arrowUp, ARROW_UP)
                put(PixelIcons.back, BACK); put(PixelIcons.arrowBack, BACK); put(PixelIcons.expand, EXPAND)
                put(PixelIcons.shrink, SHRINK); put(PixelIcons.filter, FILTER); put(PixelIcons.star, STAR); put(PixelIcons.starOutline, STAR_OUTLINE)
                put(PixelIcons.clock, CLOCK); put(PixelIcons.close, CLOSE); put(PixelIcons.check, CHECK)
                put(PixelIcons.tick, CHECK); put(PixelIcons.trophy, ACHIEVEMENTS); put(PixelIcons.chevronRight, CHEVRON)
                put(PixelIcons.info, INFO); put(PixelIcons.search, SEARCH); put(PixelIcons.zoomIn, ZOOM_IN)
                put(PixelIcons.zoomOut, ZOOM_OUT); put(PixelIcons.heart, HEART); put(PixelIcons.lockClosed, LOCK)
                put(PixelIcons.cursorLeft, CURSOR_LEFT); put(PixelIcons.cursorRight, CURSOR_RIGHT); put(PixelIcons.rotate, ROTATE)
                put(PixelIcons.resizeVertical, RESIZE); put(PixelIcons.arrowDown, ARROW_DOWN)
                put(PixelIcons.male, MALE); put(PixelIcons.female, FEMALE); put(PixelIcons.pin, PIN); put(WILD_PIN_ICON, PUSH_PIN)
                put(PixelIcons.sparkle, SPARKLE); put(PixelIcons.itemAction, BALL); put(PixelIcons.inGame, OUT)
                put(PixelIcons.dragHandle, DRAG); put(PixelIcons.bulb, BULB); put(PixelIcons.eyeOpen, EYE); put(PixelIcons.eyeClosed, EYE_OFF)
                put(PixelIcons.lockOpen, LOCK_OPEN); put(PixelIcons.panelOpen, CHEVRON_LEFT); put(PixelIcons.panelClose, CLOSE)
                put(COMPANION_ICON, COMPANION); put(FF_ICON, FAST); put(TURBO_ICON, TURBO); put(SOFT_RESET_ICON, RESET)
                put(READ_ALOUD_ICON, VOICE); put(SAY_AGAIN_ICON, ModernGlyph.SAY_AGAIN); put(LINK_PLUS, ADD)
            }
        }

        /** A library tool's glyph ([LibraryTool.id]). */
        fun forTool(id: String): ModernGlyph? = when (id) {
            "PATCH" -> PATCH; "LINK" -> LINK; "EDIT" -> EDIT; "VIEW" -> VIEW; "TRADE" -> TRADE; "PALPARK" -> PALPARK
            "VAULT" -> VAULT; "TRANSFER" -> TRANSFER; "COLLECTION" -> COLLECTION; "PC" -> PCGAME; "KITS" -> KITS; "RANDOM" -> RANDOM
            else -> null
        }
    }
}

/** [glyph] drawn in [tint], filling the modifier's square. */
@Composable
fun ModernIcon(glyph: ModernGlyph, tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) { drawGlyph(glyph, tint) }
}

/** [glyph] itself in its colours, top to bottom, with no square behind it (the tab bar's icons: RETRO's coloured
 * drawings, in MODERN's look; the user's call, 2026-11-29). */
@Composable
fun ModernColorIcon(glyph: ModernGlyph, modifier: Modifier = Modifier) {
    Canvas(modifier.graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }) {
        drawGlyph(glyph, Color.White)
        drawRect(Brush.verticalGradient(listOf(glyph.top, glyph.low)), blendMode = androidx.compose.ui.graphics.BlendMode.SrcIn)
    }
}

/** [glyph] white on its gradient rounded square (TOOLS' cards, MORE's tiles). */
@Composable
fun ModernTile(glyph: ModernGlyph, modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension * 0.28f
            // Its shadow, its face top to bottom, a light rim along the top.
            drawRoundRect(Color(0x261B2A55), Offset(0f, size.height * 0.04f), size, CornerRadius(r))
            drawRoundRect(Brush.verticalGradient(listOf(glyph.top, glyph.low)), size = Size(size.width, size.height * 0.98f), cornerRadius = CornerRadius(r))
            drawRoundRect(
                Brush.verticalGradient(listOf(Color(0x55FFFFFF), Color(0x00FFFFFF)), endY = size.height * 0.5f),
                size = Size(size.width, size.height * 0.5f), cornerRadius = CornerRadius(r),
            )
            val inset = size.minDimension * 0.2f
            withTransform({ translate(inset, inset); scale((size.width - 2 * inset) / size.width, (size.height - 2 * inset) / size.height, Offset.Zero) }) {
                drawGlyph(glyph, Color.White)
            }
        }
    }
}

/** The glyphs, each on a 24-unit square ([s] a unit), strokes 2 units, round ends. */
fun DrawScope.drawGlyph(glyph: ModernGlyph, c: Color) {
    val s = size.minDimension / 24f
    val ox = (size.width - 24 * s) / 2f
    val oy = (size.height - 24 * s) / 2f
    fun p(x: Float, y: Float) = Offset(ox + x * s, oy + y * s)
    fun line(x0: Float, y0: Float, x1: Float, y1: Float, w: Float = 2f) =
        drawLine(c, p(x0, y0), p(x1, y1), strokeWidth = w * s, cap = StrokeCap.Round)
    fun stroke(w: Float = 2f) = Stroke(w * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun rrect(x: Float, y: Float, w: Float, h: Float, r: Float, fill: Boolean = true, sw: Float = 2f, color: Color = c) =
        if (fill) drawRoundRect(color, p(x, y), Size(w * s, h * s), CornerRadius(r * s))
        else drawRoundRect(color, p(x, y), Size(w * s, h * s), CornerRadius(r * s), style = stroke(sw))
    fun circle(x: Float, y: Float, r: Float, fill: Boolean = true, sw: Float = 2f, color: Color = c) =
        if (fill) drawCircle(color, r * s, p(x, y)) else drawCircle(color, r * s, p(x, y), style = stroke(sw))
    fun path(fill: Boolean = false, sw: Float = 2f, build: Path.() -> Unit) {
        val path = Path().apply(build)
        if (fill) drawPath(path, c) else drawPath(path, c, style = stroke(sw))
    }
    fun Path.m(x: Float, y: Float) = moveTo(ox + x * s, oy + y * s)
    fun Path.l(x: Float, y: Float) = lineTo(ox + x * s, oy + y * s)
    fun Path.q(cx: Float, cy: Float, x: Float, y: Float) = quadraticBezierTo(ox + cx * s, oy + cy * s, ox + x * s, oy + y * s)
    // Cut-outs in a filled shape: the background's clear, so draw them with BlendMode.Clear's look - here a hole in the
    // glyph's own colour can't be clear on a tile, so holes are drawn as outlines instead.
    when (glyph) {
        ModernGlyph.GAMES -> {
            // A handheld: body, screen, D-pad, two buttons.
            rrect(5f, 2f, 14f, 20f, 3f, fill = false)
            rrect(8f, 5f, 8f, 6.5f, 1.2f)
            line(9.5f, 16f, 9.5f, 19f, 1.8f); line(8f, 17.5f, 11f, 17.5f, 1.8f)
            circle(14.5f, 18.4f, 1.1f); circle(16f, 16.2f, 1.1f)
        }
        ModernGlyph.TOOLS -> {
            // A toolbox: handle, lid line, latch.
            path { m(9f, 7f); l(9f, 5f); q(9f, 4f, 10f, 4f); l(14f, 4f); q(15f, 4f, 15f, 5f); l(15f, 7f) }
            rrect(3f, 7f, 18f, 13f, 2.5f, fill = false)
            line(3.5f, 12f, 20.5f, 12f)
            rrect(10.5f, 10.5f, 3f, 3.5f, 0.8f)
        }
        ModernGlyph.SETTINGS, ModernGlyph.MORE -> if (glyph == ModernGlyph.MORE) {
            for (i in 0 until 3) for (j in 0 until 3) circle(6f + i * 6f, 6f + j * 6f, 1.9f)
        } else {
            // A gear: eight teeth round a ring, a hole in the middle.
            for (i in 0 until 8) rotate(i * 45f, p(12f, 12f)) { rrect(10.4f, 2.2f, 3.2f, 5f, 1f) }
            circle(12f, 12f, 6.4f, fill = false, sw = 3.2f)
            circle(12f, 12f, 1.7f)
        }
        ModernGlyph.CLOUD -> {
            // A cloud: two puffs over a flat base, an arrow up into it.
            path { m(7f, 19f); q(2.5f, 19f, 2.5f, 15f); q(2.5f, 11f, 6.8f, 11f); q(7.8f, 5f, 12.8f, 5f); q(17.6f, 5f, 18.4f, 10f); q(21.5f, 10.5f, 21.5f, 14.5f); q(21.5f, 19f, 17f, 19f); l(7f, 19f) }
            line(12f, 16.5f, 12f, 10.5f); path { m(9.4f, 13f); l(12f, 10.4f); l(14.6f, 13f) }
        }
        ModernGlyph.PATCH -> {
            // A bandage across, its dotted pad.
            rotate(-40f, p(12f, 12f)) {
                rrect(2.5f, 8f, 19f, 8f, 4f, fill = false)
                line(9f, 8.5f, 9f, 15.5f, 1.6f); line(15f, 8.5f, 15f, 15.5f, 1.6f)
                circle(11f, 11f, 0.8f); circle(13f, 13f, 0.8f); circle(13f, 11f, 0.8f); circle(11f, 13f, 0.8f)
            }
        }
        ModernGlyph.LINK -> {
            // Two chain links.
            rotate(-45f, p(12f, 12f)) {
                rrect(2.5f, 8.5f, 11f, 7f, 3.5f, fill = false)
                rrect(10.5f, 8.5f, 11f, 7f, 3.5f, fill = false)
            }
        }
        ModernGlyph.EDIT -> {
            // A save card and a pencil over its corner.
            path { m(4f, 4f); l(15f, 4f); l(19f, 8f); l(19f, 11f) }
            path { m(10f, 20f); l(5f, 20f); q(4f, 20f, 4f, 19f); l(4f, 5f); q(4f, 4f, 5f, 4f) }
            rrect(7f, 4f, 7f, 4.5f, 0.8f)
            path { m(13f, 21f); l(13.6f, 18.2f); l(19.5f, 12.3f); l(21.7f, 14.5f); l(15.8f, 20.4f); l(13f, 21f) }
        }
        ModernGlyph.VIEW -> {
            // A save card and a magnifier over its corner.
            path { m(4f, 4f); l(15f, 4f); l(19f, 8f); l(19f, 9f) }
            path { m(9f, 20f); l(5f, 20f); q(4f, 20f, 4f, 19f); l(4f, 5f); q(4f, 4f, 5f, 4f) }
            rrect(7f, 4f, 7f, 4.5f, 0.8f)
            circle(14.5f, 15f, 3.8f, fill = false, sw = 2f); line(17.4f, 17.9f, 21f, 21.5f, 2.2f)
        }
        ModernGlyph.PC -> {
            // A monitor on its stand, a line of text on it.
            rrect(3f, 4f, 18f, 12.5f, 2.5f, fill = false)
            line(7f, 8.5f, 13f, 8.5f); line(7f, 12f, 10f, 12f)
            line(12f, 17f, 12f, 20f); line(8f, 20.5f, 16f, 20.5f)
        }
        ModernGlyph.HEAL -> {
            // A heart with a cross in it.
            path { m(12f, 20.5f); l(4.6f, 13f); q(1.6f, 9.4f, 4.3f, 6f); q(8f, 2.6f, 12f, 6.8f); q(16f, 2.6f, 19.7f, 6f); q(22.4f, 9.4f, 19.4f, 13f); l(12f, 20.5f) }
            line(12f, 9f, 12f, 15f); line(9f, 12f, 15f, 12f)
        }
        ModernGlyph.TAKE_OFF, ModernGlyph.LAND -> {
            // Two wings, an arrow up (or down) between them.
            path { m(8f, 18f); q(2f, 17f, 2f, 8f); q(6f, 11f, 8.5f, 11f) }
            path { m(16f, 18f); q(22f, 17f, 22f, 8f); q(18f, 11f, 15.5f, 11f) }
            line(12f, 5f, 12f, 19f)
            if (glyph == ModernGlyph.TAKE_OFF) path { m(9f, 8f); l(12f, 5f); l(15f, 8f) } else path { m(9f, 16f); l(12f, 19f); l(15f, 16f) }
        }
        ModernGlyph.FLASH -> {
            // A light with its rays.
            circle(12f, 12f, 4f, fill = false)
            for (i in 0 until 8) rotate(i * 45f, p(12f, 12f)) { line(12f, 2.5f, 12f, 5f) }
        }
        ModernGlyph.GRASS -> {
            // Three blades.
            path { m(9.5f, 20f); q(9f, 11f, 3.5f, 8f); q(3.5f, 16f, 6.5f, 20f) }
            path { m(9.5f, 20f); q(9.5f, 10f, 12f, 4f); q(14.5f, 10f, 14.5f, 20f) }
            path { m(14.5f, 20f); q(15f, 11f, 20.5f, 8f); q(20.5f, 16f, 17.5f, 20f); l(6.5f, 20f) }
        }
        ModernGlyph.GAME_SAVE -> {
            // A disk: its cut corner, the shutter and the label.
            path { m(5f, 4f); l(16f, 4f); l(20f, 8f); l(20f, 20f); l(4f, 20f); l(4f, 5f); q(4f, 4f, 5f, 4f) }
            path { m(8f, 4f); l(8f, 9f); l(15f, 9f); l(15f, 4f) }
            path { m(7.5f, 20f); l(7.5f, 13.5f); l(16.5f, 13.5f); l(16.5f, 20f) }
        }
        ModernGlyph.STATE_SAVE, ModernGlyph.STATE_LOAD -> {
            // A tray, an arrow into it (or out of it).
            path { m(4f, 14f); l(4f, 18f); q(4f, 20f, 6f, 20f); l(18f, 20f); q(20f, 20f, 20f, 18f); l(20f, 14f) }
            line(12f, 4f, 12f, 15f)
            if (glyph == ModernGlyph.STATE_SAVE) path { m(8f, 11f); l(12f, 15f); l(16f, 11f) } else path { m(8f, 8f); l(12f, 4f); l(16f, 8f) }
        }
        ModernGlyph.FAST -> {
            // Two arrowheads to the right.
            path(fill = true) { m(4f, 6f); l(12f, 12f); l(4f, 18f); close() }
            path(fill = true) { m(12f, 6f); l(20f, 12f); l(12f, 18f); close() }
        }
        ModernGlyph.TURBO -> {
            // A round button, its presses at both sides.
            circle(12f, 12f, 4.5f)
            path { m(5.5f, 6.5f); q(2f, 12f, 5.5f, 17.5f) }; path { m(18.5f, 6.5f); q(22f, 12f, 18.5f, 17.5f) }
        }
        ModernGlyph.TOUCH -> {
            // A screen, a fingertip's ring on it.
            rrect(3f, 5f, 18f, 14f, 2.5f, fill = false)
            circle(12f, 12f, 1.5f); circle(12f, 12f, 4.2f, fill = false, sw = 1.5f)
        }
        ModernGlyph.COMPANION -> {
            // The game's screen with the companion's panel at its side.
            rrect(3f, 5f, 18f, 14f, 2.5f, fill = false)
            rrect(13f, 8f, 5f, 8f, 1f)
        }
        ModernGlyph.HUD -> {
            // The game's screen, an HP box in one corner and buttons in the other.
            rrect(2.5f, 5f, 19f, 14f, 2.5f, fill = false)
            rrect(5.5f, 8f, 7.5f, 3f, 1f); rrect(13.5f, 14f, 5f, 2.2f, 1f)
        }
        ModernGlyph.RESET -> {
            // An arrow round, a power line on top.
            path { m(8f, 6f); q(3.5f, 8.5f, 4.2f, 13.5f); q(5.5f, 20f, 12f, 20f); q(18.5f, 20f, 19.8f, 13.5f); q(20.5f, 8.5f, 16f, 6f) }
            line(12f, 3f, 12f, 11f)
        }
        ModernGlyph.VOICE -> {
            // A loudspeaker, two waves.
            path(fill = true) { m(3f, 9.5f); l(6.5f, 9.5f); l(11f, 5.5f); l(11f, 18.5f); l(6.5f, 14.5f); l(3f, 14.5f); close() }
            path { m(14.5f, 9f); q(16.8f, 12f, 14.5f, 15f) }; path { m(17.5f, 6.5f); q(21.8f, 12f, 17.5f, 17.5f) }
        }
        ModernGlyph.SAY_AGAIN -> {
            // A speech bubble, an arrow back in it.
            path { m(8f, 17f); l(4f, 20.5f); l(4f, 6.5f); q(4f, 4f, 6.5f, 4f); l(17.5f, 4f); q(20f, 4f, 20f, 6.5f); l(20f, 14.5f); q(20f, 17f, 17.5f, 17f); close() }
            path { m(10.5f, 7.5f); l(8f, 10f); l(10.5f, 12.5f) }; path { m(8f, 10f); l(13.5f, 10f); q(16f, 10f, 16f, 13f) }
        }
        ModernGlyph.PENCIL -> {
            path { m(4f, 20f); l(5f, 15.5f); l(16f, 4.5f); l(19.5f, 8f); l(8.5f, 19f); l(4f, 20f) }
            line(13.5f, 7f, 17f, 10.5f)
        }
        ModernGlyph.TRADE -> {
            // Two arrows the other way round.
            line(4f, 8f, 19f, 8f); path { m(15f, 4f); l(19f, 8f); l(15f, 12f) }
            line(20f, 16f, 5f, 16f); path { m(9f, 12f); l(5f, 16f); l(9f, 20f) }
        }
        ModernGlyph.PALPARK -> {
            // A tree on the grass.
            circle(12f, 9f, 6f)
            circle(8f, 11.5f, 3.6f); circle(16f, 11.5f, 3.6f)
            line(12f, 13f, 12f, 20f, 2.4f)
            line(4f, 20.5f, 20f, 20.5f)
        }
        ModernGlyph.TRANSFER -> {
            // An arrow up out of a tray.
            line(12f, 15f, 12f, 3.5f); path { m(7.5f, 8f); l(12f, 3.5f); l(16.5f, 8f) }
            path { m(4f, 13f); l(4f, 19f); q(4f, 20.5f, 5.5f, 20.5f); l(18.5f, 20.5f); q(20f, 20.5f, 20f, 19f); l(20f, 13f) }
        }
        ModernGlyph.COLLECTION -> {
            // Four balls in a grid.
            for ((x, y) in listOf(7f to 7f, 17f to 7f, 7f to 17f, 17f to 17f)) {
                circle(x, y, 4.2f, fill = false, sw = 1.8f); line(x - 4f, y, x + 4f, y, 1.6f); circle(x, y, 1.2f)
            }
        }
        ModernGlyph.VAULT -> {
            // A safe: its round door with a wheel, on two feet.
            rrect(3.5f, 3.5f, 17f, 15.5f, 2.2f, fill = false)
            circle(12f, 11.2f, 4.6f, fill = false, sw = 1.8f)
            line(12f, 8.4f, 12f, 14f, 1.6f); line(9.2f, 11.2f, 14.8f, 11.2f, 1.6f)
            line(6.5f, 20.5f, 8.5f, 20.5f, 2f); line(15.5f, 20.5f, 17.5f, 20.5f, 2f)
        }
        ModernGlyph.KITS -> {
            // A parcel, its lid's seam and a down arrow on it: a kit to get.
            rrect(4f, 8f, 16f, 12.5f, 1.8f, fill = false)
            path { m(4f, 8f); l(7f, 3.5f); l(17f, 3.5f); l(20f, 8f) }
            line(12f, 3.5f, 12f, 8f, 1.6f)
            line(12f, 10.5f, 12f, 17.5f, 2f); path { m(8.8f, 14.5f); l(12f, 17.8f); l(15.2f, 14.5f) }
        }
        ModernGlyph.RANDOM -> {
            // A die showing five.
            rrect(3.5f, 3.5f, 17f, 17f, 3.5f, fill = false)
            for ((x, y) in listOf(8f to 8f, 16f to 8f, 12f to 12f, 8f to 16f, 16f to 16f)) circle(x, y, 1.6f)
        }
        ModernGlyph.PCGAME -> {
            // A desktop screen on its stand.
            rrect(3f, 4f, 18f, 12.5f, 1.8f, fill = false)
            line(12f, 16.5f, 12f, 20f, 2f)
            line(7.5f, 20.5f, 16.5f, 20.5f)
        }
        ModernGlyph.PARTY -> {
            // A capsule ball: its band and button.
            circle(12f, 12f, 8.5f, fill = false)
            line(3.8f, 12f, 8.6f, 12f); line(15.4f, 12f, 20.2f, 12f)
            circle(12f, 12f, 3f, fill = false, sw = 2f)
            drawArc(c, 180f, 180f, true, p(3.5f, 3.5f), Size(17f * s, 17f * s), alpha = 0.35f)
        }
        ModernGlyph.DEX -> {
            // A handheld dex: lid, lens, screen.
            rrect(4f, 3f, 16f, 18f, 3f, fill = false)
            circle(8.5f, 7.5f, 2f)
            circle(12.5f, 7f, 0.9f); circle(15f, 7f, 0.9f)
            rrect(7f, 11f, 10f, 6.5f, 1.2f, fill = false, sw = 1.6f)
        }
        ModernGlyph.HOME -> {
            // A house: its roof, walls, a door.
            path { m(3f, 11f); l(12f, 3.5f); l(21f, 11f) }
            path { m(5.5f, 9.5f); l(5.5f, 19f); q(5.5f, 20.5f, 7f, 20.5f); l(17f, 20.5f); q(18.5f, 20.5f, 18.5f, 19f); l(18.5f, 9.5f) }
            rrect(10f, 14f, 4f, 6.5f, 1f)
        }
        ModernGlyph.MAP -> {
            // A folded map with a pin.
            path { m(3f, 6f); l(9f, 4f); l(15f, 6f); l(21f, 4f); l(21f, 18f); l(15f, 20f); l(9f, 18f); l(3f, 20f); close() }
            line(9f, 4.5f, 9f, 17.5f, 1.6f); line(15f, 6.5f, 15f, 19.5f, 1.6f)
        }
        ModernGlyph.BAG -> {
            // A backpack: its flap, a pocket.
            path { m(9f, 6f); l(9f, 4.5f); q(9f, 3f, 10.5f, 3f); l(13.5f, 3f); q(15f, 3f, 15f, 4.5f); l(15f, 6f) }
            rrect(4.5f, 6f, 15f, 15f, 4f, fill = false)
            rrect(8f, 13f, 8f, 5f, 1.4f, fill = false, sw = 1.6f)
            line(5f, 11f, 19f, 11f, 1.6f)
        }
        ModernGlyph.BOXES -> {
            // A storage box, its lid and label.
            rrect(3f, 4f, 18f, 5f, 1.4f, fill = false)
            path { m(5f, 9f); l(5f, 19f); q(5f, 20.5f, 6.5f, 20.5f); l(17.5f, 20.5f); q(19f, 20.5f, 19f, 19f); l(19f, 9f) }
            line(10f, 13f, 14f, 13f)
        }
        ModernGlyph.GUIDE -> {
            // A compass.
            circle(12f, 12f, 9f, fill = false)
            path(fill = true) { m(15.8f, 8.2f); l(13.4f, 13.4f); l(8.2f, 15.8f); l(10.6f, 10.6f); close() }
        }
        ModernGlyph.NUZLOCKE -> {
            // A gravestone with a cross.
            path { m(6f, 21f); l(6f, 9f); q(6f, 3f, 12f, 3f); q(18f, 3f, 18f, 9f); l(18f, 21f); close() }
            line(12f, 7.5f, 12f, 15f, 1.8f); line(9.2f, 10f, 14.8f, 10f, 1.8f)
            line(3f, 21f, 21f, 21f)
        }
        ModernGlyph.CARD -> {
            // A trainer card: photo and lines.
            rrect(2.5f, 5f, 19f, 14f, 2.5f, fill = false)
            circle(8f, 10.5f, 2f); path(fill = true) { m(4.8f, 16.2f); q(8f, 11.5f, 11.2f, 16.2f); close() }
            line(13.5f, 10f, 18.5f, 10f, 1.6f); line(13.5f, 14f, 17f, 14f, 1.6f)
        }
        ModernGlyph.STATES -> {
            // A bookmark over a clock face: a saved moment.
            circle(12f, 12.5f, 8.5f, fill = false)
            line(12f, 12.5f, 12f, 8f); line(12f, 12.5f, 15f, 14.5f)
            line(9f, 2.5f, 15f, 2.5f)
        }
        ModernGlyph.ACHIEVEMENTS -> {
            // A trophy.
            path { m(7f, 4f); l(17f, 4f); l(17f, 9f); q(17f, 14f, 12f, 14f); q(7f, 14f, 7f, 9f); close() }
            path { m(7f, 6f); l(4f, 6f); q(4f, 10f, 7.5f, 11f) }
            path { m(17f, 6f); l(20f, 6f); q(20f, 10f, 16.5f, 11f) }
            line(12f, 14f, 12f, 18f); rrect(8f, 18f, 8f, 3f, 1f)
        }
        ModernGlyph.HUNT -> {
            // Sparkles: a shiny's shine.
            path(fill = true) { m(10f, 2f); q(10.8f, 8.2f, 17f, 9f); q(10.8f, 9.8f, 10f, 16f); q(9.2f, 9.8f, 3f, 9f); q(9.2f, 8.2f, 10f, 2f); close() }
            path(fill = true) { m(18f, 13f); q(18.4f, 16.6f, 22f, 17f); q(18.4f, 17.4f, 18f, 21f); q(17.6f, 17.4f, 14f, 17f); q(17.6f, 16.6f, 18f, 13f); close() }
        }
        ModernGlyph.MISSIONS -> {
            // A clipboard with a ticked line.
            rrect(4.5f, 4f, 15f, 18f, 2.5f, fill = false)
            rrect(9f, 2f, 6f, 4f, 1.2f)
            line(8f, 11f, 13f, 11f, 1.6f); line(8f, 16f, 11.5f, 16f, 1.6f)
            path { m(13.5f, 16f); l(15.2f, 17.8f); l(18f, 13.5f) }
        }
        ModernGlyph.TYPES -> {
            // Three types in a round: each beats the next.
            circle(12f, 6f, 3.6f, fill = true); circle(5.8f, 17f, 3.6f, fill = false); circle(18.2f, 17f, 3.6f, fill = false)
            line(8.6f, 10.4f, 7.6f, 12.2f, 1.8f); line(15.4f, 10.4f, 16.4f, 12.2f, 1.8f); line(10.8f, 17f, 13.2f, 17f, 1.8f)
        }
        ModernGlyph.DUNGEON -> {
            // A cave's mouth, stairs going down into it.
            path { m(3f, 21f); l(3f, 11f); q(3f, 3f, 12f, 3f); q(21f, 3f, 21f, 11f); l(21f, 21f) }
            path(sw = 1.8f) { m(7f, 21f); l(7f, 18f); l(10f, 18f); l(10f, 15f); l(13f, 15f); l(13f, 12f); l(17f, 12f) }
        }
        ModernGlyph.JOBS -> {
            // An envelope: the jobs come as mail.
            rrect(3f, 5.5f, 18f, 13f, 2f, fill = false)
            path { m(4f, 7f); l(12f, 13f); l(20f, 7f) }
        }
        ModernGlyph.LINKS -> { circle(8.5f, 9f, 5.5f, fill = false, sw = 2.2f); circle(15.5f, 15f, 5.5f, fill = false, sw = 2.2f) }
        ModernGlyph.BATTLE -> {
            // A spark: a clash.
            path(fill = true) { m(13.5f, 2f); l(5f, 13.5f); l(11f, 13.5f); l(9.5f, 22f); l(19f, 9.5f); l(13f, 9.5f); close() }
        }
        ModernGlyph.SORT -> { line(4f, 7f, 20f, 7f); line(4f, 12f, 15f, 12f); line(4f, 17f, 10f, 17f) }
        ModernGlyph.SEARCH -> { circle(10.5f, 10.5f, 6.5f, fill = false, sw = 2.4f); line(15.5f, 15.5f, 20.5f, 20.5f, 2.6f) }
        ModernGlyph.GRID -> for ((x, y) in listOf(4f to 4f, 13.5f to 4f, 4f to 13.5f, 13.5f to 13.5f)) rrect(x, y, 6.5f, 6.5f, 1.8f)
        ModernGlyph.LIST -> for (i in 0 until 3) { val y = 6f + i * 6f; circle(5f, y, 1.5f); line(9f, y, 20f, y) }
        ModernGlyph.ADD -> { line(12f, 5f, 12f, 19f, 2.6f); line(5f, 12f, 19f, 12f, 2.6f) }
        ModernGlyph.REFRESH -> {
            drawArc(c, -60f, 290f, false, p(4.5f, 4.5f), Size(15f * s, 15f * s), style = stroke(2.4f))
            val a = (-60.0 * kotlin.math.PI / 180.0)
            val end = p(12f + 7.5f * cos(a).toFloat(), 12f + 7.5f * sin(a).toFloat())
            drawPath(Path().apply {
                moveTo(end.x + 3.6f * s, end.y - 1.6f * s); lineTo(end.x, end.y); lineTo(end.x - 0.6f * s, end.y - 4f * s)
            }, c, style = stroke(2.4f))
        }
        ModernGlyph.HELP -> {
            circle(12f, 12f, 9f, fill = false)
            path { m(9.2f, 9.5f); q(9.2f, 6.6f, 12f, 6.6f); q(14.8f, 6.6f, 14.8f, 9.2f); q(14.8f, 11f, 12f, 12.4f); l(12f, 13.6f) }
            circle(12f, 17f, 1.3f)
        }
        ModernGlyph.BACK -> { line(19f, 12f, 5.5f, 12f, 2.4f); path(sw = 2.4f) { m(11f, 6f); l(5f, 12f); l(11f, 18f) } }
        ModernGlyph.STAR, ModernGlyph.STAR_OUTLINE -> path(fill = glyph == ModernGlyph.STAR, sw = 2f) {
            for (i in 0 until 10) {
                val r = if (i % 2 == 0) 10f else 4.2f
                val a = ((-90.0 + i * 36.0) * kotlin.math.PI / 180.0)
                val x = 12f + r * cos(a).toFloat()
                val y = 12.6f + r * sin(a).toFloat()
                if (i == 0) m(x, y) else l(x, y)
            }
            close()
        }
        ModernGlyph.CHEVRON -> path(sw = 2.6f) { m(9f, 5f); l(16f, 12f); l(9f, 19f) }
        ModernGlyph.CLOSE -> { line(6f, 6f, 18f, 18f, 2.6f); line(18f, 6f, 6f, 18f, 2.6f) }
        ModernGlyph.CHECK -> path(sw = 2.8f) { m(4.5f, 12.5f); l(9.5f, 17.5f); l(19.5f, 6.5f) }
        ModernGlyph.FILTER -> path(fill = true) { m(3f, 5f); l(21f, 5f); l(14f, 13f); l(14f, 19.5f); l(10f, 21f); l(10f, 13f); close() }
        ModernGlyph.ARROW_UP -> { line(12f, 20f, 12f, 5f, 2.4f); path(sw = 2.4f) { m(6f, 11f); l(12f, 5f); l(18f, 11f) } }
        ModernGlyph.ARROW_DOWN -> { line(12f, 4f, 12f, 19f, 2.4f); path(sw = 2.4f) { m(6f, 13f); l(12f, 19f); l(18f, 13f) } }
        ModernGlyph.MALE -> { circle(9.5f, 14.5f, 6f, fill = false, sw = 2.8f); line(14f, 10f, 20f, 4f, 2.8f); path(sw = 2.8f) { m(14f, 3.8f); l(20.2f, 3.8f); l(20.2f, 10f) } }
        ModernGlyph.FEMALE -> { circle(12f, 8.2f, 6f, fill = false, sw = 2.8f); line(12f, 14.4f, 12f, 22f, 2.8f); line(8f, 18.2f, 16f, 18.2f, 2.8f) }
        ModernGlyph.PIN -> {
            path { m(12f, 22f); q(5f, 14.5f, 5f, 9.5f); q(5f, 2.5f, 12f, 2.5f); q(19f, 2.5f, 19f, 9.5f); q(19f, 14.5f, 12f, 22f); close() }
            circle(12f, 9.5f, 2.6f)
        }
        ModernGlyph.PUSH_PIN -> rotate(35f, p(12f, 12f)) {
            rrect(7.5f, 1.8f, 9f, 3.2f, 1.4f)
            path(fill = true) { m(9.2f, 4.5f); l(14.8f, 4.5f); l(15.4f, 10f); l(18.5f, 14.5f); l(5.5f, 14.5f); l(8.6f, 10f); close() }
            line(12f, 14.5f, 12f, 22f)
        }
        ModernGlyph.SPARKLE -> path(fill = true) { m(12f, 1.5f); q(13.2f, 10.8f, 22.5f, 12f); q(13.2f, 13.2f, 12f, 22.5f); q(10.8f, 13.2f, 1.5f, 12f); q(10.8f, 10.8f, 12f, 1.5f); close() }
        ModernGlyph.BALL -> {
            circle(12f, 12f, 9.4f, fill = false)
            path(fill = true) { m(2.6f, 12f); q(2.6f, 8.11f, 5.35f, 5.35f); q(8.11f, 2.6f, 12f, 2.6f); q(15.89f, 2.6f, 18.65f, 5.35f); q(21.4f, 8.11f, 21.4f, 12f); l(15.9f, 12f); q(15.9f, 10.39f, 14.76f, 9.24f); q(13.61f, 8.1f, 12f, 8.1f); q(10.39f, 8.1f, 9.24f, 9.24f); q(8.1f, 10.39f, 8.1f, 12f); close() }
            circle(12f, 12f, 2.1f)
        }
        ModernGlyph.OUT -> { line(5f, 19f, 18f, 6f, 3f); path(sw = 3f) { m(8f, 5f); l(19f, 5f); l(19f, 16f) } }
        ModernGlyph.DRAG -> { line(4f, 6f, 20f, 6f, 2.6f); line(4f, 12f, 20f, 12f, 2.6f); line(4f, 18f, 20f, 18f, 2.6f) }
        ModernGlyph.BULB -> {
            path { m(8.8f, 16f); q(5f, 13.4f, 5f, 9.2f); q(5f, 2.5f, 12f, 2.5f); q(19f, 2.5f, 19f, 9.2f); q(19f, 13.4f, 15.2f, 16f); close() }
            line(9.5f, 19f, 14.5f, 19f); line(10.8f, 22f, 13.2f, 22f)
        }
        ModernGlyph.EYE, ModernGlyph.EYE_OFF -> {
            path { m(2f, 12f); q(6.5f, 5f, 12f, 5f); q(17.5f, 5f, 22f, 12f); q(17.5f, 19f, 12f, 19f); q(6.5f, 19f, 2f, 12f); close() }
            circle(12f, 12f, 3.1f)
            if (glyph == ModernGlyph.EYE_OFF) line(4.5f, 20.5f, 19.5f, 3.5f, 2.4f)
        }
        ModernGlyph.LOCK_OPEN -> { rrect(5f, 11.5f, 14f, 10f, 2.5f); path { m(8f, 11.5f); l(8f, 6.5f); q(8f, 2.5f, 12f, 2.5f); q(15.4f, 2.5f, 16f, 5.8f) } }
        ModernGlyph.CHEVRON_LEFT -> path(sw = 2.8f) { m(15.5f, 3.5f); l(7.5f, 12f); l(15.5f, 20.5f) }
        // A bird from the front, wings up.
        ModernGlyph.BIRD -> path(fill = true) {
            m(1.5f, 6f); q(8.5f, 5.5f, 12f, 11f); q(15.5f, 5.5f, 22.5f, 6f); q(20.5f, 13.5f, 14.5f, 15f); l(16f, 20f); l(12f, 18f); l(8f, 20f); l(9.5f, 15f); q(3.5f, 13.5f, 1.5f, 6f); close()
        }
        ModernGlyph.SPRAY -> {
            // A can and its mist.
            rrect(4.5f, 9.5f, 10f, 12.5f, 2.2f, fill = false); rrect(7f, 4f, 5f, 3.6f, 1.2f); rrect(7f, 13f, 5f, 5f, 1.2f)
            circle(16f, 5.6f, 1.2f); circle(19.5f, 3.2f, 1.2f); circle(20f, 7f, 1.2f)
        }
        ModernGlyph.BIKE -> {
            circle(5.6f, 16f, 4f, fill = false); circle(18.4f, 16f, 4f, fill = false)
            path(sw = 1.8f) { m(5.6f, 16f); l(9.2f, 8.8f); l(15.8f, 8.8f); l(11.8f, 16f); close() }
            path(sw = 1.8f) { m(18.4f, 16f); l(15f, 5.5f); l(18f, 5.5f) }; line(7.4f, 7.2f, 10.8f, 7.2f)
        }
        ModernGlyph.ROD -> {
            // Bent under the line, a hook at its end.
            path(sw = 2.2f) { m(3f, 21f); q(9.5f, 14f, 17.5f, 3f) }; circle(8.6f, 17.6f, 2.3f)
            path(sw = 1.4f) { m(17.5f, 3f); l(19.5f, 13.5f) }; path(sw = 1.8f) { m(19.5f, 14f); q(20.5f, 19f, 17.6f, 19f); q(15.6f, 19f, 15.8f, 16.6f) }
        }
        ModernGlyph.RUN -> {
            circle(15.5f, 4f, 2.5f)
            path(sw = 3f) { m(13f, 9f); l(10.4f, 14f); l(14f, 17f); l(12.8f, 22f) }
            path(sw = 2.4f) { m(10f, 15f); l(8f, 18.5f); l(3.5f, 18.5f) }
            path(sw = 2.2f) { m(5.5f, 11f); l(8f, 7.8f); l(13f, 8.4f); l(16f, 12f); l(19.8f, 12f) }
        }
        ModernGlyph.INFO -> { circle(12f, 12f, 9f, fill = false); line(12f, 11f, 12f, 17f, 2.4f); circle(12f, 7.4f, 1.4f) }
        ModernGlyph.ZOOM_IN, ModernGlyph.ZOOM_OUT -> {
            circle(10.5f, 10.5f, 6.5f, fill = false, sw = 2.2f); line(15.5f, 15.5f, 20.5f, 20.5f, 2.6f)
            line(7.5f, 10.5f, 13.5f, 10.5f, 2f); if (glyph == ModernGlyph.ZOOM_IN) line(10.5f, 7.5f, 10.5f, 13.5f, 2f)
        }
        ModernGlyph.EXPAND -> { path { m(4f, 10f); l(4f, 4f); l(10f, 4f) }; path { m(14f, 20f); l(20f, 20f); l(20f, 14f) }; line(4.5f, 4.5f, 10f, 10f); line(19.5f, 19.5f, 14f, 14f) }
        ModernGlyph.SHRINK -> { path { m(10f, 4f); l(10f, 10f); l(4f, 10f) }; path { m(14f, 20f); l(14f, 14f); l(20f, 14f) }; line(4.5f, 4.5f, 10f, 10f); line(19.5f, 19.5f, 14f, 14f) }
        ModernGlyph.HEART -> path(fill = true) {
            m(12f, 20.5f); q(3f, 14.5f, 3f, 9f); q(3f, 4.5f, 7.5f, 4.5f); q(10.5f, 4.5f, 12f, 7.5f)
            q(13.5f, 4.5f, 16.5f, 4.5f); q(21f, 4.5f, 21f, 9f); q(21f, 14.5f, 12f, 20.5f); close()
        }
        ModernGlyph.LOCK -> { rrect(5f, 10.5f, 14f, 10f, 2.5f); path { m(8f, 10.5f); l(8f, 7.5f); q(8f, 3.5f, 12f, 3.5f); q(16f, 3.5f, 16f, 7.5f); l(16f, 10.5f) } }
        ModernGlyph.CLOCK, ModernGlyph.GAME_CLOCK -> { circle(12f, 12f, 9f, fill = false); line(12f, 12f, 12f, 7f); line(12f, 12f, 15.5f, 14f) }
        ModernGlyph.CURSOR_LEFT -> path(fill = true) { m(17f, 4f); l(17f, 20f); l(6f, 12f); close() }
        ModernGlyph.CURSOR_RIGHT -> path(fill = true) { m(7f, 4f); l(7f, 20f); l(18f, 12f); close() }
        ModernGlyph.ROTATE -> {
            drawArc(c, 200f, 260f, false, p(4.5f, 4.5f), Size(15f * s, 15f * s), style = stroke(2.4f))
            path(sw = 2.4f) { m(3.5f, 5f); l(4.6f, 9.6f); l(9.2f, 8.4f) }
        }
        ModernGlyph.RESIZE -> {
            line(12f, 3.5f, 12f, 20.5f, 2.2f); path(sw = 2.2f) { m(8f, 7.5f); l(12f, 3.5f); l(16f, 7.5f) }; path(sw = 2.2f) { m(8f, 16.5f); l(12f, 20.5f); l(16f, 16.5f) }
            line(4f, 12f, 20f, 12f, 1.6f)
        }
        ModernGlyph.SAVE -> {
            path { m(4f, 5.5f); q(4f, 4f, 5.5f, 4f); l(16f, 4f); l(20f, 8f); l(20f, 18.5f); q(20f, 20f, 18.5f, 20f); l(5.5f, 20f); q(4f, 20f, 4f, 18.5f); close() }
            rrect(7.5f, 4f, 7.5f, 5f, 0.8f)
            circle(12f, 14.5f, 2.6f)
        }
    }
}

/** The glyphs' bounds on their 24-unit grid, for laying one out beside text. */
val GLYPH_GRID = Rect(0f, 0f, 24f, 24f)

/** VIEW MODERN's capsule ball in the pixel one's colours: [top] over white, a band and a button in [ink]. */
fun DrawScope.drawModernBall(top: Color?, low: Color?, ink: Color?) {
    val r = size.minDimension / 2f
    val c = Offset(size.width / 2f, size.height / 2f)
    val k = ink ?: Color(0xFF202020)
    drawCircle(k, r, c)
    val inner = r * 0.86f
    drawArc(top ?: Color(0xFFE83838), 180f, 180f, true, Offset(c.x - inner, c.y - inner), Size(inner * 2, inner * 2))
    drawArc(low ?: Color.White, 0f, 180f, true, Offset(c.x - inner, c.y - inner), Size(inner * 2, inner * 2))
    drawRect(k, Offset(c.x - r, c.y - r * 0.08f), Size(2 * r, r * 0.16f))
    drawCircle(k, r * 0.32f, c)
    drawCircle(low ?: Color.White, r * 0.2f, c)
}

/** Our own simple smooth twins of the sites' marks (no logo artwork): a cup on a saucer with steam. */
fun DrawScope.drawCoffeeMark(ink: Color) {
    val u = size.minDimension / 24f
    fun o(x: Float, y: Float) = Offset((size.width - 24 * u) / 2 + x * u, (size.height - 24 * u) / 2 + y * u)
    drawRoundRect(Color(0xFFFFDD00), o(5f, 9f), Size(11f * u, 10f * u), androidx.compose.ui.geometry.CornerRadius(2.5f * u))
    drawRoundRect(ink, o(5f, 9f), Size(11f * u, 10f * u), androidx.compose.ui.geometry.CornerRadius(2.5f * u), style = Stroke(1.6f * u))
    drawArc(ink, -90f, 180f, false, o(14f, 11f), Size(5f * u, 5f * u), style = Stroke(1.6f * u))
    drawLine(ink, o(3.5f, 21f), o(19.5f, 21f), 1.8f * u, StrokeCap.Round)
    drawLine(Color(0xFF909090), o(8.5f, 3.5f), o(8.5f, 6.5f), 1.4f * u, StrokeCap.Round)
    drawLine(Color(0xFF909090), o(12.5f, 3.5f), o(12.5f, 6.5f), 1.4f * u, StrokeCap.Round)
}

/** A mug with a heart. */
fun DrawScope.drawKofiMark(ink: Color) {
    val u = size.minDimension / 24f
    fun o(x: Float, y: Float) = Offset((size.width - 24 * u) / 2 + x * u, (size.height - 24 * u) / 2 + y * u)
    drawRoundRect(Color.White, o(3f, 6f), Size(14f * u, 13f * u), androidx.compose.ui.geometry.CornerRadius(3f * u))
    drawRoundRect(ink, o(3f, 6f), Size(14f * u, 13f * u), androidx.compose.ui.geometry.CornerRadius(3f * u), style = Stroke(1.6f * u))
    drawArc(ink, -90f, 180f, false, o(15f, 8.5f), Size(6f * u, 6.5f * u), style = Stroke(1.6f * u))
    val heart = Path().apply {
        moveTo(o(10f, 16.5f).x, o(10f, 16.5f).y)
        cubicTo(o(5f, 13f).x, o(5f, 13f).y, o(6f, 8.5f).x, o(6f, 8.5f).y, o(10f, 10.5f).x, o(10f, 10.5f).y)
        cubicTo(o(14f, 8.5f).x, o(14f, 8.5f).y, o(15f, 13f).x, o(15f, 13f).y, o(10f, 16.5f).x, o(10f, 16.5f).y)
        close()
    }
    drawPath(heart, Color(0xFFFF5E5B))
}

/** A ring and a bar, in the site's two colours. */
fun DrawScope.drawPatreonMark(ink: Color) {
    val u = size.minDimension / 24f
    fun o(x: Float, y: Float) = Offset((size.width - 24 * u) / 2 + x * u, (size.height - 24 * u) / 2 + y * u)
    drawCircle(Color(0xFFFF424D), 6.5f * u, o(14f, 9.5f))
    drawRoundRect(ink, o(3f, 3f), Size(3.5f * u, 18f * u), androidx.compose.ui.geometry.CornerRadius(1f * u))
}

/** A round cat face: ears and a tail, in one colour. */
fun DrawScope.drawGitHubMark(ink: Color) {
    val u = size.minDimension / 24f
    fun o(x: Float, y: Float) = Offset((size.width - 24 * u) / 2 + x * u, (size.height - 24 * u) / 2 + y * u)
    drawCircle(ink, 10f * u, o(12f, 12f))
    val face = Color.White.takeIf { ink.luminance() < 0.5f } ?: Color(0xFF202020)
    val head = Path().apply {
        moveTo(o(7f, 18f).x, o(7f, 18f).y)
        lineTo(o(7f, 10f).x, o(7f, 10f).y); lineTo(o(7.5f, 6f).x, o(7.5f, 6f).y); lineTo(o(10f, 7.8f).x, o(10f, 7.8f).y)
        lineTo(o(14f, 7.8f).x, o(14f, 7.8f).y); lineTo(o(16.5f, 6f).x, o(16.5f, 6f).y); lineTo(o(17f, 10f).x, o(17f, 10f).y)
        lineTo(o(17f, 14f).x, o(17f, 14f).y); quadraticBezierTo(o(17f, 16.5f).x, o(17f, 16.5f).y, o(14.5f, 17f).x, o(14.5f, 17f).y)
        lineTo(o(14.5f, 21.5f).x, o(14.5f, 21.5f).y); lineTo(o(9.5f, 21.5f).x, o(9.5f, 21.5f).y); lineTo(o(9.5f, 17f).x, o(9.5f, 17f).y)
        quadraticBezierTo(o(7f, 16.5f).x, o(7f, 16.5f).y, o(7f, 14f).x, o(7f, 14f).y); close()
    }
    drawPath(head, face)
}

/** A rounded game-pad face with two eyes. */
fun DrawScope.drawDiscordMark(ink: Color) {
    val u = size.minDimension / 24f
    fun o(x: Float, y: Float) = Offset((size.width - 24 * u) / 2 + x * u, (size.height - 24 * u) / 2 + y * u)
    val body = Path().apply {
        moveTo(o(5f, 6.5f).x, o(5f, 6.5f).y)
        quadraticBezierTo(o(8f, 5f).x, o(8f, 5f).y, o(9.5f, 5.2f).x, o(9.5f, 5.2f).y)
        lineTo(o(10.2f, 6.6f).x, o(10.2f, 6.6f).y); lineTo(o(13.8f, 6.6f).x, o(13.8f, 6.6f).y)
        lineTo(o(14.5f, 5.2f).x, o(14.5f, 5.2f).y)
        quadraticBezierTo(o(16f, 5f).x, o(16f, 5f).y, o(19f, 6.5f).x, o(19f, 6.5f).y)
        quadraticBezierTo(o(21.5f, 11f).x, o(21.5f, 11f).y, o(21f, 16.5f).x, o(21f, 16.5f).y)
        quadraticBezierTo(o(18.5f, 18.5f).x, o(18.5f, 18.5f).y, o(16f, 19f).x, o(16f, 19f).y)
        lineTo(o(15f, 17.3f).x, o(15f, 17.3f).y)
        quadraticBezierTo(o(12f, 18f).x, o(12f, 18f).y, o(9f, 17.3f).x, o(9f, 17.3f).y)
        lineTo(o(8f, 19f).x, o(8f, 19f).y)
        quadraticBezierTo(o(5.5f, 18.5f).x, o(5.5f, 18.5f).y, o(3f, 16.5f).x, o(3f, 16.5f).y)
        quadraticBezierTo(o(2.5f, 11f).x, o(2.5f, 11f).y, o(5f, 6.5f).x, o(5f, 6.5f).y)
        close()
    }
    drawPath(body, ink)
    drawOval(Color.White, o(7.6f, 10.5f), Size(3f * u, 3.4f * u))
    drawOval(Color.White, o(13.4f, 10.5f), Size(3f * u, 3.4f * u))
}

/** The PokeDaisy flower: the pixel one ([LOGO_ROWS]) in RETRO, its smooth twin ([drawModernLogo]) in MODERN. */
@Composable
fun AppLogo(modifier: Modifier = Modifier) {
    // A snowy theme (CHRISTMAS) wears the flower as a snowflake (SnowLogo.kt).
    val snow = com.pokedaisy.app.companion.ui.theme.AppColors.theme.snow
    if (modernView) Canvas(modifier) { if (snow) drawModernSnowLogo() else drawModernLogo() }
    else if (snow) PixelArt(SNOW_LOGO_ROWS, SNOW_LOGO_PALETTE, modifier) else PixelArt(LOGO_ROWS, LOGO_PALETTE, modifier)
}

/**
 * The pixel flower ([LOGO_ROWS]) drawn smooth, on its own 32 x 32 grid (the user's picks, 2026-12-20: RETRO's flower in cleaner,
 * thin lines, its petals a little elliptical): eight petals, the 12, 3, 6 and 9 o'clock ones over the diagonal ones, each lit
 * from the top left and shaded at the bottom right; red above, white below, the side ones split by the dark band; a yellow ring
 * round a white button.
 */
fun DrawScope.drawModernLogo() {
    val s = size.minDimension
    withTransform({
        translate((size.width - s) / 2f, (size.height - s) / 2f)
        scale(s / LOGO_GRID, s / LOGO_GRID, Offset.Zero)
    }) {
        for (part in modernLogo) {
            if (part.outline) drawPath(part.path, part.color, style = Stroke(LOGO_LINE, join = StrokeJoin.Round)) else drawPath(part.path, part.color)
        }
        val c = Offset(LOGO_GRID / 2f, LOGO_GRID / 2f)
        drawRect(LOGO_INK, Offset(0.6f, c.y - 0.65f), Size(LOGO_GRID - 1.2f, 1.3f))
        drawCircle(LOGO_INK, 6.2f, c)
        drawCircle(Color(0xFFF8D030), 5.1f, c)
        drawPath(modernLogoShine, Color(0xFFFFF0A0))
        drawCircle(LOGO_INK, 3f, c)
        drawCircle(Color(0xFFFFF8D8), 2.05f, c)
    }
}

private const val LOGO_GRID = 32f
private const val LOGO_LINE = 1.15f
private val LOGO_INK = Color(0xFF26222A)

private class LogoPart(val path: Path, val color: Color, val outline: Boolean = false)

/**
 * A petal out from the flower's middle at [angle] (canvas degrees: 0 right, 90 down), the line's middle its edge: an ellipse a
 * touch squarer than a true one ([PETAL_POWER]), so it stays wide where it goes under the yellow ring.
 */
private fun logoPetal(angle: Float): Path {
    val r = angle * kotlin.math.PI.toFloat() / 180f
    val mid = LOGO_GRID / 2f
    val half = mid - LOGO_LINE / 2f - PETAL_CENTRE
    return Path().apply {
        val steps = 96
        for (i in 0 until steps) {
            val t = 2f * kotlin.math.PI.toFloat() * i / steps
            fun bend(v: Float) = kotlin.math.abs(v).toDouble().pow(2.0 / PETAL_POWER).toFloat() * if (v < 0f) -1f else 1f
            val a = PETAL_CENTRE + half * bend(cos(t))
            val b = PETAL_HALF_WIDTH * bend(sin(t))
            val x = mid + a * cos(r) - b * sin(r)
            val y = mid + a * sin(r) + b * cos(r)
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
}

/** A petal's middle, out from the flower's; its half width; 2 = a true ellipse, more = squarer. */
private const val PETAL_CENTRE = 9.9f
private const val PETAL_HALF_WIDTH = 3.95f
private const val PETAL_POWER = 2.2

private fun Path.and(other: Path): Path = Path.combine(androidx.compose.ui.graphics.PathOperation.Intersect, this, other)
private fun Path.moved(by: Float): Path = Path().also { it.addPath(this, Offset(by, by)) }

/** [drawModernLogo]'s petals, worked out once: each one's shade, lit edge and face, then its outline, in the order they're drawn. */
private val modernLogo: List<LogoPart> by lazy {
    val out = mutableListOf<LogoPart>()
    fun faces(petal: Path, white: Boolean, within: Path? = null) {
        fun add(p: Path, c: Color) { out += LogoPart(if (within == null) p else p.and(within), c) }
        val lit = petal.and(petal.moved(-0.85f))
        add(petal, Color(if (white) 0xFFC4C8D4 else 0xFFB01C14))
        add(lit, Color(if (white) 0xFFFFFFFF else 0xFFFF9080))
        if (!white) add(lit.and(petal.moved(0.85f)), Color(0xFFE83028))
    }
    for (a in listOf(45f, 135f, 225f, 315f, 90f, 270f, 0f, 180f)) {
        val petal = logoPetal(a)
        if (a == 0f || a == 180f) {
            faces(petal, false, Path().apply { addRect(Rect(0f, 0f, LOGO_GRID, LOGO_GRID / 2f)) })
            faces(petal, true, Path().apply { addRect(Rect(0f, LOGO_GRID / 2f, LOGO_GRID, LOGO_GRID)) })
        } else faces(petal, white = a < 180f)
        out += LogoPart(petal, LOGO_INK, outline = true)
    }
    out
}

/** The light on the yellow ring's top left. */
private val modernLogoShine: Path by lazy {
    Path().apply {
        moveTo(11.5f, 18.3f)
        cubicTo(9.6f, 14.3f, 14.3f, 9.6f, 18.3f, 11.5f)
        cubicTo(14.6f, 11.4f, 11.4f, 14.6f, 11.5f, 18.3f)
        close()
    }
}
