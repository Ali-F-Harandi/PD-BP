package com.pokedaisy.app.companion

import com.pokedaisy.app.companion.data.ScreenTextRun
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** The letters and the solid box behind them, 0xFFRRGGBB; [box] null = none, the game's own background. */
data class TextPair(val letters: Int, val box: Int?) {
    /** Under the letters with no box: what sets them off from a background they're close to. */
    val shadow: Int get() = if (TextColors.luminance(letters) > 0.2) BLACK else WHITE

    /** WCAG's contrast, 1 to 21; null with no box, where the game's background decides. */
    val contrast: Double? get() = box?.let { TextColors.contrast(letters, it) }
    val hardToRead: Boolean get() = contrast.let { it != null && it < READABLE }

    companion object {
        const val READABLE = 4.5
        internal const val BLACK = 0xFF000000.toInt()
        internal const val WHITE = 0xFFFFFFFF.toInt()
    }
}

/**
 * SETTINGS > TEXT COLORS: the colours GAME FONT's letters are drawn in, and the box behind them; [GAME] = the game's own, [MINE] =
 * MY COLORS ([com.pokedaisy.app.Prefs.myTextColors]). They need our letters: a pick with GAME'S OWN font turns SMOOTH BOLD on
 * ([com.pokedaisy.app.Prefs.textColors]). Behind [FlaggedFeatures.accessibility].
 */
enum class TextColors(val id: String, val label: String, val pair: TextPair?) {
    GAME("game", "GAME'S OWN", null),
    WHITE_ON_BLACK("white_black", "WHITE ON BLACK", TextPair(TextPair.WHITE, TextPair.BLACK)),
    YELLOW_ON_BLACK("yellow_black", "YELLOW ON BLACK", TextPair(0xFFFFE640.toInt(), TextPair.BLACK)),
    BLACK_ON_WHITE("black_white", "BLACK ON WHITE", TextPair(TextPair.BLACK, TextPair.WHITE)),
    MINE("mine", "MY COLORS", null);

    companion object {
        /** Softer than black on white, which some readers find tiring. */
        const val CREAM = 0xFFFFF4D6.toInt()
        const val DARK_BLUE = 0xFF14264A.toInt()

        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: GAME

        fun luminance(argb: Int): Double {
            fun part(v: Int): Double = (v and 255).div(255.0).let { if (it <= 0.04045) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
            return 0.2126 * part(argb shr 16) + 0.7152 * part(argb shr 8) + 0.0722 * part(argb)
        }

        fun contrast(a: Int, b: Int): Double {
            val x = luminance(a)
            val y = luminance(b)
            return (max(x, y) + 0.05) / (min(x, y) + 0.05)
        }

        /** [a] with [t] (0 to 1) of [b] in it. */
        fun mix(a: Int, b: Int, t: Float): Int {
            fun part(shift: Int): Int {
                val from = a shr shift and 255
                return (from + ((b shr shift and 255) - from) * t + 0.5f).toInt().coerceIn(0, 255) shl shift
            }
            return TextPair.BLACK or part(16) or part(8) or part(0)
        }
    }
}

/** A box behind some of the picture's text, in the game's pixels; [strength] 0 to 1 while its screen fades. */
data class TextBox(val x: Int, val y: Int, val right: Int, val bottom: Int, val strength: Float)

/**
 * TEXT COLORS over the picture's own text ([ScreenTextRun]): the boxes, and how far a screen has faded. The game fades a text's ink
 * and its shadow alike, so the difference left between the two is how much of the screen is left.
 */
class TextBoxes {
    private var strongest = HashMap<String, Int>()

    /** For each of [runs], how much of its screen is there: 1 = all. */
    fun strengths(runs: List<ScreenTextRun>): FloatArray {
        val seen = HashMap<String, Int>()
        val out = FloatArray(runs.size) { i ->
            val run = runs[i]
            if (run.shadow == 0) {
                // A text drawn with none, or one whose shadow has faded into the rest.
                val had = strongest[run.text] ?: return@FloatArray 1f
                seen[run.text] = had
                return@FloatArray 0f
            }
            val now = apart(run.ink, run.shadow)
            val most = maxOf(now, strongest[run.text] ?: 0, FAINTEST)
            seen[run.text] = maxOf(seen[run.text] ?: 0, most)
            now / most.toFloat()
        }
        strongest = seen
        return out
    }

    companion object {
        /** Ink and shadow are at least this far apart on a screen that isn't faded. */
        private const val FAINTEST = 56
        /** Words this near on a line share a box, and lines this near one under the other, from the same edge, touch. */
        private const val GAP = 7
        private const val PITCH = 5

        /** The furthest any of red, green and blue are apart. */
        fun apart(a: Int, b: Int): Int = intArrayOf(16, 8, 0).maxOf { abs((a shr it and 255) - (b shr it and 255)) }

        fun of(runs: List<ScreenTextRun>, strengths: FloatArray): List<TextBox> {
            val boxes = runs.indices.map { i ->
                val r = runs[i]
                // A ♀ stands right after a name, an HP bar right under a number: as wide on the right as on the left only with room for it.
                TextBox(r.x - 2, r.y + r.feet - r.capital - 2, r.x + r.w + (r.right - r.x - r.w).coerceIn(1, 2), r.y + r.feet + if (r.text.any { it in "gjpqy,;ç" }) 3 else 2, strengths[i])
            }.sortedWith(compareBy({ it.y }, { it.x })).toMutableList()
            // Along a line first.
            var i = 0
            while (i < boxes.size) {
                val a = boxes[i]
                val j = boxes.indices.firstOrNull { it != i && abs(boxes[it].y - a.y) <= 2 && boxes[it].x >= a.x && boxes[it].x - a.right <= GAP && boxes[it].strength == a.strength }
                if (j == null) { i++; continue }
                val b = boxes[j]
                boxes[i] = TextBox(a.x, min(a.y, b.y), max(a.right, b.right), max(a.bottom, b.bottom), a.strength)
                boxes.removeAt(j)
                if (j < i) i--
            }
            // Then down a list: a line's box reaches the next one's, so no strips of the game's background are left between.
            for (k in boxes.indices) {
                val a = boxes[k]
                val under = boxes.filter { it.y >= a.bottom && it.y - a.bottom <= PITCH && abs(it.x - a.x) <= 4 }.minOfOrNull { it.y }
                if (under != null) boxes[k] = a.copy(bottom = under)
            }
            return boxes
        }
    }
}
