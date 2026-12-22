package com.pokedaisy.app.companion.ui

import com.pokedaisy.app.companion.HomeCard
import com.pokedaisy.app.companion.HomeTab
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Where everything on the HOME tab goes (docs/plans/companion-home.md), in GBA pixels of the tab's own room: pure, so
 * `HomeLayoutTest` can check every companion size. The shape follows the room, never a device:
 * - [Shape.COMPACT]: a short companion (the RG DS, a phone upright): the party on the left, the map beside it, small
 *   cards one line each, the shortcuts icons alone.
 * - [Shape.STANDARD]: the Thor, the Duo: the party on the left, the map top right, small cards under it.
 * - [Shape.WIDE]: past [WIDE_ASPECT] (SWAP SCREENS' top screen): the same with more of the width for the map.
 * - [Shape.TALL]: taller than wide, or about square (the side panel, a phone's companion pulled up): the map across the top, the party
 *   under it, the small cards two to a row.
 * The party is always six rows, one Pokémon each (the user's call, 2026-12-17: it was a grid); how much a row tells is its
 * [Row] form. Small cards follow the player's order, each at the biggest form that fits ([Form.BOX], else [Form.LINE]);
 * what doesn't fit this screen is [HomeLayout.dropped] - left out, never cut. Nothing scrolls. The strip along the bottom
 * holds the shortcuts and, at its end, EDIT.
 */
object HomeLayouts {
    enum class Shape { COMPACT, STANDARD, WIDE, TALL }
    enum class Form { BOX, LINE }

    /**
     * What a party row has room for, the most first:
     * - [THREE]: the name, status and level; the HP bar; the held item by name and the HP numbers.
     * - [TWO]: the name, status and level over the HP bar and its numbers, the held item's picture at the end.
     * - [LINE]: all of that on one line (a wide, low row).
     * - [SLIM]: the name and the HP numbers (its status while it has one) over a thin HP bar.
     */
    enum class Row { THREE, TWO, LINE, SLIM }

    data class Box(val x: Float, val y: Float, val w: Float, val h: Float) {
        val right get() = x + w
        val bottom get() = y + h
        fun overlaps(o: Box) = x < o.right && o.x < right && y < o.bottom && o.y < bottom
    }

    data class Placed(val card: HomeCard, val box: Box, val form: Form)

    data class HomeLayout(
        val shape: Shape,
        val party: Box?,
        val map: Box?,
        val cards: List<Placed>,
        val dropped: List<HomeCard>,
        /** The shortcuts' tiles, side by side; null with none. */
        val shortcuts: Box? = null,
        /** How many of them fit, whether their names show, and each tile's width. */
        val shortcutCount: Int = 0,
        val shortcutLabels: Boolean = true,
        val shortcutTileW: Float = 0f,
        /** The EDIT button, at the end of the shortcuts' strip (across all of it with no shortcut); null where there's
         * nothing to edit with (a game without SETTINGS). */
        val edit: Box? = null,
    ) {
        /** Every placed box, for the checks. */
        val boxes: List<Box> get() = listOfNotNull(party, map, shortcuts, edit) + cards.map { it.box }
    }

    /**
     * The text's sizes in GBA pixels (the font follows FONT SIZE, so the layout asks): [line] the main text's line,
     * [small] the secondary text's.
     */
    data class Text(val line: Float, val small: Float)

    /** Room between two things, and round the whole. */
    const val GAP = 4f
    /** Round the whole tab: none, the tab's own padding is the other tabs' (the user's call, 2026-11-29: HOME's own 4
     * on top of it looked too big). */
    const val EDGE = 0f
    /** A window's frame and padding, each side (OptionListWindow's, a little over). */
    const val FRAME = 6f
    /** A small card's own padding inside [FRAME]: its text used to touch the frame (the user, 2026-12-17). */
    const val PAD_X = 4f
    const val PAD_Y = 2f
    /** The party window's frame alone: its rows run out to it, their own padding keeps the text off it. */
    const val PARTY_FRAME = 4f
    /** A party row's padding, left and right. */
    const val ROW_PAD = 6f
    /** Past this width / height the room is WIDE (the Duo's 4:3 companion, ~1.6, stays STANDARD). */
    const val WIDE_ASPECT = 1.7f
    const val WIDE_MIN_W = 520f
    /** Narrower than this it's TALL: about square (the side panel) too, where a column of its own left the map half empty. */
    const val TALL_ASPECT = 1.1f
    /** Under this tall (the tab's room) a companion that isn't short still gets COMPACT. */
    const val COMPACT_MAX_H = 230f
    /** A party icon (the games' 32 x 32 sprite frame, its picture about 24 across). */
    const val ICON = 24f
    /** A row this wide can hold everything on one line ([Row.LINE]). */
    const val LINE_MIN_W = 240f
    /** The narrowest party: an icon, a name and the HP numbers. */
    const val PARTY_MIN_W = 132f
    /** The map's smallest; under it the small cards give way, not the map. */
    const val MAP_MIN_W = 64f
    const val MAP_MIN_H = 56f
    /** Past this the map has nothing more to show (a 240 x 160 region map and its name): TALL's party takes the rest. */
    const val MAP_FULL_H = 200f
    /** A small card's narrowest as a box (two of them side by side need twice this). */
    const val CARD_MIN_W = 96f
    /** A shortcut tile's narrowest, with its name / icon alone. */
    const val TILE_MIN_W = 52f
    const val TILE_MIN_W_ICON = 32f
    /** EDIT's width, with its name / icon alone. */
    const val EDIT_W = 44f
    const val EDIT_W_ICON = 28f
    /** A tile's icon (16 x 16, one GBA pixel each) and its padding above and below. */
    const val TILE_ICON = 16f
    const val TILE_PAD = 6f
    const val TILE_PAD_ICON = 4f
    /** Icons alone are small: six at most, however wide. */
    const val MAX_ICON_TILES = 6

    /** What [Row.TWO] needs over its two lines before it's picked over [Row.LINE]. */
    private const val TWO_AIR = 3f

    /** The lowest a row of [form] may be. */
    fun rowHeight(form: Row, t: Text): Float = when (form) {
        Row.THREE -> 3 * t.small + 8f
        Row.TWO -> 2 * t.small
        Row.LINE -> max(ICON, t.small) + 1f
        Row.SLIM -> t.small + 3f
    }

    /** What a party row [w] x [h] has room for. */
    fun rowForm(w: Float, h: Float, t: Text): Row = when {
        h >= rowHeight(Row.THREE, t) -> Row.THREE
        // (Two lines with no air between them read worse than one, where one fits.)
        h >= rowHeight(Row.TWO, t) + (if (w >= LINE_MIN_W) TWO_AIR else 0f) -> Row.TWO
        w >= LINE_MIN_W -> Row.LINE
        else -> Row.SLIM
    }

    /** One of the party's six rows in its window [box]. */
    fun rowHeightIn(box: Box): Float = (box.h - 2 * PARTY_FRAME) / 6

    /** A MAP among the small cards is one line, whatever there's room for. */
    private fun formOf(card: HomeCard, form: Form) = if (card == HomeCard.MAP) Form.LINE else form

    /** [card]'s height as a [form]. A MAP among the small cards (no map picture for the game) is its name's line. */
    fun cardHeight(card: HomeCard, form: Form, t: Text): Float = when (formOf(card, form)) {
        Form.LINE -> 2 * FRAME + t.small
        Form.BOX -> 2 * (FRAME + PAD_Y) + when (card) {
            // Its heading and the play time, then the badges and the dex.
            HomeCard.TRAINER -> 3 * t.small + 8f
            else -> 0f
        }
    }

    fun shortcutHeight(labels: Boolean, t: Text) = if (labels) 2 * TILE_PAD + TILE_ICON + 1f + t.small else 2 * TILE_PAD_ICON + TILE_ICON

    /**
     * The layout for a tab [w] x [h] GBA pixels big. [short] = the companion is a short one (LocalShortCompanion);
     * [cards] the player's cards that have something to show, in order; [shortcuts] how many shortcuts there are;
     * [edit] = EDIT has a place; [mapPicture] false = the game has no map to draw, so MAP is the place's name, one line among the small cards.
     */
    fun layout(w: Float, h: Float, short: Boolean, cards: List<HomeCard>, shortcuts: Int, t: Text, mapPicture: Boolean = true, edit: Boolean = true): HomeLayout {
        val shape = when {
            short || h < COMPACT_MAX_H -> Shape.COMPACT
            w < h * TALL_ASPECT -> Shape.TALL
            w / h >= WIDE_ASPECT && w >= WIDE_MIN_W -> Shape.WIDE
            else -> Shape.STANDARD
        }
        val labels = shape != Shape.COMPACT
        val party = HomeCard.PARTY in cards
        val map = HomeCard.MAP in cards && mapPicture
        val smalls = cards.filter { !it.big || it == HomeCard.MAP && !mapPicture }
        val hasStrip = edit || shortcuts > 0
        // (No strip: a gap less than nothing, so the cards reach the bottom.)
        val stripH = if (hasStrip) shortcutHeight(labels, t) else -GAP
        // The lowest companion (a phone's smallest): the party the whole height, the strip under the map alone, or six rows
        // wouldn't hold a line of text each.
        val partyW = compactPartyW(w)
        val beside = hasStrip && shape == Shape.COMPACT && party && (h - stripH - GAP - 2 * PARTY_FRAME) / 6 < rowHeight(Row.SLIM, t)
        val stripX = if (beside) partyW + GAP else EDGE
        val strip = Box(stripX, h - EDGE - stripH, w - EDGE - stripX, stripH)
        // EDIT keeps its place at the end; the shortcuts share the rest, however many there are (the user's call, 2026-11-29: a
        // few centred at six's width looked lost).
        val editW = if (!edit) -GAP else if (shortcuts <= 0) strip.w else if (labels) EDIT_W else EDIT_W_ICON
        val tilesW = strip.w - editW - GAP
        val tileMin = if (labels) TILE_MIN_W else TILE_MIN_W_ICON
        val most = if (labels) HomeTab.MAX_SHORTCUTS else MAX_ICON_TILES
        val count = if (shortcuts <= 0) 0 else min(shortcuts, min(most, floor((tilesW + GAP) / (tileMin + GAP)).toInt()).coerceAtLeast(1))
        val tileW = if (count > 0) (tilesW - (count - 1) * GAP) / count else 0f
        // The cards' room: the tab, less its edge and the strip.
        val room = Box(EDGE, EDGE, w - 2 * EDGE, strip.y - GAP - EDGE)
        val l = when (shape) {
            Shape.COMPACT -> compact(room, if (beside) h - 2 * EDGE else room.h, partyW, party, map, smalls, t)
            Shape.STANDARD -> columns(room, 0.5f, party, map, smalls, t)
            Shape.WIDE -> columns(room, 0.42f, party, map, smalls, t)
            Shape.TALL -> tall(room, party, map, smalls, t)
        }
        return l.copy(
            shape = shape, shortcuts = if (count > 0) Box(strip.x, strip.y, tilesW, stripH) else null,
            shortcutCount = count, shortcutLabels = labels, shortcutTileW = tileW,
            edit = if (edit) Box(strip.right - editW, strip.y, editW, stripH) else null,
        )
    }

    private fun result(party: Box?, map: Box?, placed: List<Placed>, smalls: List<HomeCard>) =
        HomeLayout(Shape.STANDARD, party, map, placed, smalls.filter { s -> placed.none { it.card == s } })

    /**
     * Small cards stacked down [col] from its top (or up from its bottom, [fromBottom]), each a BOX while the stack leaves
     * [keep] of the column, else a LINE, else left out. Returns them and the height they took.
     */
    private fun stack(col: Box, smalls: List<HomeCard>, t: Text, keep: Float, fromBottom: Boolean, lineOnly: Boolean = false): Pair<List<Placed>, Float> {
        val out = mutableListOf<Placed>()
        var used = 0f
        for (c in smalls) {
            val form = listOf(Form.BOX, Form.LINE).filter { !lineOnly || it == Form.LINE }.firstOrNull { f ->
                used + cardHeight(c, f, t) + (if (out.isEmpty()) 0f else GAP) <= col.h - keep
            } ?: continue
            val ch = cardHeight(c, form, t)
            val top = if (out.isEmpty()) 0f else GAP
            val y = if (fromBottom) col.bottom - used - top - ch else col.y + used + top
            out += Placed(c, Box(col.x, y, col.w, ch), formOf(c, form))
            used += top + ch
        }
        return out to used
    }

    /** COMPACT's party: a little over half the width, so a row has its name, HP bar and numbers. */
    private fun compactPartyW(w: Float) = floor(w * 0.52f).coerceIn(PARTY_MIN_W, 200f)

    private fun compact(room: Box, partyH: Float, partyW: Float, party: Boolean, map: Boolean, smalls: List<HomeCard>, t: Text): HomeLayout {
        // The party on the left; the rest of the width the map's, the small cards one line each under it.
        val partyBox = if (party) Box(room.x, room.y, if (map || smalls.isNotEmpty() || partyH > room.h) partyW else room.w, partyH) else null
        val right = if (party) Box(room.x + partyW + GAP, room.y, room.w - partyW - GAP, room.h) else room
        val (placed, used) = if (partyBox != null && partyBox.w == room.w) emptyList<Placed>() to 0f
            else stack(right, smalls, t, if (map) MAP_MIN_H + GAP else 0f, fromBottom = map, lineOnly = true)
        val mapBox = if (map) Box(right.x, right.y, right.w, right.h - used - (if (placed.isEmpty()) 0f else GAP)) else null
        return result(partyBox, mapBox, placed, smalls)
    }

    /** Two columns: the party [share] of the width, the map and the small cards under it in the other. */
    private fun columns(room: Box, share: Float, party: Boolean, map: Boolean, smalls: List<HomeCard>, t: Text): HomeLayout {
        val leftW = floor((room.w - GAP) * share)
        val left = Box(room.x, room.y, leftW, room.h)
        val right = Box(room.x + leftW + GAP, room.y, room.w - leftW - GAP, room.h)
        return when {
            party && map -> {
                // The map keeps the top of the right half: at least [MAP_MIN_H] and two fifths of it.
                val keep = max(MAP_MIN_H, room.h * 0.4f) + GAP
                val (placed, used) = stack(right, smalls, t, keep, fromBottom = true)
                result(left, Box(right.x, right.y, right.w, right.h - used - (if (placed.isEmpty()) 0f else GAP)), placed, smalls)
            }
            // The party and one card (a game with no map picture: the place's name): the card across the top, not a column of its own.
            party && smalls.size == 1 -> {
                val (placed, used) = stack(room, smalls, t, 2 * PARTY_FRAME + 6 * rowHeight(Row.SLIM, t) + GAP, fromBottom = false)
                val top = if (placed.isEmpty()) 0f else used + GAP
                result(Box(room.x, room.y + top, room.w, room.h - top), null, placed, smalls)
            }
            party || map -> {
                val (placed, _) = stack(right, smalls, t, 0f, fromBottom = false)
                // Alone, the big card takes the whole width when nothing else is on.
                val big = if (smalls.isEmpty()) room else left
                if (party) result(big, null, placed, smalls) else result(null, big, placed, smalls)
            }
            else -> {
                // Small cards only: two columns of boxes.
                val (a, _) = stack(left, smalls.filterIndexed { i, _ -> i % 2 == 0 }, t, 0f, fromBottom = false)
                val (b, _) = stack(right, smalls.filterIndexed { i, _ -> i % 2 == 1 }, t, 0f, fromBottom = false)
                result(null, null, a + b, smalls)
            }
        }
    }

    private fun tall(room: Box, party: Boolean, map: Boolean, smalls: List<HomeCard>, t: Text): HomeLayout {
        // Six low rows across the whole width, everything on one line; taller ones while there's room to spare.
        val form = if (room.w - 2 * PARTY_FRAME >= LINE_MIN_W) Row.LINE else Row.SLIM
        val partyMin = if (party) 2 * PARTY_FRAME + 6 * rowHeight(form, t) else 0f
        val partyFull = if (party) 2 * PARTY_FRAME + 6 * (rowHeight(Row.TWO, t) + 8f) else 0f
        // Small cards two to a row where two fit, in the player's order, under the party; the map takes what's left on top.
        val pair = room.w >= 2 * CARD_MIN_W + GAP
        val colW = if (pair) floor((room.w - GAP) / 2f) else room.w
        val mapKeep = if (map) max(MAP_MIN_H, room.w * 0.4f) + GAP else 0f
        val below = room.h - partyMin - (if (party) GAP else 0f) - mapKeep
        val cardRows = mutableListOf<Pair<List<HomeCard>, Form>>()
        var used = 0f
        val queue = smalls.toMutableList()
        while (queue.isNotEmpty()) {
            val row = if (pair) queue.take(2) else queue.take(1)
            val top = if (cardRows.isEmpty()) 0f else GAP
            val f = listOf(Form.BOX, Form.LINE).firstOrNull { f -> used + top + row.maxOf { cardHeight(it, f, t) } <= below } ?: break
            cardRows += row to f
            used += top + row.maxOf { cardHeight(it, f, t) }
            repeat(row.size) { queue.removeAt(0) }
        }
        val cardsH = if (used > 0f) used + GAP else 0f
        // What the map can't use goes to the party's rows.
        val spare = room.h - cardsH - partyMin - (if (map) MAP_FULL_H + GAP else 0f)
        val partyH = if (party) (partyMin + spare.coerceAtLeast(0f)).coerceAtMost(partyFull) else 0f
        // With a map: the party and the cards at the bottom, the map over them. Without: everything from the top.
        val cardsTop = if (map) room.bottom - used else room.y + partyH + (if (party) GAP else 0f)
        val placed = mutableListOf<Placed>()
        var y = cardsTop
        cardRows.forEachIndexed { i, (row, f) ->
            if (i > 0) y += GAP
            val rh = row.maxOf { cardHeight(it, f, t) }
            row.forEachIndexed { j, c -> placed += Placed(c, Box(room.x + j * (colW + GAP), y, if (row.size == 1) room.w else colW, rh), formOf(c, f)) }
            y += rh
        }
        val partyBox = if (!party) null
            else if (map) Box(room.x, room.bottom - cardsH - partyH, room.w, partyH)
            else Box(room.x, room.y, room.w, partyH)
        val mapBox = if (map) Box(room.x, room.y, room.w, (partyBox?.y ?: (room.bottom - cardsH)) - (if (partyBox != null || used == 0f) GAP else 0f) - room.y) else null
        return result(partyBox, mapBox, placed, smalls)
    }
}
