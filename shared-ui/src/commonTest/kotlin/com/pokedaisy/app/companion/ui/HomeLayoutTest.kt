package com.pokedaisy.app.companion.ui

import com.pokedaisy.app.companion.HomeCard
import com.pokedaisy.app.companion.ui.HomeLayouts.Form
import com.pokedaisy.app.companion.ui.HomeLayouts.Row
import com.pokedaisy.app.companion.ui.HomeLayouts.Shape
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * HOME on every companion size (docs/plans/companion-home.md's table): the tab's room in GBA pixels, the tab bar taken
 * off. Nothing outside the tab, nothing on top of anything, every slot / tile / map big enough, and the shape each gets.
 */
class HomeLayoutTest {
    // [tabH]: the tab's room; HOME's status bar (one small line in a title window, ~30 GBA px with its gap) comes off it.
    private class Screen(val name: String, val w: Float, tabH: Float, val short: Boolean, val shape: Shape, val text: HomeLayouts.Text) {
        val h = tabH - 30f
    }

    // The text's sizes in GBA pixels: the main text 4 screen px a font pixel on a 3-px GBA pixel (21.3), 3 with the
    // window's step down or on a 2-px one (16); the small text always one GBA pixel a font pixel (16).
    private val big = HomeLayouts.Text(line = 21.4f, small = 16f)
    private val stepped = HomeLayouts.Text(line = 16f, small = 16f)
    // FONT SIZE LARGE.
    private val large = HomeLayouts.Text(line = 26.7f, small = 21.4f)

    private val screens = listOf(
        Screen("RG DS", 320f, 206f, true, Shape.COMPACT, stepped),
        Screen("phone upright, default", 360f, 265f, true, Shape.COMPACT, stepped),
        Screen("phone upright, smallest", 360f, 170f, true, Shape.COMPACT, stepped),
        Screen("Retroid Pocket Duo", 427f, 272f, false, Shape.STANDARD, big),
        Screen("AYN Thor", 413f, 312f, false, Shape.STANDARD, big),
        Screen("RP Classic window", 363f, 270f, false, Shape.STANDARD, stepped),
        Screen("RP6 window", 443f, 270f, false, Shape.STANDARD, stepped),
        // About square once the status bar is off: TALL.
        Screen("side panel", 480f, 490f, false, Shape.TALL, big),
        Screen("side panel 4:3", 320f, 430f, false, Shape.TALL, big),
        Screen("phone upright, full", 360f, 480f, false, Shape.TALL, stepped),
        Screen("Thor top screen (SWAP SCREENS)", 640f, 312f, false, Shape.WIDE, big),
    )

    private val all = HomeCard.entries.toList()

    private fun subsets(): List<List<HomeCard>> {
        val out = mutableListOf<List<HomeCard>>()
        for (mask in 0 until (1 shl all.size)) out += all.filterIndexed { i, _ -> mask shr i and 1 == 1 }
        // The player's own order too: small cards first, reversed.
        out += all.reversed()
        return out
    }

    private fun check(s: Screen, cards: List<HomeCard>, shortcuts: Int, t: HomeLayouts.Text, mapPicture: Boolean = true) {
        val l = HomeLayouts.layout(s.w, s.h, s.short, cards, shortcuts, t, mapPicture)
        val what = "${s.name}, ${cards.map { it.id }}, $shortcuts shortcuts"
        assertEquals(s.shape, l.shape, what)
        for (b in l.boxes) {
            assertTrue(b.x >= 0f && b.y >= 0f && b.right <= s.w + 0.01f && b.bottom <= s.h + 0.01f, "$what: $b off the tab")
            assertTrue(b.w > 0f && b.h > 0f, "$what: $b empty")
        }
        l.boxes.forEachIndexed { i, a -> l.boxes.drop(i + 1).forEach { b -> assertTrue(!a.overlaps(b), "$what: $a on $b") } }
        // Each card placed at most once, and placed or dropped.
        assertEquals(cards.filter { !it.big || it == HomeCard.MAP && !mapPicture }.toSet(), (l.cards.map { it.card } + l.dropped).toSet(), what)
        if (!mapPicture) assertEquals(null, l.map, what)
        assertEquals(l.cards.size, l.cards.map { it.card }.toSet().size, what)
        // At least its form's height (two side by side share the taller one's).
        for (p in l.cards) assertTrue(p.box.h >= HomeLayouts.cardHeight(p.card, p.form, t) - 0.01f, "$what: ${p.card} ${p.box.h}")
        l.map?.let { assertTrue(it.w >= HomeLayouts.MAP_MIN_W && it.h >= HomeLayouts.MAP_MIN_H, "$what: map $it too small") }
        // Six rows, each with room for a line and its HP bar, as wide as a name and the numbers need.
        l.party?.let { p ->
            val row = HomeLayouts.rowHeightIn(p)
            val inner = p.w - 2 * HomeLayouts.PARTY_FRAME
            val form = HomeLayouts.rowForm(inner, row, t)
            // (One line of everything is fine a little lower than it likes: the icon reaches over the row, as in SLIM.)
            val need = HomeLayouts.rowHeight(if (form == Row.LINE) Row.SLIM else form, t)
            assertTrue(row >= need - 0.01f, "$what: a $form row $row tall")
            assertTrue(p.w >= HomeLayouts.PARTY_MIN_W, "$what: party ${p.w} wide")
        }
        assertEquals(HomeCard.PARTY in cards, l.party != null, what)
        // EDIT always has its place, at the strip's end, whatever the shortcuts.
        val edit = l.edit!!
        assertEquals(s.w - HomeLayouts.EDGE, edit.right, 0.01f, what)
        assertEquals(s.h, edit.bottom, 0.01f, what)
        if (shortcuts > 0) {
            val strip = l.shortcuts!!
            assertTrue(l.shortcutCount >= minOf(shortcuts, 3), "$what: only ${l.shortcutCount} shortcuts")
            val tile = l.shortcutTileW
            assertEquals(strip.w, l.shortcutCount * tile + (l.shortcutCount - 1) * HomeLayouts.GAP, 0.01f, what)
            assertEquals(edit.x, strip.right + HomeLayouts.GAP, 0.01f, what)
            assertTrue(tile >= if (l.shortcutLabels) HomeLayouts.TILE_MIN_W else HomeLayouts.TILE_MIN_W_ICON, "$what: tiles $tile wide")
        } else assertEquals(null, l.shortcuts, what)
    }

    @Test fun everySizeEveryCardChoice() {
        for (s in screens) for (cards in subsets()) for (n in listOf(0, 3, 8)) check(s, cards, n, s.text)
    }

    @Test fun aGameWithoutAMapPictureGetsItsPlaceAsALine() {
        for (s in screens) for (cards in subsets()) check(s, cards, 8, s.text, mapPicture = false)
    }

    @Test fun fontSizeLargeStillFits() {
        for (s in screens.filter { !it.short }) for (cards in subsets()) check(s, cards, 8, large)
    }

    @Test fun theDefaultsAllShowAndTheFirstThreeShortcutsEverywhere() {
        for (s in screens) {
            val l = HomeLayouts.layout(s.w, s.h, s.short, all, 8, s.text)
            assertEquals(emptyList(), l.dropped, s.name)
            // PC, WILD and FF are the first three.
            assertTrue(l.shortcutCount >= 3, s.name)
        }
    }

    @Test fun theThorsRowsHaveTwoLinesAndTheTrainerCardItsBox() {
        val thor = screens.first { it.name == "AYN Thor" }
        val l = HomeLayouts.layout(thor.w, thor.h, false, all, 8, thor.text)
        assertEquals(listOf(Form.BOX), l.cards.map { it.form })
        assertEquals(Row.TWO, HomeLayouts.rowForm(l.party!!.w - 2 * HomeLayouts.PARTY_FRAME, HomeLayouts.rowHeightIn(l.party!!), thor.text))
        assertEquals(6, l.shortcutCount)
    }

    @Test fun aPlaceNameAloneRunsAcrossTheTopAsOneLine() {
        val thor = screens.first { it.name == "AYN Thor" }
        val l = HomeLayouts.layout(thor.w, thor.h, false, listOf(HomeCard.PARTY, HomeCard.MAP), 8, thor.text, mapPicture = false)
        val place = l.cards.single()
        assertEquals(Form.LINE, place.form)
        assertEquals(thor.w, place.box.w)
        assertEquals(thor.w, l.party!!.w)
    }

    @Test fun withoutSettingsThereIsNoEdit() {
        val l = HomeLayouts.layout(413f, 282f, false, all, 3, big, edit = false)
        assertEquals(null, l.edit)
        assertEquals(413f, l.shortcuts!!.right, 0.01f)
    }
}
