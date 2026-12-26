package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.pokedaisy.app.companion.data.ConquestArt
import com.pokedaisy.app.companion.data.activeTypeNames
import com.pokedaisy.app.companion.ui.theme.AppColors
import com.pokedaisy.app.companion.ui.theme.gbaFocusRing

/*
 * Pokemon Conquest's look, rebuilt from its own menus (colours sampled headless off the US cart, 2026-12-19): slanted navy
 * title plates edged in gold, cream cards on a latticed tan paper flecked with gold, indigo keys with a pale top edge, yellow
 * numerals on a dark slanted plate, blue for the player's side and red for the others'. The pieces are drawn here; the faces,
 * Pokemon and castles are the cart's ([ConquestArt]).
 */

/** The game's menu colours, by day and (DARK MODE) by night: the same paper and cards after dark, the plates unchanged. */
class ConquestPalette(
    val paperTop: Color, val paperBottom: Color, val lattice: Color, val fleck: Color,
    val card: Color, val cardLow: Color, val cardPicked: Color, val cardEdge: Color, val cardShadow: Color, val rule: Color,
    val text: Color, val textShadow: Color, val muted: Color,
    /** A word the game picks out (its red-brown), yours, theirs, done. */
    val key: Color, val mine: Color, val foe: Color, val good: Color,
)

object ConquestColors {
    val DAY = ConquestPalette(
        paperTop = Color(0xFFCBA292), paperBottom = Color(0xFFE3D3B2), lattice = Color(0x30FFFFFF), fleck = Color(0xFFF3DB6A),
        card = Color(0xFFFBFBE3), cardLow = Color(0xFFDBD392), cardPicked = Color(0xFFFFF0A8), cardEdge = Color(0xFF928261), cardShadow = Color(0xFF595149),
        rule = Color(0xFFCBBA71),
        text = Color(0xFF3C3C3C), textShadow = Color(0xFFDFD7C0), muted = Color(0xFF7A6C58),
        key = Color(0xFFB02818), mine = Color(0xFF2040B8), foe = Color(0xFFB02818), good = Color(0xFF1C7A3A),
    )
    val NIGHT = ConquestPalette(
        paperTop = Color(0xFF2A1F24), paperBottom = Color(0xFF3A3026), lattice = Color(0x12FFFFFF), fleck = Color(0xFF8A7430),
        card = Color(0xFF332C2A), cardLow = Color(0xFF453C2C), cardPicked = Color(0xFF5A4A22), cardEdge = Color(0xFF8A7850), cardShadow = Color(0xFF14100E),
        rule = Color(0xFF5E5238),
        text = Color(0xFFF3EBDB), textShadow = Color(0xFF14100E), muted = Color(0xFFB8A88C),
        key = Color(0xFFFF9A78), mine = Color(0xFF8FB0FF), foe = Color(0xFFFF8A78), good = Color(0xFF7FDC9A),
    )
    val now: ConquestPalette get() = if (OptionColors.dark) NIGHT else DAY

    /** A title plate: its gold edge (light outside, dark inside) round navy with a lighter band through it; an enemy's in red. */
    val GOLD = Color(0xFFFBE38A)
    val GOLD_DARK = Color(0xFF927130)
    val NAVY = Color(0xFF30419A)
    val NAVY_LIGHT = Color(0xFF3849C3)
    val NAVY_DARK = Color(0xFF202871)
    val RED = Color(0xFF9A2820)
    val RED_LIGHT = Color(0xFFC84030)
    val RED_DARK = Color(0xFF6A1410)
    /** The keys (Menu, Lists, Next Month). */
    val KEY_FACE = Color(0xFF554DE7)
    val KEY_LIGHT = Color(0xFF8A8EFF)
    val KEY_DARK = Color(0xFF34249E)
    val KEY_PICKED = Color(0xFF7D86FF)
    val KEY_SHADOW = Color(0xFF3C3C3C)
    /** The cursor's yellow outline, and the numerals on their dark plate. */
    val CURSOR = Color(0xFFFFFF00)
    val NUMERAL = Color(0xFFFBE320)
    val NUMERAL_PLATE = Color(0xFF3A2820)
    val HP = Color(0xFF3892DB)
    val HP_FOE = Color(0xFFD83828)
    val HP_LOST = Color(0xFF101871)
}

private val c get() = ConquestColors.now

/** The paper behind everything: the game's tan, darker at the top, its lattice and a few gold flecks. */
@Composable
fun ConquestBackdrop(modifier: Modifier = Modifier.fillMaxSize()) {
    val p = c
    Box(
        modifier.drawWithCache {
            val u = gbaPixelPx()
            val stepX = 24 * u
            val stepY = 12 * u
            // The lattice as one path (a diamond net): drawn once per frame, not a tile a thousand times.
            val net = Path().apply {
                var x = -size.height * 2
                while (x < size.width + size.height * 2) {
                    moveTo(x, 0f); lineTo(x + size.height * stepX / stepY, size.height)
                    moveTo(x, 0f); lineTo(x - size.height * stepX / stepY, size.height)
                    x += stepX
                }
            }
            val paper = Brush.verticalGradient(listOf(p.paperTop, p.paperBottom))
            onDrawBehind {
                drawRect(paper)
                drawPath(net, p.lattice, style = androidx.compose.ui.graphics.drawscope.Stroke(2 * u))
                for (i in 0 until 26) {
                    val fx = ((i * 197 + 31) % 1000) / 1000f * size.width
                    val fy = ((i * 389 + 77) % 1000) / 1000f * size.height
                    drawRect(p.fleck, Offset(fx - fx % u, fy - fy % u), Size(if (i % 3 == 0) 2 * u else u, u))
                }
            }
        },
    )
}

/** Text in the game's dark ink (or [color]) with its pale shadow; white on a plate with the plate's dark one. [fit]: its letters narrowed to the room rather than cut (a name, a number). */
@Composable
internal fun CqText(
    text: String, m: GbaTextMetrics, color: Color = c.text, modifier: Modifier = Modifier, maxLines: Int = 1, bold: Boolean = false,
    shadow: Color = c.textShadow, fit: Boolean = false,
) = GbaText(text, color, shadow, m, if (fit) modifier.narrowToFit(m, start = true) else modifier, maxLines = maxLines, bold = bold)

/**
 * A title plate: navy (an enemy's: red) between gold lines, its right end cut on a slant. [note] sits at the right in its
 * lighter weight.
 */
@Composable
internal fun CqPlate(text: String, m: GbaTextMetrics, modifier: Modifier = Modifier, foe: Boolean = false, note: String? = null) {
    val fill = if (foe) ConquestColors.RED else ConquestColors.NAVY
    val light = if (foe) ConquestColors.RED_LIGHT else ConquestColors.NAVY_LIGHT
    val dark = if (foe) ConquestColors.RED_DARK else ConquestColors.NAVY_DARK
    Row(
        modifier.drawBehind {
            val u = gbaPixelPx()
            val slant = 7 * u
            fun shape(inset: Float) = Path().apply {
                moveTo(inset, inset); lineTo(size.width - inset * 1.6f, inset); lineTo(size.width - slant - inset * 0.6f, size.height - inset); lineTo(inset, size.height - inset); close()
            }
            drawPath(shape(0f), ConquestColors.GOLD_DARK)
            drawPath(shape(u), ConquestColors.GOLD)
            drawPath(shape(2 * u), dark)
            drawPath(shape(3 * u), fill)
            // The band of light through the middle of the plate.
            val x = size.width * 0.55f
            clipPath(shape(3 * u)) { drawPath(
                Path().apply {
                    moveTo(x, 3 * u); lineTo(x + size.height * 0.9f, 3 * u); lineTo(x + size.height * 0.2f, size.height - 3 * u)
                    lineTo(x - size.height * 0.7f, size.height - 3 * u); close()
                },
                light,
            ) }
        }.padding(start = m.u * 7, end = m.u * 14, top = m.u * 3, bottom = m.u * 4),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(m.u * 6),
    ) {
        CqText(text, m, Color.White, Modifier.weight(1f, fill = false), shadow = dark)
        if (note != null) CqText(note, rememberGbaTextMetrics(1f), ConquestColors.GOLD, shadow = dark)
    }
}

/** The cream slip at the top right: the date, the gold. Its left end cut on a slant. */
@Composable
internal fun CqSlip(text: String, m: GbaTextMetrics, modifier: Modifier = Modifier, coin: Boolean = false) {
    val p = c
    Row(
        modifier.drawBehind {
            val u = gbaPixelPx()
            fun shape(i: Float) = Path().apply {
                moveTo(i * 2, i); lineTo(size.width - i, i); lineTo(size.width - i, size.height - i); lineTo(7 * u + i, size.height - i); close()
            }
            drawPath(shape(0f), p.cardEdge)
            drawPath(shape(u), p.card)
        }.padding(start = m.u * 12, end = m.u * 6, top = m.u * 2, bottom = m.u * 3),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(m.u * 4),
    ) {
        if (coin) Canvas(Modifier.size(m.u * 6, m.u * 9)) {
            val u = gbaPixelPx()
            drawPixelRoundRect(Color(0xFFB07818), Offset.Zero, size, 2 * u)
            drawPixelRoundRect(Color(0xFFF8C830), Offset(u, u), Size(size.width - 2 * u, size.height - 2 * u), u)
            for (i in 0 until 3) drawRect(Color(0xFFB07818), Offset(2 * u, (2 + 2 * i) * u), Size(size.width - 4 * u, u))
        }
        CqText(text, m)
    }
}

/** A cream card in the game's brown line with its hard shadow; [picked] = the cursor's yellow outline round it. */
@Composable
internal fun CqCard(
    modifier: Modifier = Modifier, picked: Boolean = false, pad: PaddingValues? = null, content: @Composable () -> Unit,
) {
    val p = c
    val u = with(LocalDensity.current) { gbaPixelPx().toDp() }
    Box(
        modifier.drawBehind { drawCqCard(p, picked) }.padding(pad ?: PaddingValues(start = u * 6, end = u * 7, top = u * 5, bottom = u * 7)),
    ) { content() }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCqCard(p: ConquestPalette, picked: Boolean) {
    val u = gbaPixelPx()
    val box = Size(size.width - 2 * u, size.height - 2 * u)
    drawPixelRoundRect(p.cardShadow, Offset(2 * u, 2 * u), box, 2 * u)
    drawPixelRoundRect(if (picked) ConquestColors.CURSOR else p.cardEdge, Offset.Zero, box, 2 * u)
    val line = if (picked) 2 * u else u
    drawPixelRoundRect(if (picked) p.cardPicked else p.card, Offset(line, line), Size(box.width - 2 * line, box.height - 2 * line), u)
}

/** A section of a page: its plate with the card under it, the plate's foot on the card's edge. */
@Composable
internal fun CqSection(
    title: String, modifier: Modifier = Modifier, note: String? = null, foe: Boolean = false, content: @Composable ColumnScope.() -> Unit,
) {
    val m = rememberGbaTextMetrics()
    Column(modifier) {
        CqPlate(title, m, foe = foe, note = note)
        CqCard(Modifier.fillMaxWidth()) { Column(verticalArrangement = Arrangement.spacedBy(m.u * 3), content = content) }
    }
}

/** A tap target of the game's kind, ringed for the D-pad. */
internal fun Modifier.cqTap(onClick: () -> Unit): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val u = with(LocalDensity.current) { gbaPixelPx().toDp() }
    gbaFocusRing(focused, PixelRoundedShape(u * 2)).soundClickable(interaction, null, onClick = onClick)
}

/** One of the game's indigo keys; [on] = the one picked (lighter, in the cursor's yellow). */
@Composable
internal fun CqKey(text: String, m: GbaTextMetrics, modifier: Modifier = Modifier, on: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier.cqTap(onClick).drawBehind {
            val u = gbaPixelPx()
            val box = Size(size.width - u, size.height - 2 * u)
            drawPixelRoundRect(ConquestColors.KEY_SHADOW, Offset(u, 2 * u), box, 2 * u)
            drawPixelRoundRect(if (on) ConquestColors.CURSOR else ConquestColors.KEY_DARK, Offset.Zero, box, 2 * u)
            drawPixelRoundRect(if (on) ConquestColors.KEY_PICKED else ConquestColors.KEY_FACE, Offset(u, u), Size(box.width - 2 * u, box.height - 2 * u), u)
            drawRect(ConquestColors.KEY_LIGHT, Offset(2 * u, u), Size(box.width - 4 * u, u))
        }.padding(start = m.u * 6, end = m.u * 7, top = m.u * 3, bottom = m.u * 5),
        contentAlignment = Alignment.Center,
    ) { CqText(text, m, Color.White, shadow = ConquestColors.KEY_DARK) }
}

/** A number the game prints in yellow on its dark slanted plate (a Warrior's strength). */
@Composable
internal fun CqNumber(value: Int, m: GbaTextMetrics, modifier: Modifier = Modifier, digits: Int = 3) {
    Box(
        modifier.drawBehind {
            val s = 5 * gbaPixelPx()
            drawPath(Path().apply { moveTo(s, 0f); lineTo(size.width, 0f); lineTo(size.width - s, size.height); lineTo(0f, size.height); close() }, ConquestColors.NUMERAL_PLATE)
        }.padding(horizontal = m.u * 7, vertical = m.u),
    ) { CqText(value.toString().padStart(digits, ' '), m, ConquestColors.NUMERAL, shadow = Color.Black, bold = true) }
}

/** HP, link: [now] of [max] in [fill]; [mark] = a line across it (the most a link can reach). */
@Composable
internal fun CqBar(now: Int, max: Int, fill: Color, modifier: Modifier, back: Color = ConquestColors.HP_LOST, mark: Int? = null) {
    Canvas(modifier) {
        val u = gbaPixelPx()
        drawRect(Color(0xFF202020))
        val w = size.width - 2 * u
        val h = size.height - 2 * u
        drawRect(back, Offset(u, u), Size(w, h))
        fun x(v: Int) = w * (if (max <= 0) 0f else v.toFloat() / max).coerceIn(0f, 1f)
        if (now > 0) drawRect(fill, Offset(u, u), Size(x(now).coerceAtLeast(u), h))
        if (mark != null && mark < max) {
            drawRect(Color(0xFF6A6258), Offset(u + x(mark), u), Size(w - x(mark), h))
            drawRect(ConquestColors.GOLD, Offset(u + x(mark), 0f), Size(u, size.height))
        }
    }
}

/** The game's energy mark: up in orange (moving better) to down in blue; 0..4, 2 level. */
@Composable
internal fun CqEnergy(energy: Int, size: Dp, modifier: Modifier = Modifier) {
    val rows = ENERGY[energy.coerceIn(0, 4)]
    val color = ENERGY_COLORS[energy.coerceIn(0, 4)]
    Canvas(modifier.size(size)) {
        val px = (this.size.minDimension / 9f)
        rows.forEachIndexed { y, r -> r.forEachIndexed { x, ch -> if (ch != '.') drawRect(if (ch == '#') color else Color(0xFF4A2810), Offset(x * px, y * px), Size(px + 0.5f, px + 0.5f)) } }
    }
}

private val ENERGY_COLORS = listOf(Color(0xFF3088E8), Color(0xFF58A8E0), Color(0xFFF0C820), Color(0xFFF0A020), Color(0xFFF07018))
private val UP = listOf("....o....", "...o#o...", "..o###o..", ".o#####o.", "ooo###ooo", "..o###o..", "..o###o..", "..o###o..", "..ooooo..")
private val DIAGONAL = listOf("..ooooooo", "..o#####o", "...o####o", "....o###o", "...o####o", "..o###o#o", ".o###o.oo", "o###o....", ".ooo.....")
private val LEVEL = List(9) { y -> CharArray(9) { x -> UP[8 - x][y] }.concatToString() }
private val ENERGY = listOf(UP.reversed(), DIAGONAL.reversed(), LEVEL, DIAGONAL, UP)

/** The game's own way to show a Pokemon's types in a list: a square each in the type's colour. */
@Composable
internal fun CqTypes(types: List<Int>, size: Dp, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(size / 6)) {
        for (t in types) {
            val color = typeColor(t)
            Canvas(Modifier.size(size)) {
                drawRect(Color(0xFF303030)); val u = gbaPixelPx(); drawRect(color, Offset(u, u), Size(this.size.width - 2 * u, this.size.height - 2 * u))
            }
        }
    }
}

internal fun typeColor(t: Int): Color = activeTypeNames[t]?.let { AppColors.typeColors[it] } ?: AppColors.muted

/** One of the cart's pictures; [dim] = greyed, as the game shows a Warrior who has acted. Empty until the cart's been read. */
@Composable
internal fun CqPicture(path: String, modifier: Modifier, dim: Boolean = false, scale: ContentScale = ContentScale.Fit, contentAlignment: Alignment = Alignment.Center) {
    rememberArtGeneration()
    val art = GameArt.get(path)
    if (art == null) Box(modifier) else Image(
        art, null, modifier.then(if (dim) Modifier.alpha(0.75f) else Modifier), contentScale = scale, alignment = contentAlignment, filterQuality = FilterQuality.None,
        colorFilter = if (dim) GREY else null,
    )
}

private val GREY = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

/** A Warrior's face on the game's olive panel: the wide one (64 x 30), or [small] the little one (32 x 20). */
@Composable
internal fun CqFace(sprite: Int, u: Dp, small: Boolean = false, dim: Boolean = false, modifier: Modifier = Modifier) {
    Box(modifier.size(u * (if (small) 32 else 64), u * (if (small) 20 else 30)).background(c.cardLow)) {
        CqPicture(if (small) ConquestArt.smallFace(sprite) else ConquestArt.face(sprite), Modifier.fillMaxSize(), dim)
    }
}

/** A Pokemon's icon ([species]: the game's id), [size] of the game's pixels wide (32 x 20 as drawn). */
@Composable
internal fun CqMon(species: Int, u: Dp, modifier: Modifier = Modifier, dim: Boolean = false, size: Int = 32) {
    CqPicture("${ConquestArt.ICONS}/${species + 1}.png", modifier.size(u * size, u * (size * 5 / 8)), dim)
}

/** A label and its value on one line, the value at the right. */
@Composable
internal fun CqLine(label: String, value: String, m: GbaTextMetrics, color: Color = c.text) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(m.u * 4)) {
        CqText(label, m, c.muted)
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { CqText(value, m, color, fit = value.length <= 14) }
    }
}

/** The thin rule between two things in a card. */
@Composable
internal fun CqRule(m: GbaTextMetrics) {
    val color = c.rule
    Canvas(Modifier.fillMaxWidth().height(m.u * 3)) { val u = gbaPixelPx(); drawRect(color, Offset(0f, u), Size(size.width, u)) }
}

/** A page that scrolls, by touch or the D-pad. */
@Composable
internal fun CqScroll(modifier: Modifier, gap: Dp, content: @Composable ColumnScope.() -> Unit) {
    val scroll = androidx.compose.foundation.rememberScrollState()
    val m = rememberGbaTextMetrics(1f)
    Column(
        modifier.dpadScroll(scroll, RectangleShape, m.lineHeight * 3).verticalScroll(scroll),
        verticalArrangement = Arrangement.spacedBy(gap), content = content,
    )
}
