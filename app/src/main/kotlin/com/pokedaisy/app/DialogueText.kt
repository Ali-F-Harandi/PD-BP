package com.pokedaisy.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import com.pokedaisy.app.companion.TextBoxes
import com.pokedaisy.app.companion.TextColors
import com.pokedaisy.app.companion.TextPair
import com.pokedaisy.app.companion.data.DialogueArrow
import com.pokedaisy.app.companion.data.DialogueFrame
import com.pokedaisy.app.companion.data.DialogueMessage
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * GAME FONT: a page of dialogue in the player's font, at the screen's own resolution, for [EmulatorView]'s renderer to
 * lay over the game's dialogue box ([DialogueFrame]) - the lines, their colours, the letters printed so far and the scroll
 * are the game's, only the letters aren't. A page is drawn into [bitmap] once; printing a letter only uncovers more of it.
 * GL thread only.
 */
internal class DialogueText {
    /** A piece of the view in its pixels, from the top-left. */
    class Piece(val x: Int, val y: Int, val w: Int, val h: Int)

    /** The page, [bitmapW] x [bitmapH], see-through but for its letters. */
    var bitmap: Bitmap? = null
        private set
    /** The page has been drawn again since the last [take]. */
    private var fresh = false

    private var message: DialogueMessage? = null
    private var page = -1
    private var font: Typeface? = null
    private var width = 0
    private var sx = 0f
    private var sy = 0f
    private var colors = IntArray(0)
    /** How far each line shows with n letters printed, in the bitmap's pixels: the nth whole, with its shadow, none of the next. */
    private var ends: List<IntArray> = emptyList()
    /** TEXT COLORS, and how far its message's ink and paper were apart at most: less now, and the screen is fading. */
    private var pair: TextPair? = null
    /** TEXT SHADOWS. */
    private var shaded = true
    private var strongest = 0
    private var strongestOf: DialogueMessage? = null

    /** True once after the page was drawn again: upload [bitmap]. */
    fun take(): Boolean = fresh.also { fresh = false }

    /** The window as far as it shows, rounded outwards, so no edge of the game's letters shows. */
    fun box(f: DialogueFrame, originX: Float, originY: Float, sx: Float, sy: Float): Piece {
        val x0 = floor(originX + f.x * sx).toInt()
        val y0 = floor(originY + f.y * sy).toInt()
        return Piece(x0, y0, ceil(originX + (f.x + f.visible) * sx).toInt() - x0, ceil(originY + (f.y + f.h) * sy).toInt() - y0)
    }

    /** The game's colour [entry] as TEXT COLORS has it, [ours]: on its way to the game's own as the screen fades. */
    private fun faded(f: DialogueFrame, ours: Int, entry: Int): Int {
        val now = TextBoxes.apart(f.palette[f.inkEntry()], f.palette[f.paper])
        return if (now >= strongest) ours else TextColors.mix(f.palette[entry], ours, now / strongest.toFloat())
    }

    private fun DialogueFrame.inkEntry(): Int = message.pages[page].firstNotNullOfOrNull { l -> l.inks.firstOrNull() }?.toInt() ?: 0

    private fun inkOf(f: DialogueFrame, entry: Int) = pair?.let { faded(f, it.letters, entry) } ?: f.palette[entry]

    /** 0 = none: TEXT SHADOWS is off, or a box behind them sets the letters off already. */
    private fun shadowOf(f: DialogueFrame, entry: Int): Int {
        if (!shaded) return 0
        val p = pair ?: return f.palette[entry]
        return if (p.box != null) 0 else faded(f, p.shadow, entry)
    }

    /** What the box is filled with. */
    fun paper(f: DialogueFrame): Int = pair?.box?.let { faded(f, it, f.paper) } ?: f.palette[f.paper]

    /** Draws the page [f] shows unless it's the one drawn last, in [colored]'s colours or the game's; [sx] x [sy] view pixels a game
     * pixel. False with nothing to draw. */
    fun prepare(f: DialogueFrame, typeface: Typeface, colored: TextPair?, shadows: Boolean, sx: Float, sy: Float): Boolean {
        pair = colored
        shaded = shadows
        if (colored != null) {
            if (strongestOf !== f.message) { strongestOf = f.message; strongest = 0 }
            strongest = max(strongest, TextBoxes.apart(f.palette[f.inkEntry()], f.palette[f.paper]))
        }
        val lines = f.message.pages[f.page]
        val w = ceil(f.w * sx).toInt()
        val pitch = f.pitch
        val h = ceil((lines.size * pitch + TAIL) * sy).toInt()
        if (w <= 0 || h <= 0 || w > MAX_SIZE || h > MAX_SIZE) return false
        val used = IntArray(lines.sumOf { it.inks.size } * 2).also { out ->
            var i = 0
            for (l in lines) for (n in l.inks.indices) { out[i++] = inkOf(f, l.inks[n].toInt()); out[i++] = shadowOf(f, l.shadows[n].toInt()) }
        }
        if (bitmap != null && message === f.message && page == f.page && font === typeface && width == w &&
            this.sx == sx && this.sy == sy && colors.contentEquals(used)
        ) return true
        message = f.message
        page = f.page
        font = typeface
        width = w
        this.sx = sx
        this.sy = sy
        colors = used

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
        paint.typeface = typeface
        // Letter by letter: no letter tucked under the one before it, no two joined in one.
        paint.fontFeatureSettings = "'kern' 0, 'liga' 0"
        // Then smaller until the message's longest line fits: every page the same size.
        size(paint, f.letters.capital, f.letters.small, sx, sy)
        // Each line with its shadow, and with the arrow where the game waits after it.
        val room = (f.w - f.textX - INSET - SHADOW) * sx
        fun longest() = f.message.pages.withIndex().maxOf { (p, page) ->
            page.withIndex().maxOf { (n, l) ->
                val waits = page.getOrNull(n + 1)?.scrolled ?: (p < f.message.pages.lastIndex)
                paint.measureText(l.text) + if (waits) (ARROW_GAP + DialogueArrow.W) * sx else 0f
            }
        }
        // A little narrower first, which reads better than smaller. Letters don't shrink evenly, so measured again each time.
        var narrow = 1f
        for (pass in 1..FIT_PASSES) {
            val over = longest() / room
            if (over <= 1f) break
            val squeeze = min(over * 1.002f, narrow / NARROWEST).coerceAtLeast(1f)
            narrow /= squeeze
            paint.textScaleX /= squeeze
            paint.textSize /= max(1f, over * 1.002f / squeeze)
        }

        // On the game's own line, or just above it where a tail and its shadow wouldn't fit under it, in the box or over the
        // next line.
        val under = min(pitch + TAIL, f.h - (f.textY - 1) - pitch) - SHADOW
        val feet = min((1 + f.letters.feet) * sy, under * sy - paint.extent("gjpqy").bottom)

        val bmp = bitmap?.takeIf { it.width == w && it.height == h } ?: run {
            bitmap?.recycle()
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        }
        bmp.eraseColor(0)
        val canvas = Canvas(bmp)
        ends = lines.mapIndexed { row, line ->
            val x = (f.textX + INSET) * sx
            val y = (row * pitch * sy + feet).roundToInt().toFloat()
            fun draw(entries: ByteArray, dx: Float, dy: Float, color: (DialogueFrame, Int) -> Int) {
                var from = 0
                while (from < line.text.length) {
                    var to = from + 1
                    while (to < line.text.length && entries[to] == entries[from]) to++
                    paint.color = color(f, entries[from].toInt())
                    if (paint.color != 0) canvas.drawText(line.text, from, to, x + paint.measureText(line.text, 0, from) + dx, y + dy, paint)
                    from = to
                }
            }
            shadow(sx, sy) { dx, dy -> draw(line.shadows, dx, dy, ::shadowOf) }   // all of it under all the letters
            draw(line.inks, 0f, 0f, ::inkOf)
            reach(line.text, x, paint)
        }
        bitmap = bmp
        fresh = true
        return true
    }

    /** [ends] of one line starting at [x]. */
    private fun reach(text: String, x: Float, paint: Paint): IntArray {
        val bounds = Rect()
        val left = IntArray(text.length + 1) { Int.MAX_VALUE }
        val right = IntArray(text.length)
        for (i in text.indices) {
            val pen = x + paint.measureText(text, 0, i)
            paint.getTextBounds(text, i, i + 1, bounds)
            if (!bounds.isEmpty) { left[i] = floor(pen + bounds.left).toInt(); right[i] = ceil(pen + bounds.right + sx).toInt() }
        }
        // The next letter that has any ink: a space has none.
        for (i in text.length - 1 downTo 0) if (left[i] == Int.MAX_VALUE) left[i] = left[i + 1]
        val out = IntArray(text.length + 1)
        for (n in 1..text.length) out[n] = max(out[n - 1], min(right[n - 1], left[n]))
        return out
    }

    /** Where the bitmap's top goes with the page as far up as [f] has it. */
    fun pageY(f: DialogueFrame, box: Piece): Int = box.y + ((f.textY - 1 + f.scroll - f.top * f.pitch) * sy).roundToInt()

    /** The parts of the page that show: each line's letters printed so far, cut to the box. */
    fun shown(f: DialogueFrame, box: Piece): List<Piece> {
        val top = pageY(f, box)
        return ends.indices.mapNotNull { row ->
            val letters = f.shown[row].coerceAtMost(ends[row].lastIndex)
            // Scrolled away: the ends of its tails would still show.
            if (letters == 0 || row < f.top && f.scroll == 0) return@mapNotNull null
            // A line's tails hang a little into the next one's room.
            val from = if (row == 0) 0 else row * f.pitch + TAIL
            val y0 = max(box.y, top + (from * sy).roundToInt())
            val y1 = min(box.y + box.h, top + (((row + 1) * f.pitch + TAIL) * sy).roundToInt())
            // A finished line whole: a letter that leans past its own width isn't cut.
            val w = if (letters == ends[row].lastIndex) box.w else min(ends[row][letters], box.w)
            if (y1 <= y0) null else Piece(box.x, y0, w, y1 - y0)
        }
    }

    /** The game's own "press a button" arrow after our last letter, at its own height: runs of a row's pixels and their colours. */
    fun arrow(f: DialogueFrame, box: Piece): List<Pair<Piece, Int>> {
        val arrow = f.arrow ?: return emptyList()
        val row = f.shown.indexOfLast { it > 0 }
        if (row < 0) return emptyList()
        val after = ends[row][f.shown[row].coerceAtMost(ends[row].lastIndex)] + ARROW_GAP * sx
        // A level-up's numbers may stand where it would go: left to them.
        val left = box.x + if (f.visible < f.w) after else min(after, box.w - DialogueArrow.W * sx)
        if (left + DialogueArrow.W * sx > box.x + box.w + sx) return emptyList()
        val out = ArrayList<Pair<Piece, Int>>()
        // Its body is what most of it is; the rest is its shadow.
        val body = if (pair == null && shaded) -1 else arrow.pixels.filter { it.toInt() != f.paper }.groupingBy { it.toInt() }.eachCount().maxByOrNull { it.value }?.key
        for (y in 0 until DialogueArrow.H) {
            val y0 = box.y + ((arrow.y + y) * sy).roundToInt()
            val y1 = min(box.y + box.h, box.y + ((arrow.y + y + 1) * sy).roundToInt())
            var x = 0
            while (x < DialogueArrow.W && y1 > y0) {
                val entry = arrow.pixels[y * DialogueArrow.W + x].toInt()
                var to = x + 1
                while (to < DialogueArrow.W && arrow.pixels[y * DialogueArrow.W + to].toInt() == entry) to++
                val color = if (pair == null && shaded) f.palette[entry] else if (entry == body) inkOf(f, entry) else shadowOf(f, entry)
                if (entry != f.paper && color != 0) {
                    val x0 = (left + x * sx).roundToInt()
                    out += Piece(x0, y0, (left + to * sx).roundToInt() - x0, y1 - y0) to color
                }
                x = to
            }
        }
        return out
    }

    companion object {
        // In the game's pixels; a page starts one above its first line's cell.
        private const val TAIL = 1
        private const val INSET = 1f
        private const val NARROWEST = 0.88f
        private const val FIT_PASSES = 4
        private const val SHADOW = 1f
        const val SHADOW_STEPS = 4
        private const val MAX_SIZE = 4096
        private const val ARROW_GAP = 1

        private fun Paint.extent(text: String) = Rect().also { getTextBounds(text, 0, text.length, it) }

        /** [paint]'s letters as tall as the game's, [capital] and [small] ones together: these fonts' small letters are tall for
         * their capitals, so going by the capitals alone looked too big. [sx] x [sy] pixels to one of the game's. */
        fun size(paint: Paint, capital: Int, small: Int, sx: Float, sy: Float) {
            paint.textSize = 100f
            // An added font may have no H or x to go by: an ordinary font's then.
            val drawn = paint.extent("H").height() + paint.extent("x").height()
            paint.textSize = 100f * (capital + small) * sy / (if (drawn < 20) 120 else drawn)
            paint.textScaleX = sx / sy
        }

        /** The game's shadow: each pixel of a letter again to its right, below and between the two - so the letter swept along a
         * game pixel's two sides, in steps a thin stroke leaves no gap between. */
        inline fun shadow(sx: Float, sy: Float, draw: (dx: Float, dy: Float) -> Unit) {
            for (i in 1..SHADOW_STEPS) {
                val t = i / SHADOW_STEPS.toFloat()
                draw(t * sx, 0f)
                draw(0f, t * sy)
                draw(sx, t * sy)
                draw(t * sx, sy)
            }
        }
    }
}
