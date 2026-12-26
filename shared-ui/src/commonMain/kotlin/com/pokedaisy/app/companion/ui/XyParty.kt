package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import com.pokedaisy.app.companion.data.GENDER_SYMBOL_FEMALE
import com.pokedaisy.app.companion.data.GENDER_SYMBOL_MALE
import com.pokedaisy.app.companion.data.MonView
import com.pokedaisy.app.companion.i18n.tr

/*
 * Pokemon X / Y's own look for the companion (the user's call: the 3DS games' smooth UI, not the app's pixel windows;
 * colours sampled from the game's party screen, headless, 2026-11-15): its party screen's striped green backdrop, its
 * pill-shaped slots in a green rim with the level on a tab, and the HUD's pieces built from them (XyFieldHud).
 */

internal object XyColors {
    val outline = Color(0xFF2B8E26)
    val rimTop = Color(0xFFB4ED88)
    val rimBottom = Color(0xFF6CAF4B)
    val faceTop = Color(0xFFEEF0E8)
    val faceBottom = Color(0xFFD6D8CF)
    val faceLow = Color(0xFFFFFFFF)
    val tabTop = Color(0xFFA9E585)
    val tabBottom = Color(0xFF4B9829)
    val hpFrame = Color(0xFF222222)
    val hpLabel = Color(0xFFBBBBBB)
    val hpHigh = Color(0xFF00F200)
    val hpHighDark = Color(0xFF00A300)
    val hpMid = Color(0xFFF8D800)
    val hpMidDark = Color(0xFFC09000)
    val hpLow = Color(0xFFF84040)
    val hpLowDark = Color(0xFFB01818)
    val name = Color(0xFF202020)
    val male = Color(0xFF2E8CF0)
    val female = Color(0xFFF04848)
    val backTop = Color(0xFFB2D6A4)
    val backBottom = Color(0xFF8DBC96)
    val stripe = Color(0xFF7FA77A)
}

/**
 * The colours that make a panel X's green or Y's red: its dark edge, the rim's two tones, a tab's, a panel's backdrop.
 * The HUD takes the game's ([forHud]: Y's red, the user's call 2026-11-16; Y's own menus are X's green, so the red is
 * ours, from Y's logo and Yveltal); the companion's party screen keeps the game's green ([GREEN]).
 */
class XyTint(
    val outline: Color,
    val rimTop: Color,
    val rimBottom: Color,
    val tabTop: Color,
    val tabBottom: Color,
    val backTop: Color,
    val backBottom: Color,
    /** The party backdrop's diagonal stripes. */
    val stripe: Color = XyColors.stripe,
) {
    companion object {
        val GREEN = XyTint(
            XyColors.outline, XyColors.rimTop, XyColors.rimBottom, XyColors.tabTop, XyColors.tabBottom,
            XyColors.backTop, XyColors.backBottom,
        )
        /** Y's: the same lightness steps as X's greens, in Y's crimson. */
        val RED = XyTint(
            outline = Color(0xFFA0222C),
            rimTop = Color(0xFFF7A9AC),
            rimBottom = Color(0xFFD24F5A),
            tabTop = Color(0xFFF29A9F),
            tabBottom = Color(0xFFB02A36),
            backTop = Color(0xFFE6B8BB),
            backBottom = Color(0xFFC9939A),
        )

        /** Omega Ruby's: the same lightness steps in its ruby red (from its logo and Groudon; the game's own menus are
         * grey with the PlayNav's orange). */
        val RUBY = XyTint(
            outline = Color(0xFF8E1B22),
            rimTop = Color(0xFFF4A3A6),
            rimBottom = Color(0xFFCB3B45),
            tabTop = Color(0xFFF08A90),
            tabBottom = Color(0xFFA51F2B),
            backTop = Color(0xFFE9CBCB),
            backBottom = Color(0xFFCB9DA1),
            stripe = Color(0xFFB07C82),
        )

        /** Alpha Sapphire's: sapphire blue (its logo and Kyogre). */
        val SAPPHIRE = XyTint(
            outline = Color(0xFF1E4FA0),
            rimTop = Color(0xFFA8CCF4),
            rimBottom = Color(0xFF4E86D0),
            tabTop = Color(0xFF8EBCF0),
            tabBottom = Color(0xFF2A64B8),
            backTop = Color(0xFFC6DBF0),
            backBottom = Color(0xFF97B9DB),
            stripe = Color(0xFF7C9CC2),
        )

        /** Sun's: its orange (the logo and Solgaleo) round the menus' cyan (the X menu's backdrop, sampled headless). */
        val SUN = XyTint(
            outline = Color(0xFFB2560A),
            rimTop = Color(0xFFFFD39A),
            rimBottom = Color(0xFFF0952E),
            tabTop = Color(0xFFFFC070),
            tabBottom = Color(0xFFD9700E),
            backTop = Color(0xFFB9F0F2),
            backBottom = Color(0xFF6CC4E4),
            stripe = Color(0xFF4FA9CC),
        )

        /** Moon's: the X menu's own indigo bands (#2A3B90 / #435CB7 / #5768EC, sampled headless) round its cyan. */
        val MOON = XyTint(
            outline = Color(0xFF2A3B90),
            rimTop = Color(0xFFA9B4F4),
            rimBottom = Color(0xFF5768E3),
            tabTop = Color(0xFF8E9BEE),
            tabBottom = Color(0xFF435CB7),
            backTop = Color(0xFFB9F0F2),
            backBottom = Color(0xFF6CC4E4),
            stripe = Color(0xFF4FA9CC),
        )

        /** Ultra Sun's: the X menu's gold (#C88E12 / #E0C72A / #F7EF8C, sampled headless) all round. */
        val ULTRA_SUN = XyTint(
            outline = Color(0xFF9C6A08),
            rimTop = Color(0xFFFFEB9C),
            rimBottom = Color(0xFFE0B020),
            tabTop = Color(0xFFFFDA6A),
            tabBottom = Color(0xFFC88E12),
            backTop = Color(0xFFFFF6C0),
            backBottom = Color(0xFFEFDC70),
            stripe = Color(0xFFE0C72A),
        )

        /** Ultra Moon's: the X menu's azure (#3375D8 / #48ABE5 / #82DCF5, sampled headless) all round. */
        val ULTRA_MOON = XyTint(
            outline = Color(0xFF1E58B8),
            rimTop = Color(0xFFB4E6FA),
            rimBottom = Color(0xFF48ABE5),
            tabTop = Color(0xFF90D2F4),
            tabBottom = Color(0xFF3375D8),
            backTop = Color(0xFFD2F6FC),
            backBottom = Color(0xFF82DCF5),
            stripe = Color(0xFF6CC7F0),
        )

        fun forHud(game: com.pokedaisy.app.companion.data.GameKind?): XyTint = when (game) {
            com.pokedaisy.app.companion.data.GameKind.POKEMON_Y -> RED
            com.pokedaisy.app.companion.data.GameKind.POKEMON_OMEGA_RUBY -> RUBY
            com.pokedaisy.app.companion.data.GameKind.POKEMON_ALPHA_SAPPHIRE -> SAPPHIRE
            com.pokedaisy.app.companion.data.GameKind.POKEMON_SUN -> SUN
            com.pokedaisy.app.companion.data.GameKind.POKEMON_MOON -> MOON
            com.pokedaisy.app.companion.data.GameKind.POKEMON_ULTRA_SUN -> ULTRA_SUN
            com.pokedaisy.app.companion.data.GameKind.POKEMON_ULTRA_MOON -> ULTRA_MOON
            else -> GREEN
        }

        /** The companion's party screen and backdrop: X / Y keep the game's green; the others their version's colour. */
        fun forGame(game: com.pokedaisy.app.companion.data.GameKind?): XyTint =
            if (game == com.pokedaisy.app.companion.data.GameKind.POKEMON_Y) GREEN else forHud(game)
    }
}

/** The game's party backdrop: a soft green, lighter at the top, crossed by thin darker diagonal stripes. */
@Composable
fun XyBackdrop(modifier: Modifier = Modifier.fillMaxSize(), tint: XyTint = XyTint.GREEN) {
    if (PlainBackdrop(modifier)) return
    Canvas(modifier) {
        drawRect(Brush.verticalGradient(listOf(tint.backTop, tint.backBottom)))
        // One stripe every five game pixels of a 320-wide touch screen, as the game's.
        val step = (size.width / 64f).coerceAtLeast(4f)
        val w = (step * 0.28f).coerceAtLeast(1f)
        var x = -size.height
        while (x < size.width) {
            drawLine(tint.stripe.copy(alpha = 0.35f), Offset(x, size.height), Offset(x + size.height, 0f), w)
            x += step
        }
    }
}

/** The PARTY tab in the game's look: two columns of its pill slots, the right one set half a slot lower. */
@Composable
fun XyPartyScreen(party: List<MonView>, onMonClick: (MonView) -> Unit, tint: XyTint = XyTint.GREEN) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val gap = w * 0.02f
        // Wide and short, as the game's (158 x 58 of its 320); smaller where the tab is short.
        var slotW = (w - gap * 3) / 2f
        var slotH = slotW * 0.37f
        val stagger = slotH * 0.28f
        val needH = slotH * 3 + gap * 2 + stagger
        if (needH > h - gap * 2) {
            val k = (h - gap * 2) / needH
            slotW *= k
            slotH *= k
        }
        val totalW = slotW * 2 + gap
        val totalH = slotH * 3 + gap * 2 + slotH * 0.28f
        val x0 = (w - totalW) / 2f
        val y0 = (h - totalH) / 2f
        val density = LocalDensity.current
        party.take(6).forEachIndexed { i, mon ->
            val col = i % 2
            val row = i / 2
            val x = x0 + col * (slotW + gap)
            val y = y0 + row * (slotH + gap) + if (col == 1) slotH * 0.28f else 0f
            XyPartySlot(
                mon, slotW, slotH,
                Modifier.offset { IntOffset(x.toInt(), y.toInt()) }
                    .size(with(density) { slotW.toDp() }, with(density) { slotH.toDp() })
                    .clickable(remember { MutableInteractionSource() }, null) { onMonClick(mon) },
                tint = tint,
            )
        }
    }
}

/** One party slot as the game draws it, [w] x [h] px: the icon, name and gender, the level on its tab, HP. */
@Composable
fun XyPartySlot(
    mon: MonView, w: Float, h: Float, modifier: Modifier = Modifier, tint: XyTint = XyTint.GREEN,
    /** VIEW MODERN's party (the user's calls, 2026-11-29): smaller words and icon, the HP bar right of the icon with its
     * label on the bar's grey end. The 3DS games keep the game's own proportions. */
    modern: Boolean = false,
) {
    // Text and icon scale (1 = the game's), and the HP bar's left edge as a share of the width.
    val t = if (modern) 0.82f else 1f
    val icon = if (modern) 0.78f else 0.92f
    val barLeft = if (modern) 0.31f else 0.22f
    val density = LocalDensity.current
    fun dp(px: Float) = with(density) { px.toDp() }
    // Sizes by the game's shape (158 x 58): a taller cell (the Thor's companion) keeps its icon and words that size
    // and only gains room, else they grew into each other. Places stay shares of the cell.
    val sh = minOf(h, w * 0.37f)
    val sFace = sh * 0.88f
    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) { drawXyPill(Rect(0f, h * 0.12f, w, h), sh, tint) }
        // The level's tab on the top rim, right of the middle.
        Box(
            Modifier.offset { IntOffset((w * 0.56f).toInt(), (h * 0.14f - sh * if (modern) 0.1f else 0.14f).toInt()) }.size(dp(minOf(w * 0.36f, sh * 0.97f)), dp(sh * 0.28f)),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) { drawXyTab(tint) }
            if (!mon.isEgg) XyText(tr("LV {0}", mon.level), sh * if (modern) 0.15f else 0.2f, Color.White, Color.Black, sh * 0.025f)
        }
        val faceTop = h * 0.12f
        val faceH = h - faceTop
        // (The icon stands at the bottom of its square frame, as a GBA icon does: lifted to the slot's middle. With POKéMON
        // PICTURES, the Game Boy games' front picture fills its square itself: centred.)
        val picture = LocalPokemonPictures.current != null && !mon.isEgg && mon.species > 0
        MonIcon(
            mon, size = dp(sFace * icon),
            modifier = Modifier.offset {
                IntOffset((w * 0.035f).toInt(), (faceTop + faceH * 0.5f - sFace * icon * if (picture) 0.5f else 0.67f).toInt())
            },
        )
        Box(Modifier.offset { IntOffset((w * barLeft.coerceAtLeast(0.29f)).toInt(), (faceTop + faceH * 0.12f).toInt()) }.width(dp(w * 0.5f))) {
            XyText(if (modernView) com.pokedaisy.app.companion.i18n.ModernCase.of(mon.shownName) else mon.shownName,
                sFace * 0.3f * t, XyColors.name, Color.Transparent, 0f, weight = FontWeight.Medium)
        }
        val gender = when (mon.genderSymbol) {
            GENDER_SYMBOL_MALE -> "♂" to XyColors.male
            GENDER_SYMBOL_FEMALE -> "♀" to XyColors.female
            else -> null
        }
        if (gender != null && !mon.isEgg) Box(Modifier.offset { IntOffset((w * 0.84f).toInt(), (faceTop + faceH * 0.1f).toInt()) }) {
            XyText(gender.first, sFace * 0.32f * t, gender.second, Color.White, sFace * 0.02f)
        }
        if (!mon.isEgg) {
            // The bar: the game's height (by its shape), from right of the icon in MODERN.
            val barH = minOf(faceH * 0.14f, sFace * 0.17f)
            val barTop = faceTop + faceH * (if (modern) 0.55f else 0.63f) - barH / 2f
            val bar = Rect(w * barLeft, barTop, w * 0.72f, barTop + barH)
            Canvas(Modifier.fillMaxSize()) {
                drawXyHpBar(bar, mon.hp, mon.maxHp)
            }
            // "HP" on the bar's grey end ([drawXyHpBar]'s label: the bar's height x 1.6), centred on it.
            Box(
                Modifier.offset { IntOffset(bar.left.toInt(), bar.top.toInt()) }.size(dp(bar.height * 1.6f), dp(bar.height)),
                contentAlignment = Alignment.Center,
            ) { XyText(tr("HP"), bar.height * 0.62f, Color.Black, Color.Transparent, 0f) }
            // MODERN: the numbers small, dark, just under the bar (the user's call); the game's: white and outlined, lower.
            if (modern) Box(Modifier.offset { IntOffset((bar.left + bar.height * 1.8f).toInt(), (bar.bottom + bar.height * 0.15f).toInt()) }) {
                XyText("${mon.hp}/${mon.maxHp}", sFace * 0.17f, XyColors.name, Color.Transparent, 0f, weight = FontWeight.Medium)
            } else Box(Modifier.offset { IntOffset((bar.left + bar.height * 0.4f).toInt(), (faceTop + faceH * 0.71f).toInt()) }) {
                XyText("${mon.hp}/${mon.maxHp}", sFace * 0.25f, Color.White, Color.Black, sFace * 0.03f)
            }
            val status = if (mon.hp == 0) "FNT" else mon.status
            if (status.isNotEmpty()) Box(Modifier.offset { IntOffset((w * 0.74f).toInt(), (faceTop + faceH * 0.55f).toInt()) }) {
                XyStatusTag(status, sFace * 0.2f * t)
            }
        }
    }
}

/** A status (or FNT) as the game's small coloured tag. */
@Composable
internal fun XyStatusTag(status: String, size: Float) {
    val color = when (status) {
        "PSN", "TOX" -> Color(0xFFA040C0)
        "PAR" -> Color(0xFFD8B020)
        "SLP" -> Color(0xFF8A8A8A)
        "BRN" -> Color(0xFFE06030)
        "FRZ" -> Color(0xFF50A8E0)
        else -> Color(0xFFC03030)
    }
    Box(
        Modifier.drawBehind { drawRoundRect(color, cornerRadius = CornerRadius(this.size.height / 2)) },
        contentAlignment = Alignment.Center,
    ) {
        XyText(" ${com.pokedaisy.app.companion.i18n.statusTag(status)} ", size, Color.White, Color.Black.copy(alpha = 0.5f), size * 0.08f)
    }
}

/** The game's pill: a dark green outline, a light-to-dark green rim, the face light above a white lower lobe. */
internal fun DrawScope.drawXyPill(r: Rect, h: Float, tint: XyTint = XyTint.GREEN) {
    val radius = r.height / 2f
    drawRoundRect(Color.Black.copy(alpha = 0.22f), Offset(r.left, r.top + h * 0.04f), r.size, CornerRadius(radius))
    drawRoundRect(tint.outline, r.topLeft, r.size, CornerRadius(radius))
    val rim = r.deflate(h * 0.025f)
    drawRoundRect(Brush.verticalGradient(listOf(tint.rimTop, tint.rimBottom), rim.top, rim.bottom), rim.topLeft, rim.size, CornerRadius(rim.height / 2))
    val face = rim.deflate(h * 0.07f)
    val fr = CornerRadius(face.height / 2)
    drawRoundRect(Brush.verticalGradient(listOf(XyColors.faceTop, XyColors.faceBottom), face.top, face.bottom), face.topLeft, face.size, fr)
    // The lower white lobe, its top edge a gentle wave (higher on the left), as the game's face.
    val lobe = Path().apply {
        moveTo(face.left, face.top + face.height * 0.62f)
        cubicTo(
            face.left + face.width * 0.35f, face.top + face.height * 0.45f,
            face.left + face.width * 0.65f, face.top + face.height * 0.78f,
            face.right, face.top + face.height * 0.55f,
        )
        lineTo(face.right, face.bottom)
        lineTo(face.left, face.bottom)
        close()
    }
    val clip = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(face, fr)) }
    clipPath(clip) { drawPath(lobe, XyColors.faceLow) }
}

/** The level's tab: a small green pill with a dark edge. */
internal fun DrawScope.drawXyTab(tint: XyTint = XyTint.GREEN) {
    val r = CornerRadius(size.height / 2)
    drawRoundRect(tint.outline, cornerRadius = r)
    val i = Rect(size.height * 0.08f, size.height * 0.08f, size.width - size.height * 0.08f, size.height * 0.92f)
    drawRoundRect(Brush.verticalGradient(listOf(tint.tabTop, tint.tabBottom), i.top, i.bottom), i.topLeft, i.size, CornerRadius(i.height / 2))
}

/** HP as the game's bar: a grey "HP" end, the bar green / yellow / red by what's left, in a dark frame. */
internal fun DrawScope.drawXyHpBar(r: Rect, hp: Int, maxHp: Int) {
    val frame = CornerRadius(r.height / 2)
    drawRoundRect(XyColors.hpFrame, r.topLeft, r.size, frame)
    val label = Rect(r.left, r.top, r.left + r.height * 1.6f, r.bottom).deflate(r.height * 0.12f)
    drawRoundRect(XyColors.hpLabel, label.topLeft, label.size, CornerRadius(label.height / 2))
    val bar = Rect(label.right + r.height * 0.15f, r.top + r.height * 0.18f, r.right - r.height * 0.25f, r.bottom - r.height * 0.18f)
    val share = if (maxHp > 0) (hp.toFloat() / maxHp).coerceIn(0f, 1f) else 0f
    if (share > 0f) {
        val (light, dark) = when {
            share > 0.5f -> XyColors.hpHigh to XyColors.hpHighDark
            share > 0.2f -> XyColors.hpMid to XyColors.hpMidDark
            else -> XyColors.hpLow to XyColors.hpLowDark
        }
        val filled = Size(bar.width * share, bar.height)
        drawRoundRect(Brush.verticalGradient(listOf(light, dark), bar.top, bar.bottom), bar.topLeft, filled, CornerRadius(bar.height / 2))
    }
}

/**
 * VIEW MODERN's party colours (the user's call, 2026-11-29: X / Y's party screen for every game): X / Y's lightness steps
 * round [base], the header band's colour, so the THEME (or IN GAME's GAME COLORS) gives the slots and the backdrop.
 */
fun XyTint.Companion.of(base: Color, dark: Boolean): XyTint {
    fun mix(a: Color, b: Color, t: Float) = androidx.compose.ui.graphics.lerp(a, b, t)
    val night = Color(0xFF151B2B)
    return XyTint(
        outline = mix(base, Color.Black, 0.45f),
        rimTop = mix(base, Color.White, 0.55f),
        rimBottom = base,
        tabTop = mix(base, Color.White, 0.4f),
        tabBottom = mix(base, Color.Black, 0.25f),
        backTop = if (dark) mix(base, night, 0.72f) else mix(base, Color.White, 0.74f),
        backBottom = if (dark) mix(base, night, 0.82f) else mix(base, Color.White, 0.56f),
        stripe = if (dark) mix(base, night, 0.55f) else mix(base, Color.White, 0.3f),
    )
}

/** MODERN's party colours now: the header band's colour (THEME / GAME COLORS), dark mode's steps at night. */
@Composable
fun modernPartyTint(): XyTint {
    // A 3DS game on GAME COLORS: the game's own party colours.
    if (CompanionSkins.n3dsOwnLook) return XyTint.forGame(com.pokedaisy.app.companion.data.activeGame)
    val base = OptionColors.headerFill
    val dark = com.pokedaisy.app.companion.ui.theme.DarkMode.on
    return remember(base, dark) { XyTint.of(base, dark) }
}

/**
 * VIEW MODERN's party slot: X / Y's pill ([XyPartySlot]) in [tint], filling its cell; the selected one in red corner
 * markers round the pill's ends, as the game marks its cursor (no arrow). An empty slot draws nothing, as in the game.
 */
@Composable
fun ModernXySlot(
    mon: MonView?, selected: Boolean, onClick: () -> Unit, tint: XyTint, modifier: Modifier = Modifier, sound: Boolean = true,
) {
    if (mon == null) { Box(modifier); return }
    BoxWithConstraints(modifier.slotClickable(sound, enabled = true, onClick = onClick)) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        // Room round the pill for the markers (as little as they need: the pill as tall as the cell allows).
        val m = h * 0.045f
        val density = LocalDensity.current
        Box(
            Modifier.offset { IntOffset(m.toInt(), m.toInt()) }
                .size(with(density) { (w - 2 * m).toDp() }, with(density) { (h - 2 * m).toDp() }),
        ) { XyPartySlot(mon, w - 2 * m, h - 2 * m, tint = tint, modern = true) }
        if (selected) Canvas(Modifier.fillMaxSize()) {
            // The pill sits [m] in, under its level tab (12% of its height).
            val ph = h - 2 * m
            val top = m + ph * 0.12f
            val pill = Rect(m, top, w - m, h - m)
            val r = pill.height / 2f + m * 0.55f
            val stroke = androidx.compose.ui.graphics.drawscope.Stroke(m * 0.75f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            val red = Color(0xFFE8423C)
            val left = Offset(pill.left + pill.height / 2f, pill.center.y)
            val right = Offset(pill.right - pill.height / 2f, pill.center.y)
            fun arc(c: Offset, start: Float) =
                drawArc(red, start, 55f, false, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r), style = stroke)
            arc(left, 192f); arc(left, 113f); arc(right, 293f); arc(right, 12f)
        }
    }
}

/** Where a MODERN party slot's tags go ([ModernXySlot]): on the rim's top edge, left of the level's tab. */
internal fun Modifier.xyBadgeRoom(): Modifier = this.then(
    Modifier.layout { measurable, constraints ->
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val m = h * 0.045f
        val sh = minOf(h - 2 * m, (w - 2 * m) * 0.37f)
        val start = (m + (w - 2 * m) * 0.12f).toInt()
        val end = (m + (w - 2 * m) * 0.56f).toInt()
        val p = measurable.measure(constraints.copy(minWidth = 0, maxWidth = (end - start).coerceAtLeast(0), minHeight = 0, maxHeight = (sh * 0.3f).toInt()))
        layout(w, h) { p.place(start, m.toInt()) }
    },
)
