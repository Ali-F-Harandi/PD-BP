package com.pokedaisy.app.companion.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope

/**
 * Where the player stands on an AREA map of a game with no map head the companion knows (its hero is its own): a red
 * arrow of our own, white-rimmed and outlined dark so it shows on any floor, pointing the way they face.
 */
internal object PlayerArrow {
    /** Facing up: # the outline, o the rim, r the fill. */
    private val UP = listOf(
        "......#......",
        ".....#o#.....",
        ".....#o#.....",
        "....#oro#....",
        "....#oro#....",
        "...#orrro#...",
        "...#orrro#...",
        "..#orrrrro#..",
        "..#orrrrro#..",
        ".#orrrorrro#.",
        ".#orro#orro#.",
        ".#ooo#.#ooo#.",
        "..###...###..",
    )

    /** Standing with no direction read: a dot. */
    private val DOT = listOf(
        "...#####...",
        ".##ooooo##.",
        ".#oorrroo#.",
        "#oorrrrroo#",
        "#orrrrrrro#",
        "#orrrrrrro#",
        "#orrrrrrro#",
        "#oorrrrroo#",
        ".#oorrroo#.",
        ".##ooooo##.",
        "...#####...",
    )

    /** The marker for [facing] (the snapshot's, in English). */
    fun rows(facing: String): List<String> = when (facing) {
        "North" -> UP
        "South" -> UP.reversed()
        "West" -> turned(UP)
        "East" -> turned(UP).map { it.reversed() }
        else -> DOT
    }

    /** [rows] with its rows as columns: an arrow up becomes one to the left. */
    private fun turned(rows: List<String>) = rows[0].indices.map { x -> rows.map { it[x] }.joinToString("") }

    fun color(c: Char): Color? = when (c) {
        '#' -> Color(0xFF181818)
        'o' -> Color.White
        'r' -> Color(0xFFE83828)
        else -> null
    }
}

/** [PlayerArrow] centred on (cx, cy), [px] screen pixels one of its pixels. */
internal fun DrawScope.drawPlayerArrow(facing: String, cx: Float, cy: Float, px: Float) {
    val rows = PlayerArrow.rows(facing)
    if (modernView) {
        with(ModernArt) { playerArrow(facing, cx, cy, rows.size * px / 2) }
        return
    }
    val left = (cx - rows[0].length * px / 2).toInt().toFloat()
    val top = (cy - rows.size * px / 2).toInt().toFloat()
    for ((y, row) in rows.withIndex()) {
        var x = 0
        while (x < row.length) {
            val from = x
            while (x < row.length && row[x] == row[from]) x++
            PlayerArrow.color(row[from])?.let { drawRect(it, Offset(left + from * px, top + y * px), Size((x - from) * px, px)) }
        }
    }
}
