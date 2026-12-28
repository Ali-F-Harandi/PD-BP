package com.pokedaisy.app.companion.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.cos
import kotlin.math.sin

/**
 * VIEW MODERN's side of the pixel drawings with more than one colour ([PixelArt]): a smooth twin for each, so no pixel icon
 * shows in MODERN (the user's ask, 2026-12-24). Most are a [ModernGlyph] in its own colours ([glyph]); the ones whose
 * colours say something (a move's kind, how loud the speaker is) are drawn here in the pixel drawing's palette ([drawer]).
 * One-colour drawings have theirs in [ModernGlyph.forPixel]. A new pixel icon needs a twin: PixelTwinsTest.
 */
internal object ModernArt {
    private val GLYPHS: List<Pair<List<String>, ModernGlyph>> by lazy {
        buildList {
            fun put(k: List<String>, v: ModernGlyph) { add(k to v) }
            for (tab in TabIcons.IDS) {
                val twin = ModernGlyph.forTab(tab) ?: continue
                TabIcons.forTab(tab)?.let { put(it.bitmap, twin) }
            }
            put(TabIcons.grave.bitmap, ModernGlyph.NUZLOCKE); put(TabIcons.sparkles.bitmap, ModernGlyph.HUNT)
            put(PC_ICON, ModernGlyph.PC); put(BAG_ICON, ModernGlyph.BAG); put(MAP_ICON, ModernGlyph.MAP)
            put(TOUCH_ICON, ModernGlyph.TOUCH); put(GRASS_ICON, ModernGlyph.GRASS); put(COMPANION_ICON, ModernGlyph.COMPANION)
            put(HEAL_ICON, ModernGlyph.HEAL); put(FLASH_ICON, ModernGlyph.FLASH); put(CLOCK_ICON, ModernGlyph.GAME_CLOCK)
            put(TAKE_OFF_ICON, ModernGlyph.TAKE_OFF); put(LAND_ICON, ModernGlyph.LAND)
            put(SAVE_GAME_ICON, ModernGlyph.GAME_SAVE); put(SAVE_STATE_ICON, ModernGlyph.STATE_SAVE); put(LOAD_STATE_ICON, ModernGlyph.STATE_LOAD); put(HUD_ICON, ModernGlyph.HUD)
            put(FLY_ROW_ICON, ModernGlyph.BIRD); put(REPEL_ROW_ICON, ModernGlyph.SPRAY); put(BIKE_ROW_ICON, ModernGlyph.BIKE)
            put(ROD_ROW_ICON, ModernGlyph.ROD); put(PARTY_ROW_ICON, ModernGlyph.PARTY); put(RUN_ICON, ModernGlyph.RUN)
            put(PENCIL_ICON, ModernGlyph.PENCIL)
        }
    }

    /** [bitmap]'s glyph, drawn in its own colours; null = none. By identity, like [ModernGlyph.forPixel]. */
    fun glyph(bitmap: List<String>): ModernGlyph? = GLYPHS.firstOrNull { it.first === bitmap }?.second

    private val DRAWERS: List<Pair<List<String>, DrawScope.(Map<Char, Color>) -> Unit>> by lazy {
        listOf(
            PixelIcons.pokeBall to { p -> drawModernBall(p['R'], p['W'], p['K']) },
            PixelIcons.disc to { p -> disc(p['G'], p['K']) },
            PixelIcons.movePhysical to { p -> burst(p) },
            PixelIcons.moveSpecial to { p -> rings(p['B'], p['C'], p['W']) },
            PixelIcons.moveStatus to { p -> rings(p['G'], p['L'], p['W']) },
            PixelIcons.daisy to { p -> daisy(p['P'], p['C']) },
            PixelIcons.trophy to { p -> p['1']?.let { drawGlyph(ModernGlyph.ACHIEVEMENTS, it) } },
            PIN_MARK to { p -> pushPin(p) },
            SLASH_ICON to { p -> slash(p['K'], p['R']) },
            SPEAKER to { p -> speaker(p) },
            MAP_PIN to { p -> shadowed(p) { drawGlyph(ModernGlyph.PIN, it) } },
            POKE_DOLLAR to { p -> shadowed(p) { money(it) } },
            BOX_ARROW to { p -> boxArrow(p['F'], left = true) },
            BOX_ARROW_RIGHT to { p -> boxArrow(p['F'], left = false) },
        )
    }

    /** [bitmap]'s smooth drawing in the pixel one's palette; null = none. */
    fun drawer(bitmap: List<String>): (DrawScope.(Map<Char, Color>) -> Unit)? = DRAWERS.firstOrNull { it.first === bitmap }?.second

    /** Whether [bitmap] is drawn smooth in MODERN, one way or another (tests). */
    fun hasTwin(bitmap: List<String>): Boolean = ModernGlyph.forPixel(bitmap) != null || glyph(bitmap) != null || drawer(bitmap) != null

    private val DrawScope.unit get() = size.minDimension / 24f

    private fun DrawScope.at(x: Float, y: Float) = Offset(center.x + (x - 12f) * unit, center.y + (y - 12f) * unit)

    /** The status bar's one-colour marks with the text's soft shadow under them ('o' and 's'). */
    private fun DrawScope.shadowed(p: Map<Char, Color>, draw: DrawScope.(Color) -> Unit) = p['o']?.let { draw(it) }

    private fun DrawScope.disc(fill: Color?, rim: Color?) {
        fill?.let { drawCircle(it, 11f * unit) }
        rim?.let { drawCircle(it, 10.4f * unit, style = Stroke(1.6f * unit)) }
    }

    /** A hit: an eight-pointed burst, hot in the middle. */
    private fun DrawScope.burst(p: Map<Char, Color>) {
        val star = Path().apply {
            for (i in 0 until 16) {
                val r = if (i % 2 == 0) 11.5f else 6.6f
                val a = i * kotlin.math.PI / 8
                val o = at(12f + r * sin(a).toFloat(), 12f - r * cos(a).toFloat())
                if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y)
            }
            close()
        }
        p['R']?.let { drawPath(star, it); drawPath(star, it, style = Stroke(1.2f * unit, join = StrokeJoin.Round)) }
        p['O']?.let { drawCircle(it, 5.6f * unit) }
        p['Y']?.let { drawCircle(it, 3f * unit) }
    }

    private fun DrawScope.rings(outer: Color?, ring: Color?, middle: Color?) {
        outer?.let { drawCircle(it, 11.5f * unit) }
        ring?.let { drawCircle(it, 7.6f * unit, style = Stroke(2.6f * unit)) }
        middle?.let { drawCircle(it, 3.2f * unit) }
    }

    private fun DrawScope.daisy(petal: Color?, heart: Color?) {
        petal?.let { c ->
            for (i in 0 until 6) {
                val a = i * kotlin.math.PI / 3
                drawCircle(c, 4.3f * unit, at(12f + 6.4f * sin(a).toFloat(), 12f - 6.4f * cos(a).toFloat()))
            }
        }
        heart?.let { drawCircle(it, 3.8f * unit) }
    }

    /** A round-headed pin stuck in from the top left. */
    private fun DrawScope.pushPin(p: Map<Char, Color>) {
        p['G']?.let { drawLine(it, at(12f, 13f), at(20.5f, 21.5f), 2.4f * unit, StrokeCap.Round) }
        p['R']?.let { drawCircle(it, 7f * unit, at(9.5f, 9.5f)) }
        p['K']?.let { drawCircle(it, 7.4f * unit, at(9.5f, 9.5f), style = Stroke(1.4f * unit)) }
        p['W']?.let { drawCircle(it, 1.9f * unit, at(7f, 7f)) }
    }

    private fun DrawScope.slash(edge: Color?, line: Color?) {
        edge?.let { drawLine(it, at(3f, 21f), at(21f, 3f), 5f * unit, StrokeCap.Round) }
        line?.let { drawLine(it, at(3f, 21f), at(21f, 3f), 2.6f * unit, StrokeCap.Round) }
    }

    /** READ ALOUD's loudspeaker: '1' itself, 'a' and 'b' its waves. */
    private fun DrawScope.speaker(p: Map<Char, Color>) {
        val u = size.height / 20f
        fun o(x: Float, y: Float) = Offset(x * u, y * u)
        p['1']?.let { c ->
            val cone = Path().apply {
                moveTo(o(1.5f, 7f).x, o(1.5f, 7f).y)
                for ((x, y) in listOf(5f to 7f, 10.5f to 2f, 10.5f to 18f, 5f to 13f, 1.5f to 13f)) lineTo(x * u, y * u)
                close()
            }
            drawPath(cone, c); drawPath(cone, c, style = Stroke(1.6f * u, join = StrokeJoin.Round))
        }
        fun wave(c: Color?, r: Float) {
            if (c != null) drawArc(c, -45f, 90f, false, Offset((11f - r) * u, (10f - r) * u), Size(2 * r * u, 2 * r * u), style = Stroke(2f * u, cap = StrokeCap.Round))
        }
        wave(p['a'], 6f)
        wave(p['b'], 11f)
    }

    /** The games' money sign. */
    private fun DrawScope.money(c: Color) {
        val s = Stroke(2.4f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val a = at(8.5f, 21f); val b = at(8.5f, 3f)
        drawPath(Path().apply {
            moveTo(a.x, a.y); lineTo(b.x, b.y)
            at(13f, 3f).let { lineTo(it.x, it.y) }
            val q0 = at(19f, 3f); val q1 = at(19f, 7.5f); val q2 = at(19f, 12f); val q3 = at(13f, 12f)
            quadraticBezierTo(q0.x, q0.y, q1.x, q1.y); quadraticBezierTo(q2.x, q2.y, q3.x, q3.y)
            lineTo(at(8.5f, 12f).x, q3.y)
        }, c, style = s)
        for (y in listOf(12f, 16.5f)) drawLine(c, at(4.5f, y), at(14f, y), 2.4f * unit, StrokeCap.Round)
    }

    private fun DrawScope.boxArrow(c: Color?, left: Boolean) {
        if (c == null) return
        val inset = size.minDimension * 0.12f
        val (tip, back) = if (left) inset to size.width - inset else size.width - inset to inset
        val p = Path().apply { moveTo(tip, size.height / 2); lineTo(back, inset); lineTo(back, size.height - inset); close() }
        drawPath(p, c)
        drawPath(p, c, style = Stroke(inset, join = StrokeJoin.Round))
    }

    /** A battery [percent] full: [ink] its case, [fill] what's left. */
    fun DrawScope.battery(percent: Int, ink: Color, fill: Color) {
        val h = size.height
        val s = h * 0.12f
        val nub = h * 0.16f
        val w = size.width - nub - s * 0.5f
        drawRoundRect(ink, Offset(s / 2, s / 2), Size(w - s, h - s), CornerRadius(h * 0.26f), style = Stroke(s))
        drawRoundRect(ink, Offset(w + s * 0.3f, h * 0.32f), Size(nub, h * 0.36f), CornerRadius(nub * 0.5f))
        val room = w - 4 * s
        if (percent > 0) drawRoundRect(
            fill, Offset(2 * s, 2 * s), Size((room * percent.coerceAtMost(100) / 100f).coerceAtLeast(s * 1.4f), h - 4 * s), CornerRadius(h * 0.12f),
        )
    }

    /** An AREA map's marker centred on (cx, cy), [r] its radius: an item ball's disc, or a hidden item's diamond. */
    fun DrawScope.marker(diamond: Boolean, cx: Float, cy: Float, r: Float, fill: Color, rim: Color, alpha: Float) {
        val s = Stroke(r * 0.26f, join = StrokeJoin.Round)
        if (diamond) {
            val p = Path().apply { moveTo(cx, cy - r); lineTo(cx + r, cy); lineTo(cx, cy + r); lineTo(cx - r, cy); close() }
            drawPath(p, fill, alpha)
            drawPath(p, rim, alpha, s)
        } else {
            drawCircle(fill, r, Offset(cx, cy), alpha)
            drawCircle(rim, r, Offset(cx, cy), alpha, s)
        }
        drawCircle(Color.White, r * 0.22f, Offset(cx - r * 0.3f, cy - r * 0.3f), alpha)
    }

    /** [PlayerArrow] smooth, [r] half its height: a red arrow in white, or a dot with no [facing] read. */
    fun DrawScope.playerArrow(facing: String, cx: Float, cy: Float, r: Float) {
        val dark = Color(0xFF181818)
        val red = Color(0xFFE83828)
        val turn = when (facing) { "North" -> 0f; "East" -> 90f; "South" -> 180f; "West" -> 270f; else -> null }
        if (turn == null) {
            drawCircle(dark, r * 0.86f, Offset(cx, cy)); drawCircle(Color.White, r * 0.72f, Offset(cx, cy)); drawCircle(red, r * 0.48f, Offset(cx, cy))
            return
        }
        val p = Path().apply {
            moveTo(cx, cy - r * 0.8f); lineTo(cx + r * 0.72f, cy + r * 0.75f); lineTo(cx, cy + r * 0.36f); lineTo(cx - r * 0.72f, cy + r * 0.75f); close()
        }
        drawContext.canvas.save()
        drawContext.transform.rotate(turn, Offset(cx, cy))
        drawPath(p, dark, style = Stroke(r * 0.52f, join = StrokeJoin.Round))
        drawPath(p, Color.White, style = Stroke(r * 0.3f, join = StrokeJoin.Round))
        drawPath(p, red)
        drawContext.canvas.restore()
    }

    /** A randomized game's die, [side] px, its top left at (x, y). */
    fun DrawScope.die(x: Float, y: Float, side: Float, edge: Color, face: Color, pip: Color) {
        drawRoundRect(edge, Offset(x, y), Size(side, side), CornerRadius(side * 0.24f))
        val e = side * 0.08f
        drawRoundRect(face, Offset(x + e, y + e), Size(side - 2 * e, side - 2 * e), CornerRadius(side * 0.18f))
        for ((dx, dy) in listOf(0.29f to 0.29f, 0.71f to 0.29f, 0.29f to 0.71f, 0.71f to 0.71f)) drawCircle(pip, side * 0.09f, Offset(x + side * dx, y + side * dy))
    }
}
