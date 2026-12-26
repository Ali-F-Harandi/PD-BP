package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.layout
import kotlin.math.roundToInt
import com.pokedaisy.app.companion.data.MonView
import com.pokedaisy.app.companion.data.PMD_TILE_FLOOR
import com.pokedaisy.app.companion.data.PMD_TILE_LIQUID
import com.pokedaisy.app.companion.data.PMD_TILE_REVEALED
import com.pokedaisy.app.companion.data.PMD_TILE_UNSEEN
import com.pokedaisy.app.companion.data.PmdArt
import com.pokedaisy.app.companion.data.PmdJob
import com.pokedaisy.app.companion.data.PmdJobKind
import com.pokedaisy.app.companion.data.PmdReward
import com.pokedaisy.app.companion.data.itemName
import com.pokedaisy.app.companion.data.pmdFloorName
import com.pokedaisy.app.companion.data.speciesName
import com.pokedaisy.app.companion.data.PmdRed
import com.pokedaisy.app.companion.data.PmdState
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.data.pmdMovePp
import com.pokedaisy.app.companion.i18n.tr

/*
 * Mystery Dungeon's own screens (Red Rescue Team first): TEAM (the PARTY tab) and DUNGEON, in the game's look. Every
 * colour and frame is sampled off the game's menus headless (2026-11-25, `pmd_red` captures): its windows are a navy fill
 * in a periwinkle frame, text white with a black shadow, names yellow, moves green, the HP bar green over orange as the
 * floor's top line draws it. The portraits are the game's own faces, rebuilt from the player's cart ([PmdArt]).
 */

/** A Mystery Dungeon game's menu colours, sampled off its own screens. */
class PmdPalette(
    /** The window frame, outside in (GBA / DS pixels). */
    val frame: List<Pair<Color, Int>>,
    val fill: Color,
    /** An idle tab chip: the fill a step darker. */
    val fillIdle: Color,
    /** A picked row (the game underlines it under its arrow; a lighter fill reads the same in the companion's lists). */
    val rowSelected: Color,
    val text: Color,
    val shadow: Color,
    /** A team member's name, and the values the game picks out. */
    val name: Color,
    /** A move's name. */
    val move: Color,
    val muted: Color,
    /** The floor's top line: HP left / lost and the bar's lines; the level's colour. */
    val hp: Color,
    val hpLost: Color,
    val barLine: Color,
    val floorLabel: Color,
    val backdropTop: Color,
    val backdropBottom: Color,
    /** The floor map: seen floor, its edge, water, shown-by-an-orb. */
    val mapFloor: Color,
    val mapEdge: Color,
    val mapLiquid: Color,
    val mapRevealed: Color,
)

/** The running Mystery Dungeon game's colours (Red's, or Sky's). */
object PmdColors {
    /** Red Rescue Team (sampled headless, 2026-11-25): navy windows in a periwinkle frame, the HP bar green over orange. */
    val RED = PmdPalette(
        frame = listOf(Color(0xFFADC6E7) to 1, Color(0xFF6384FF) to 4, Color(0xFF4A21FF) to 1),
        fill = Color(0xFF214A6B), fillIdle = Color(0xFF173650), rowSelected = Color(0xFF2E6590),
        text = Color(0xFFFFFFFF), shadow = Color(0xFF000000), name = Color(0xFFFFFF00), move = Color(0xFF5AFF5A),
        muted = Color(0xFFA5B5CE),
        hp = Color(0xFF5AFF5A), hpLost = Color(0xFFFF845A), barLine = Color(0xFF424242), floorLabel = Color(0xFFA5DE00),
        backdropTop = Color(0xFF0E1E30), backdropBottom = Color(0xFF1B3550),
        mapFloor = Color(0xFF6384FF), mapEdge = Color(0xFFADC6E7), mapLiquid = Color(0xFF3A5FC0), mapRevealed = Color(0xFF41566E),
    )

    /**
     * Explorers of Sky (sampled headless, 2026-11-25, its text palette read from the cart's FONT/text_pal.pal): a dark grey
     * fill (`242424`) in its blue-white frame (`658EFF`, `E7FFFF`, `4555FF`, `2C2CC7` outside in), text white with a black
     * shadow, names yellow, moves green, the HP bar green over orange between white lines. Sky lets the player pick the
     * frame's colours; these are the frame a new game starts with.
     */
    val SKY = PmdPalette(
        frame = listOf(Color(0xFF658EFF) to 1, Color(0xFFE7FFFF) to 2, Color(0xFF4555FF) to 1, Color(0xFF2C2CC7) to 1),
        fill = Color(0xFF242424), fillIdle = Color(0xFF181818), rowSelected = Color(0xFF3C3C48),
        text = Color(0xFFFBFBFB), shadow = Color(0xFF000000), name = Color(0xFFFBFB00), move = Color(0xFF5AFB5A),
        muted = Color(0xFFB4B4C0),
        hp = Color(0xFF2CFF34), hpLost = Color(0xFFFF865D), barLine = Color(0xFFFFFFFF), floorLabel = Color(0xFF00FBFB),
        backdropTop = Color(0xFF0A0A14), backdropBottom = Color(0xFF1C1C2E),
        mapFloor = Color(0xFF4555FF), mapEdge = Color(0xFFE7FFFF), mapLiquid = Color(0xFF2C2CC7), mapRevealed = Color(0xFF3C3C48),
    )

    /**
     * Explorers of Time / Darkness (sampled headless, 2026-11-25, off Time's text box, menus and floor line; Darkness draws
     * the same): Sky's dark grey fill in a softer sky-blue frame (`BEE7FF`, `7DB6FF`, `75A6FF`, `2C2CC7` outside in; the
     * sides draw the middle band wider than the top), the floor's label orange where Sky's is cyan. No frame choice yet.
     */
    val TD = PmdPalette(
        frame = listOf(Color(0xFFBEE7FF) to 1, Color(0xFF7DB6FF) to 1, Color(0xFF75A6FF) to 2, Color(0xFF2C2CC7) to 1),
        fill = Color(0xFF242424), fillIdle = Color(0xFF181818), rowSelected = Color(0xFF3A4152),
        text = Color(0xFFFBFBFB), shadow = Color(0xFF000000), name = Color(0xFFFBFB00), move = Color(0xFF5AFB5A),
        muted = Color(0xFFB4BCCC),
        hp = Color(0xFF2CFF34), hpLost = Color(0xFFFF865D), barLine = Color(0xFFFFFFFF), floorLabel = Color(0xFFFF865D),
        backdropTop = Color(0xFF0A0E18), backdropBottom = Color(0xFF1A2236),
        mapFloor = Color(0xFF75A6FF), mapEdge = Color(0xFFBEE7FF), mapLiquid = Color(0xFF2C2CC7), mapRevealed = Color(0xFF3A4152),
    )

    val current: PmdPalette get() = when (com.pokedaisy.app.companion.data.activeGame) {
        com.pokedaisy.app.companion.data.GameKind.PMD_SKY -> SKY
        com.pokedaisy.app.companion.data.GameKind.PMD_TIME, com.pokedaisy.app.companion.data.GameKind.PMD_DARKNESS -> TD
        else -> RED
    }

    val FRAME get() = current.frame
    val FILL get() = current.fill
    val FILL_IDLE get() = current.fillIdle
    val ROW_SELECTED get() = current.rowSelected
    val TEXT get() = current.text
    val SHADOW get() = current.shadow
    val NAME get() = current.name
    val MOVE get() = current.move
    val MUTED get() = current.muted
    val HP get() = current.hp
    val HP_LOST get() = current.hpLost
    val BAR_LINE get() = current.barLine
    val FLOOR_LABEL get() = current.floorLabel
    val BACKDROP_TOP get() = current.backdropTop
    val BACKDROP_BOTTOM get() = current.backdropBottom
    val MAP_FLOOR get() = current.mapFloor
    val MAP_FLOOR_EDGE get() = current.mapEdge
    val MAP_LIQUID get() = current.mapLiquid
    val MAP_REVEALED get() = current.mapRevealed
    val MAP_STAIRS = Color(0xFFFFFFFF)
    val MAP_LEADER get() = current.name
    val MAP_PARTNER get() = current.move
}

/** A plain backdrop under the windows: the game's own night-blue, top to bottom. */
@Composable
fun PmdBackdrop(modifier: Modifier = Modifier.fillMaxSize()) {
    if (PlainBackdrop(modifier)) return
    Canvas(modifier) { drawRect(Brush.verticalGradient(listOf(PmdColors.BACKDROP_TOP, PmdColors.BACKDROP_BOTTOM))) }
}

/**
 * One of the game's windows: [PmdColors.FRAME] round a navy fill, corners stepped in GBA pixels. Its content sits the same
 * [PMD_WINDOW_PAD] GBA pixels inside the frame on every side, to the letters: a line of text carries room above its
 * capitals and below its baseline, so a window whose content starts (or, [textBottom], ends) with text in [text]'s size has
 * that room taken off ([trimText]).
 */
@Composable
fun PmdWindow(
    modifier: Modifier = Modifier,
    fill: Color = PmdColors.FILL,
    text: GbaTextMetrics? = null,
    textBottom: Boolean = false,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val u = with(density) { gbaPixelPx() }
    val inset = with(density) { ((PmdColors.FRAME.sumOf { it.second } + PMD_WINDOW_PAD) * u).toDp() }
    Box(
        modifier.drawBehind { drawLayeredBox(PmdColors.FRAME.inPx(u), fill, radius = 3 * u) }.padding(inset),
    ) {
        Box(if (text == null) Modifier else Modifier.trimText(text, textBottom)) { content() }
    }
}

/** The room inside a window's frame, in GBA pixels (all four sides). */
private const val PMD_WINDOW_PAD = 5

/**
 * Pulls a block of text up by the room its first line keeps above the capitals (5 font pixels, Pixel Operator's), and with
 * [bottom] in by the room under the last line's baseline (3), so the window's padding reads to the letters.
 */
private fun Modifier.trimText(m: GbaTextMetrics, bottom: Boolean): Modifier = layout { measurable, constraints ->
    val top = (5 * m.fontPixel).roundToInt()
    val below = if (bottom) (3 * m.fontPixel).roundToInt() else 0
    val grown = if (constraints.hasBoundedHeight) constraints.copy(maxHeight = constraints.maxHeight + top + below) else constraints
    val p = measurable.measure(grown)
    layout(p.width, (p.height - top - below).coerceAtLeast(0)) { p.place(0, -top) }
}

/** Text in the game's colours, its black shadow down and right. */
@Composable
private fun PmdText(text: String, m: GbaTextMetrics, color: Color = PmdColors.TEXT, modifier: Modifier = Modifier) =
    GbaText(text, color, PmdColors.SHADOW, m, modifier)

/** A bar like the floor's HP bar: [left] of [max] in [fill], the rest in [lost], in its dark line. */
@Composable
private fun PmdBar(left: Int, max: Int, fill: Color, lost: Color, modifier: Modifier) {
    val u = with(LocalDensity.current) { gbaPixelPx() }
    Canvas(modifier) {
        drawRect(PmdColors.BAR_LINE)
        val inner = Size(size.width - 2 * u, size.height - 2 * u)
        drawRect(lost, Offset(u, u), inner)
        val f = if (max <= 0) 0f else (left.toFloat() / max).coerceIn(0f, 1f)
        // A sliver stays for any HP left, as the game's bar does.
        val w = if (left > 0) (inner.width * f).coerceAtLeast(u) else 0f
        drawRect(fill, Offset(u, u), Size(w, inner.height))
    }
}

/** [species]' face from the player's cart, in a small window of its own; the game's frame alone where it has none. */
@Composable
private fun PmdPortrait(species: Int, size: Dp) {
    rememberArtGeneration()
    // Sky's female forms (600 on) mostly have no face of their own: their species'.
    val face = GameArt.get(PmdArt.portraitPath(species)) ?: species.takeIf { it >= 600 }?.let { GameArt.get(PmdArt.portraitPath(it - 600)) }
    val density = LocalDensity.current
    val u = with(density) { gbaPixelPx() }
    val frame = with(density) { (PmdColors.FRAME.sumOf { it.second } * u).toDp() }
    Box(
        Modifier.size(size + frame * 2).drawBehind { drawLayeredBox(PmdColors.FRAME.inPx(u), PmdColors.FILL, radius = 2 * u) },
        contentAlignment = Alignment.Center,
    ) {
        if (face != null) Image(face, null, Modifier.size(size), contentScale = ContentScale.FillBounds, filterQuality = FilterQuality.None)
    }
}

// ---- TEAM ----

/**
 * The rescue team, one window each like the game's team summary: the face, the name in yellow, the level, HP (the bar as
 * on a floor), belly and IQ, what it holds and its moves in green with their PP. Two to a row; a lone member gets the row.
 */
@Composable
fun PmdTeamScreen(snapshot: SnapshotView, modifier: Modifier = Modifier) {
    val team = snapshot.party
    val pmd = snapshot.pmd
    // No margin of its own: the tab area's is the one the tab bar and the other tabs (ITEMS) line up with.
    BoxWithConstraints(modifier.fillMaxSize()) {
        val rows = team.chunked(2)
        val gap = 8.dp
        val rowHeight = (maxHeight - gap * (rows.size - 1).coerceAtLeast(0)) / rows.size.coerceAtLeast(1)
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            rows.forEachIndexed { r, pair ->
                Row(Modifier.fillMaxWidth().height(rowHeight), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    pair.forEachIndexed { c, mon ->
                        val i = r * 2 + c
                        PmdMemberWindow(
                            mon, belly = pmd?.bellies?.getOrNull(i), iq = pmd?.iq?.getOrNull(i), inDungeon = pmd?.inDungeon == true,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PmdMemberWindow(mon: MonView, belly: Pair<Int, Int>?, iq: Int?, inDungeon: Boolean, modifier: Modifier) {
    val m = rememberGbaTextMetrics()
    val small = rememberGbaTextMetrics(1f)
    PmdWindow(modifier) {
        // Scrolls where the screen is short (the RG DS's companion): the moves stay reachable, by touch or the D-pad.
        val scroll = androidx.compose.foundation.rememberScrollState()
        Column(
            Modifier.fillMaxWidth().dpadScroll(scroll, androidx.compose.ui.graphics.RectangleShape, small.lineHeight * 3).verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // The face against the window's top, as the game's portraits sit (centred, it hung lower than the sides' room).
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PmdPortrait(mon.species, m.u * PmdArt.PORTRAIT_SIZE)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    // Name, species, level: the same three lines for everyone, so the windows line up.
                    PmdText(mon.shownName, m, PmdColors.NAME)
                    PmdText(mon.name, small)
                    PmdText("${tr("Lv")} ${mon.level}", small, PmdColors.FLOOR_LABEL)
                }
            }
            PmdStatLine(tr("HP"), "${mon.hp}/${mon.maxHp}", small)
            PmdBar(mon.hp, mon.maxHp, PmdColors.HP, PmdColors.HP_LOST, Modifier.fillMaxWidth().height(m.u * 4))
            belly?.let { (now, max) -> PmdStatLine(tr("BELLY"), "$now/$max", small) }
            iq?.let { PmdStatLine(tr("IQ"), "$it", small) }
            PmdStatLine(tr("HELD ITEM"), mon.heldItem ?: tr("NONE"), small)
            Spacer(Modifier.height(2.dp))
            for (mv in mon.moves) {
                // PP as the game's move list prints it (22/22). Out of a dungeon the game keeps none: they're full on the way in.
                val full = pmdMovePp(mv.id)
                val left = if (inDungeon) mv.pp else full
                Row(Modifier.fillMaxWidth()) {
                    PmdText(mv.name, small, PmdColors.MOVE, Modifier.weight(1f))
                    PmdText(if (full > 0) "$left/$full" else "$left", small)
                }
            }
        }
    }
}

@Composable
private fun PmdStatLine(label: String, value: String, m: GbaTextMetrics) {
    Row(Modifier.fillMaxWidth()) {
        PmdText(label, m, modifier = Modifier.weight(1f))
        PmdText(value, m)
    }
}

// ---- DUNGEON ----

/**
 * Where the team is: the floor's banner ("Tiny Woods B2F"), the floor as the team has seen it (only what the game's own
 * map would show: walked tiles, the stairs once seen, the team), and the game's menu window - HP and belly for each
 * member, money and play time. Out of a dungeon, the team's own window (name, rank points, money, savings).
 */
@Composable
fun PmdDungeonScreen(snapshot: SnapshotView, modifier: Modifier = Modifier) {
    val pmd = snapshot.pmd ?: return
    val m = rememberGbaTextMetrics()
    val small = rememberGbaTextMetrics(1f)
    Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PmdWindow(Modifier.fillMaxWidth(), text = m, textBottom = true) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                PmdText(snapshot.location.mapSecName?.takeIf { pmd.inDungeon } ?: pmd.teamName.ifEmpty { tr("RESCUE TEAM") }, m)
            }
        }
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PmdWindow(Modifier.weight(1.4f).fillMaxHeight()) {
                if (pmd.inDungeon && pmd.map != null) PmdFloorMap(pmd, Modifier.fillMaxSize())
                else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    PmdText(tr("Not in a dungeon"), m, PmdColors.NAME)
                    Spacer(Modifier.height(6.dp))
                    GbaText(tr("The floor map shows here in a dungeon."), PmdColors.TEXT, PmdColors.SHADOW, small, maxLines = 3)
                }
            }
            PmdWindow(Modifier.weight(1f).fillMaxHeight(), text = small) {
                val scroll = androidx.compose.foundation.rememberScrollState()
                Column(
                    Modifier.fillMaxWidth().dpadScroll(scroll, androidx.compose.ui.graphics.RectangleShape, small.lineHeight * 3).verticalScroll(scroll),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (pmd.inDungeon) {
                        snapshot.party.forEachIndexed { i, mon ->
                            Row(Modifier.fillMaxWidth()) {
                                PmdText(mon.shownName, small, PmdColors.NAME, Modifier.weight(1f))
                                PmdText("${mon.hp}/${mon.maxHp}", small)
                            }
                            PmdBar(mon.hp, mon.maxHp, PmdColors.HP, PmdColors.HP_LOST, Modifier.fillMaxWidth().height(m.u * 3))
                            pmd.bellies.getOrNull(i)?.let { (now, max) -> PmdStatLine(tr("BELLY"), "$now/$max", small) }
                        }
                        Spacer(Modifier.height(4.dp))
                    } else {
                        pmd.rankPoints?.let { PmdStatLine(tr("RANK POINTS"), "$it", small) }
                        PmdStatLine(tr("SAVINGS"), "${pmd.savings}", small)
                    }
                    PmdStatLine(tr("MONEY"), "${snapshot.money ?: 0}", small)
                    PmdStatLine(tr("PLAY TIME"), playTime(snapshot.frameCounter), small)
                    if (pmd.inDungeon && snapshot.items.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        PmdText(tr("ITEMS"), small, PmdColors.MUTED)
                        for (item in snapshot.items.take(6)) PmdText(item.name, small)
                    }
                }
            }
        }
    }
}

/** Play time as the game's menu prints it (0:03:53). */
private fun playTime(frames: Long): String {
    val s = frames / 60
    fun two(n: Long) = n.toString().padStart(2, '0')
    return "${s / 3600}:${two(s / 60 % 60)}:${two(s % 60)}"
}

/**
 * The floor the team has seen, fitted to the window: only the part that's been seen (its bounding box, padded), each tile a
 * square; the stairs (once a seen tile), the leader in yellow and the partners in green, like the game's own map dots.
 */
@Composable
private fun PmdFloorMap(pmd: PmdState, modifier: Modifier) {
    val map = pmd.map ?: return
    val w = PmdRed.MAP_W
    val h = PmdRed.MAP_H
    val bounds = remember(map) {
        var x0 = w; var y0 = h; var x1 = -1; var y1 = -1
        for (y in 0 until h) for (x in 0 until w) if (map[y * w + x] != PMD_TILE_UNSEEN) {
            if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y
        }
        if (x1 < 0) null else intArrayOf((x0 - 2).coerceAtLeast(0), (y0 - 2).coerceAtLeast(0), (x1 + 2).coerceAtMost(w - 1), (y1 + 2).coerceAtMost(h - 1))
    }
    val small = rememberGbaTextMetrics(1f)
    if (bounds == null) {
        Box(modifier, contentAlignment = Alignment.Center) { GbaText(tr("Walk the floor to fill in its map."), PmdColors.TEXT, PmdColors.SHADOW, small, maxLines = 3) }
        return
    }
    Canvas(modifier) {
        val cols = bounds[2] - bounds[0] + 1
        val rows = bounds[3] - bounds[1] + 1
        val cell = minOf(size.width / cols, size.height / rows).toInt().toFloat().coerceAtLeast(1f)
        val ox = ((size.width - cell * cols) / 2).toInt().toFloat()
        val oy = ((size.height - cell * rows) / 2).toInt().toFloat()
        fun at(x: Int, y: Int) = Offset(ox + (x - bounds[0]) * cell, oy + (y - bounds[1]) * cell)
        fun seen(x: Int, y: Int) = x in 0 until w && y in 0 until h && map[y * w + x].let { it == PMD_TILE_FLOOR || it == PMD_TILE_LIQUID }
        val edge = (cell / 6f).coerceAtLeast(1f)
        for (y in bounds[1]..bounds[3]) for (x in bounds[0]..bounds[2]) {
            val t = map[y * w + x]
            if (t == PMD_TILE_UNSEEN) continue
            val c = when (t) {
                PMD_TILE_FLOOR -> PmdColors.MAP_FLOOR
                PMD_TILE_LIQUID -> PmdColors.MAP_LIQUID
                PMD_TILE_REVEALED -> PmdColors.MAP_REVEALED
                else -> continue
            }
            val p = at(x, y)
            drawRect(c, p, Size(cell, cell))
            // The rooms' outline, like the game's map: a light line where seen floor meets what isn't.
            if (t != PMD_TILE_REVEALED) {
                if (!seen(x, y - 1)) drawRect(PmdColors.MAP_FLOOR_EDGE, p, Size(cell, edge))
                if (!seen(x, y + 1)) drawRect(PmdColors.MAP_FLOOR_EDGE, Offset(p.x, p.y + cell - edge), Size(cell, edge))
                if (!seen(x - 1, y)) drawRect(PmdColors.MAP_FLOOR_EDGE, p, Size(edge, cell))
                if (!seen(x + 1, y)) drawRect(PmdColors.MAP_FLOOR_EDGE, Offset(p.x + cell - edge, p.y), Size(edge, cell))
            }
        }
        pmd.stairs?.let { (sx, sy) ->
            if (sx in 0 until w && sy in 0 until h && map[sy * w + sx] != PMD_TILE_UNSEEN) {
                val p = at(sx, sy)
                // The stairs: three steps, as a small staircase in white.
                val s = cell / 4f
                for (k in 0 until 3) drawRect(PmdColors.MAP_STAIRS, Offset(p.x + s * (k + 0.5f), p.y + s * (2.5f - k)), Size(s, s * (k + 1)))
            }
        }
        // Partners first, so the leader's dot is on top where they stand together.
        pmd.team.sortedBy { it == pmd.leader }.forEach { spot ->
            val (tx, ty) = spot
            if (tx !in bounds[0]..bounds[2] || ty !in bounds[1]..bounds[3]) return@forEach
            val p = at(tx, ty)
            val color = if (spot == pmd.leader) PmdColors.MAP_LEADER else PmdColors.MAP_PARTNER
            drawRect(PmdColors.SHADOW, Offset(p.x + cell * 0.2f, p.y + cell * 0.2f), Size(cell * 0.7f, cell * 0.7f))
            drawRect(color, Offset(p.x + cell * 0.15f, p.y + cell * 0.15f), Size(cell * 0.6f, cell * 0.6f))
        }
    }
}

// ---- JOBS ----

/**
 * The rescue team's jobs, as the game lists them: the Job List (taken, up to eight) and then what's posted on the board,
 * each with the client, what the job asks, where (dungeon and floor) and the reward in the game's words (Money + ??: its
 * item stays the game's surprise). One window, scrolled where it runs long.
 */
@Composable
fun PmdJobsScreen(snapshot: SnapshotView, modifier: Modifier = Modifier) {
    val pmd = snapshot.pmd ?: return
    val m = rememberGbaTextMetrics()
    val small = rememberGbaTextMetrics(1f)
    PmdWindow(modifier.fillMaxSize(), text = small) {
        val scroll = androidx.compose.foundation.rememberScrollState()
        Column(
            Modifier.fillMaxWidth().dpadScroll(scroll, androidx.compose.ui.graphics.RectangleShape, small.lineHeight * 3).verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            PmdJobsTitle(tr("JOB LIST"), tr("No jobs taken").takeIf { pmd.jobs.isEmpty() }, small)
            pmd.jobs.forEach { PmdJobRow(it, m, small) }
            Spacer(Modifier.height(8.dp))
            PmdJobsTitle(tr("BULLETIN BOARD"), tr("Nothing posted").takeIf { pmd.board.isEmpty() }, small)
            pmd.board.forEach { PmdJobRow(it, m, small) }
            // The Explorers games' second board (Red has none).
            pmd.outlaws?.let { outlaws ->
                Spacer(Modifier.height(8.dp))
                PmdJobsTitle(tr("OUTLAW BOARD"), tr("Nothing posted").takeIf { outlaws.isEmpty() }, small)
                outlaws.forEach { PmdJobRow(it, m, small) }
            }
        }
    }
}

/** A section's title, with what it says when it has nothing ([empty]) beside it rather than on a line of its own. */
@Composable
private fun PmdJobsTitle(title: String, empty: String?, small: GbaTextMetrics) {
    Row(Modifier.fillMaxWidth()) {
        PmdText(title, small, PmdColors.FLOOR_LABEL, Modifier.weight(1f))
        empty?.let { PmdText(it, small, PmdColors.MUTED) }
    }
}

/**
 * One job in two lines under a line in the frame's colour: the client (yellow) and where, then what it asks (green) and
 * the reward. No face: Red has them for few clients (73 species), and two lines let a whole board show at once.
 */
@Composable
private fun PmdJobRow(job: PmdJob, m: GbaTextMetrics, small: GbaTextMetrics) {
    val u = with(LocalDensity.current) { gbaPixelPx() }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Canvas(Modifier.fillMaxWidth().height(m.u * 2)) {
            drawRect(PmdColors.FRAME.getOrNull(1)?.first ?: PmdColors.TEXT, Offset(0f, size.height - u), Size(size.width, u))
        }
        Row(Modifier.fillMaxWidth()) {
            PmdText(speciesName(job.client), small, PmdColors.NAME, Modifier.weight(1f))
            PmdText(pmdFloorName(job.dungeonId, job.floor) ?: "?", small)
        }
        Row(Modifier.fillMaxWidth()) {
            PmdText(pmdJobAsks(job), small, PmdColors.MOVE, Modifier.weight(1f))
            PmdText(pmdRewardText(job), small)
        }
    }
}

/** What [job] asks, in a few words: whom to rescue, whom to take where, which item. */
private fun pmdJobAsks(job: PmdJob): String = when (job.kind) {
    PmdJobKind.RESCUE_CLIENT -> tr("Rescue {0}", speciesName(job.client))
    PmdJobKind.RESCUE_TARGET -> tr("Rescue {0}", speciesName(job.target))
    PmdJobKind.ESCORT -> tr("Escort to {0}", speciesName(job.target))
    PmdJobKind.FIND_ITEM -> tr("Find {0}", itemName(job.item))
    PmdJobKind.DELIVER_ITEM -> tr("Deliver {0}", itemName(job.item))
    PmdJobKind.SPECIAL -> tr("Special job")
    PmdJobKind.EXPLORE -> tr("Explore with {0}", speciesName(job.client))
    PmdJobKind.SEARCH -> tr("Find {0}", speciesName(job.target))
    PmdJobKind.OUTLAW -> tr("Arrest {0}", speciesName(job.target))
    PmdJobKind.OUTLAW_ITEM -> tr("Get {0} back", itemName(job.item))
    PmdJobKind.CHALLENGE -> tr("Challenge letter")
    PmdJobKind.TREASURE -> tr("Treasure memo")
}

/** The reward as the game's list says it: Money, Money + ??, the item, the item + ??, a friend area. */
private fun pmdRewardText(job: PmdJob): String = when (job.reward) {
    PmdReward.MONEY -> tr("Money")
    PmdReward.MONEY_EXTRA -> tr("Money") + " + ??"
    PmdReward.ITEM -> itemName(job.rewardItem)
    PmdReward.ITEM_EXTRA -> itemName(job.rewardItem) + " + ??"
    PmdReward.FRIEND_AREA -> tr("Friend area")
    PmdReward.OTHER -> "??"
}
