package com.pokedaisy.app.companion.data

import okio.Path

/**
 * The line a character is saying, read from the running game as it's printed (GAME FONT draws it in another font over
 * the game's own box: DialogueOverlay).
 *
 * The FireRed and Emerald engines expand a message - names filled in - into a buffer before its first letter is drawn
 * (gStringVar4 on the field, gDisplayedStringBattle in a battle), then print it with the text printer of window 0, the
 * dialogue box: `sTextPrinters[0].currentChar` walks the buffer, its state says what it waits for. [DialogueReader] turns
 * that into a [DialogueFrame] after every frame. A battle's "What will ... do?" is window 1's, printed whole by the
 * engine's other printer (sTempTextPrinter) and shown by scrolling the background down to it.
 *
 * Whatever it can't read (a button icon, a layout code, a glyph it doesn't know, letters put in the box some other way)
 * gives null, and the game's own letters stay.
 */
class DialogueAddresses(val printers: Long, val windows: Long, val text: Long, val battleText: Long, val letters: DialogueLetters = DialogueLetters.FIRERED) {
    companion object {
        /**
         * DeactivateAllTextPrinters as agbcc built it, whole, down to the literal it loads sTextPrinters from. Retail
         * FireRed, LeafGreen and Emerald in every Western language have it byte for byte, and so do the hacks on their code.
         */
        private val SIGNATURE = intArrayOf(
            0x00, 0xB5, 0x05, 0x49, 0x00, 0x22, 0x05, 0x4B, 0xC8, 0x18, 0xC2, 0x76, 0x24, 0x38, 0x88, 0x42,
            0xFB, 0xDA, 0x01, 0xBC, 0x00, 0x47, 0x00, 0x00,
        )
        private const val SEARCH = 0x10000

        /** sTextPrinters, gWindows, gStringVar4 and gDisplayedStringBattle of the engines that keep retail's RAM, told apart by the first. */
        private val KNOWN = listOf(
            DialogueAddresses(0x02020034, 0x020204B4, 0x02021D18, 0x0202298C, DialogueLetters.FIRERED),
            DialogueAddresses(0x020201B0, 0x02020004, 0x02021FC4, 0x02022E2C, DialogueLetters.EMERALD),
        )

        fun find(rom: Path): DialogueAddresses? = runCatching {
            withRomFile(rom) { f -> find(LittleEndianBytes(f.readUpTo(0, SEARCH))) }
        }.getOrNull()

        /** The addresses for [rom] (its first 64 KB); null where the code isn't there once, or uses other RAM. */
        fun find(rom: LittleEndianReader): DialogueAddresses? {
            var at = -1
            var o = 0
            val end = minOf(rom.limit(), SEARCH) - SIGNATURE.size - 4
            while (o <= end) {
                if (SIGNATURE.indices.all { (rom.get(o + it).toInt() and 0xFF) == SIGNATURE[it] }) {
                    if (at >= 0) return null
                    at = o
                }
                o += 2
            }
            if (at < 0) return null
            val printers = (0 until 4).fold(0L) { v, i -> v or ((rom.get(at + SIGNATURE.size + i).toLong() and 0xFF) shl (8 * i)) }
            return KNOWN.firstOrNull { it.printers == printers }
        }
    }
}

/** The size of the game's own letters, in its pixels: an H, an x, how far under their cell's top their feet stand, and the
 * cell's height. */
class DialogueLetters(val capital: Int, val small: Int, val feet: Int, val height: Int) {
    companion object {
        val FIRERED = DialogueLetters(capital = 8, small = 5, feet = 11, height = 14)
        val EMERALD = DialogueLetters(capital = 9, small = 6, feet = 12, height = 16)
    }
}

/** The game's "press a button" arrow as it's drawn now, [y] down the box: palette entries, [W] a row. */
class DialogueArrow(val y: Int, val pixels: ByteArray) {
    companion object {
        const val W = 10
        const val H = 16
    }
}

/** A line of a message as the game breaks it: [text], each letter's palette entry in [inks] and its shadow's in [shadows], and where each letter's byte
 * ends in the message ([ends]), which is where the printer stands once it has drawn it; [scrolled] = the
 * game waits, then scrolls up, before it. */
class DialogueLine(val text: String, val inks: ByteArray, val shadows: ByteArray, internal val start: Int, internal val ends: IntArray, val scrolled: Boolean) {
    /** How many letters are drawn with the printer at [pos]. */
    internal fun shown(pos: Int): Int = ends.count { it <= pos }
}

/** A whole message: its pages (the box is wiped between two), each a list of lines. [ink]: the palette entry its first letter is
 * printed in, before any colour code of its own (FireRed's says who is talking: [Speakers]); -1 = not known. */
class DialogueMessage(val pages: List<List<DialogueLine>>, val ink: Int = -1) {
    val lines: List<DialogueLine> get() = pages.flatten()

    companion object {
        private const val END = 0xFF
        private const val NEWLINE = 0xFE
        private const val NEW_PAGE = 0xFB
        private const val SCROLL = 0xFA
        private const val CONTROL = 0xFC

        // EXT_CTRL_CODE_*: the ones that change what the letters after them look like, or nothing on the screen.
        private const val COLOR = 0x01
        private const val SHADOW = 0x03
        private const val COLORS = 0x04
        private val HARMLESS = setOf(0x05, 0x06, 0x07, 0x08, 0x09, 0x0A, 0x0B, 0x10, 0x14, 0x16, 0x17, 0x18)

        /** [bytes] up to its 0xFF, starting in [ink] over [shadow]; null when something in it isn't a plain line of text. [at]: how
         * far the printer is: past a colour code, [ink] is that code's and no longer the message's own. */
        fun parse(bytes: ByteArray, ink: Int, shadow: Int, at: Int = 0): DialogueMessage? {
            var own = ink
            val pages = ArrayList<List<DialogueLine>>()
            var page = ArrayList<DialogueLine>()
            val text = StringBuilder()
            val inks = ArrayList<Byte>()
            val shadows = ArrayList<Byte>()
            val ends = ArrayList<Int>()
            var color = ink
            var under = shadow
            var start = 0
            var scrolled = false
            fun endLine() {
                page += DialogueLine(text.toString(), inks.toByteArray(), shadows.toByteArray(), start, ends.toIntArray(), scrolled)
                text.clear(); inks.clear(); shadows.clear(); ends.clear()
            }
            var i = 0
            while (i < bytes.size) {
                val c = bytes[i].toInt() and 0xFF
                i++
                when (c) {
                    END -> {
                        endLine()
                        pages += page
                        return DialogueMessage(pages, own)
                    }
                    NEWLINE, SCROLL, NEW_PAGE -> {
                        endLine()
                        if (c == NEW_PAGE) { pages += page; page = ArrayList() }
                        start = i
                        scrolled = c == SCROLL
                    }
                    CONTROL -> {
                        val code = bytes.getOrNull(i)?.toInt()?.and(0xFF) ?: return null
                        val args = Gen3Text.controlArgs(code) ?: return null
                        if (i + 1 + args > bytes.size) return null
                        if ((code == COLOR || code == COLORS) && i < at) own = -1
                        when (code) {
                            COLOR -> color = bytes[i + 1].toInt() and 0x0F
                            SHADOW -> under = bytes[i + 1].toInt() and 0x0F
                            COLORS -> {   // the letters', what's behind them, their shadow's
                                color = bytes[i + 1].toInt() and 0x0F
                                under = bytes[i + 3].toInt() and 0x0F
                            }
                            !in HARMLESS -> return null
                        }
                        i += 1 + args
                    }
                    else -> {
                        val glyph = Gen3Text.glyph(c) ?: return null
                        for (ch in glyph) { text.append(ch); inks += color.toByte(); shadows += under.toByte(); ends += i }
                    }
                }
            }
            return null   // no end: not a message
        }
    }
}

/**
 * The dialogue box as it stands on the screen: its window at [x], [y], [w] x [h] in the game's own pixels, its 16 colours
 * ([palette], 0xFFRRGGBB), [paper] the one behind the letters, and what's printed of [message].
 */
class DialogueFrame(
    val x: Int, val y: Int, val w: Int, val h: Int,
    val palette: IntArray, val paper: Int,
    val message: DialogueMessage, val page: Int,
    /** The line at the top of the box: 1 once the page has scrolled a line up. */
    val top: Int,
    /** While it scrolls, how many pixels the lines still have to go up; else 0. */
    val scroll: Int,
    /** Letters drawn of each of the page's lines. */
    val shown: IntArray,
    /** While the printer waits for a button, the game's down arrow. */
    val arrow: DialogueArrow?,
    val letters: DialogueLetters,
    /** Where the first letter's cell starts in the window, and from one line to the next. */
    val textX: Int, val textY: Int, val pitch: Int,
    /** How much of [w] shows: a battle's level-up numbers stand over the rest. */
    val visible: Int = w,
    /** A battle's message. */
    val battle: Boolean = false,
    /** A battle's "What will ... do?", which stands there until the player picks. */
    val question: Boolean = false,
)

/** Reads [DialogueFrame]s; one per game, called after every frame on the thread that runs it. [menuHidden] is the scroll of
 * the battle menu HIDE BATTLE MENU left off this frame, 0 none: the moves' then shows the question too. */
class DialogueReader(private val at: DialogueAddresses, mem: MemoryReader, menuHidden: () -> Int = { 0 }) {
    private val messages = DialogueBox(at, mem, window = 0, at.printers, listOf(at.text to FIELD_TEXT, at.battleText to BATTLE_TEXT), scrolled = 0) { false }
    private val prompt = DialogueBox(at, mem, window = 1, at.printers - DialogueBox.PRINTER_SIZE, listOf(at.battleText to BATTLE_TEXT), scrolled = 160) { it == MOVES && menuHidden() == MOVES }

    /** The game's letters, FireRed's or Emerald's: which engine it is. */
    val letters: DialogueLetters get() = at.letters

    /** Nothing kept: a state was loaded, the game restarted. */
    fun reset() {
        messages.reset()
        prompt.reset()
    }

    fun read(): DialogueFrame? {
        // Both every frame: each watches its printer move.
        val question = prompt.read()
        return messages.read() ?: question
    }

    private companion object {
        const val FIELD_TEXT = 1000
        const val BATTLE_TEXT = 300
        const val MOVES = 320
    }
}

/**
 * One text window: gWindows' entry [window], the text printer at [printerAt] and the [buffers] (address to size) its messages
 * come from. It's on the screen while its background is scrolled down by [scrolled]. Window 0 has a printer of its own; any
 * other one's text is printed whole, by the printer every window shares, so it's read when that has just finished here.
 * [alsoAt]: another scroll at which the app itself draws the window, in the same place.
 */
private class DialogueBox(
    private val at: DialogueAddresses, private val mem: MemoryReader, private val window: Int, private val printerAt: Long,
    private val buffers: List<Pair<Long, Int>>, private val scrolled: Int, private val alsoAt: (Int) -> Boolean,
) {
    private val shared = window != 0
    private val printer = ByteArray(PRINTER_SIZE)
    private val last = ByteArray(PRINTER_SIZE)
    private var seen = false
    private val entry = ByteArray(WINDOW_SIZE)
    private val cell = ByteArray(2)
    private val offsets = ByteArray(4)
    private val tile = ByteArray(32)
    private val texts = buffers.map { ByteArray(it.second) }
    private val colors = ByteArray(32)

    private var message: DialogueMessage? = null
    private var source: ByteArray? = null
    private var fromBattle = false
    /** How far into its buffer the printer was. */
    private var reached = 0
    /** The printer as it printed [message]: the shared one goes on to other windows. */
    private val own = ByteArray(PRINTER_SIZE)
    private var arrow: DialogueArrow? = null
    /** Frames since the printer finished, and what the box's tiles were once its last letter had reached the screen. */
    private var idle = 0
    private var tiles = ByteArray(0)
    private var settled: ByteArray? = null

    private fun u8(b: ByteArray, o: Int) = b[o].toInt() and 0xFF
    private fun u16(b: ByteArray, o: Int) = u8(b, o) or (u8(b, o + 1) shl 8)
    private fun u32(b: ByteArray, o: Int) = (u16(b, o).toLong()) or (u16(b, o + 2).toLong() shl 16)
    private fun io(reg: Int): Int = if (mem.readInto(IO + reg, cell)) u16(cell, 0) else -1

    fun reset() {
        seen = false
        forget()
    }

    private fun forget() {
        message = null
        source = null
        reached = 0
        settled = null
        arrow = null
        idle = 0
    }

    fun read(): DialogueFrame? {
        if (!mem.readInto(printerAt, printer)) return null
        val active = !shared && u8(printer, ACTIVE) != 0
        // A text printed whole between two reads (INSTANT TEXT, a battle's question): the printer moved without ever being
        // seen at work.
        val atOnce = seen && !active && (shared || u8(last, ACTIVE) == 0) && !printer.contentEquals(last)
        printer.copyInto(last)
        seen = true
        val here = u8(printer, WINDOW_ID) == window
        val from = buffers.indexOfFirst { (addr, size) -> u32(printer, 0) - addr in 0..size }
        if (!here || from < 0) {
            // Another text (a menu's) in window 0, or none yet; the shared printer is only busy elsewhere.
            if (!shared) { forget(); return null }
        } else {
            if (active) {
                idle = 0
                settled = null
                load(from)
            } else if (atOnce) {
                forget()
                load(from)
                if (source?.size != (u32(printer, 0) - buffers[from].first).toInt()) message = null
            }
            printer.copyInto(own)
        }
        val message = message ?: return null
        if (!mem.readInto(at.windows + window * WINDOW_SIZE, entry)) return null
        val bg = u8(entry, 0)
        val left = u8(entry, 1)
        val topRow = u8(entry, 2)
        val cols = u8(entry, 3)
        val rows = u8(entry, 4)
        val pal = u8(entry, 5) and 0x0F
        val baseBlock = u16(entry, 6)
        val screenRow = topRow - scrolled / 8
        if (bg > 3 || cols < (if (shared) 8 else MIN_COLS) || rows != ROWS || left + cols > 30 || screenRow < 0 || screenRow + rows > 20) {
            forget()
            return null
        }
        // The box is up while the background's map holds its window, at the window's place: from its first frame to its last.
        val display = io(0)
        if (display < 0 || display and 0x80 != 0 || display and (0x100 shl bg) == 0) return hidden(active)
        val control = io(8 + bg * 2)
        if (control < 0 || !mem.readInto(IO + 0x10 + bg * 4, offsets) || u16(offsets, 0) and 0x1FF != 0 ) return hidden(active)
        val down = u16(offsets, 2) and 0x1FF
        if (down != scrolled && !alsoAt(down)) return hidden(active)
        if (mapCell(control, left, topRow) != (baseBlock and 0x3FF or (pal shl 12)) ||
            mapCell(control, left + cols - 1, topRow + rows - 1) != (baseBlock + cols * rows - 1 and 0x3FF or (pal shl 12))
        ) return hidden(active)
        val tilesAt = VRAM + (control shr 2 and 3) * 0x4000 + baseBlock * 32
        if (!active && !sameLetters(tilesAt, cols * rows * 32)) { forget(); return null }
        if (!mem.readInto(PALETTE + pal * 32, colors)) return null
        val visible = uncovered(display, bg, control, left, screenRow, cols, rows) * 8
        if (visible == 0) return null

        val state = if (active) u8(own, STATE) else 0
        val waiting = state == STATE_CLEAR || state == STATE_SCROLL_START
        val pos = (u32(own, 0) - buffers.first { (addr, size) -> u32(own, 0) - addr in 0..size }.first).toInt()
        // At a page's end the printer is past the break already, the page still up until the button's pressed; the same at a scroll.
        var before = if (waiting) pos - 1 else pos
        // A message that ends in a page break: there's no next page, and the last one stays on the screen, arrow and all. The
        // printer still runs for a frame after the press, on its way to the end.
        val end = message.pages.last().first()
        val over = !waiting && message.pages.size > 1 && message.pages.last().size == 1 && end.text.isEmpty() && pos >= end.start
        if (waiting) arrow = arrow(tilesAt, cols, rows) else if (active && !over) arrow = null
        if (over) before = end.start - 1
        val page = message.pages.indexOfLast { it.first().start <= before }.coerceAtLeast(0)
        val lines = message.pages[page]
        return DialogueFrame(
            left * 8, screenRow * 8, cols * 8, rows * 8,
            IntArray(16) { rgb(u16(colors, it * 2)) }, u8(own, BG_COLOR) and 0x0F,
            message, page,
            top = lines.count { it.scrolled && it.start <= before },
            scroll = if (state == STATE_SCROLL) u8(own, SCROLL_LEFT).coerceAtMost(16) else 0,
            shown = IntArray(lines.size) { lines[it].shown(pos) },
            arrow = if (waiting || over) arrow else null,
            letters = at.letters,
            textX = u8(own, TEXT_X).coerceAtMost(16), textY = u8(own, TEXT_Y).coerceAtMost(8),
            pitch = at.letters.height + u8(own, LINE_SPACING).coerceAtMost(4),
            visible = visible, battle = fromBattle, question = shared,
        )
    }

    /** The map entry at [col], [row] of the background [control] (BGxCNT) describes. */
    private fun mapCell(control: Int, col: Int, row: Int): Int {
        val size = control shr 14 and 3
        val c = if (size and 1 != 0) col and 63 else col and 31
        val r = if (size and 2 != 0) row and 63 else row and 31
        val block = (control shr 8 and 31) + (if (c > 31) 1 else 0) + (if (r > 31) (if (size == 3) 2 else 1) else 0)
        if (!mem.readInto(VRAM + block * 0x800 + (r % 32 * 32 + c % 32) * 2, cell)) return -1
        return u16(cell, 0)
    }

    /** The window's columns, from its left, that no background in front of its own stands over. */
    private fun uncovered(display: Int, bg: Int, control: Int, left: Int, top: Int, cols: Int, rows: Int): Int {
        var free = cols
        if (display and 7 != 0) return free
        for (b in 0..3) {
            if (b == bg || display and (0x100 shl b) == 0) continue
            val other = io(8 + b * 2)
            if (other < 0 || (other and 3) * 4 + b > (control and 3) * 4 + bg) continue
            if (!mem.readInto(IO + 0x10 + b * 4, offsets)) continue
            val dx = u16(offsets, 0) and 0x1FF
            val dy = u16(offsets, 2) and 0x1FF
            for (r in top until top + rows) for (c in 0 until free) {
                if (mapCell(other, ((left + c) * 8 + dx) / 8, (r * 8 + dy) / 8) and 0x3FF != 0) { free = c; break }
            }
        }
        return free
    }

    /** The arrow from the window's [tiles]: the game draws it where its next letter would go. */
    private fun arrow(tiles: Long, cols: Int, rows: Int): DialogueArrow {
        val x0 = u8(own, CURRENT_X)
        val y0 = u8(own, CURRENT_Y)
        val paper = (u8(own, BG_COLOR) and 0x0F).toByte()
        val pixels = ByteArray(DialogueArrow.W * DialogueArrow.H) { paper }
        var loaded = -1
        for (y in 0 until DialogueArrow.H) for (x in 0 until DialogueArrow.W) {
            val px = x0 + x
            val py = y0 + y
            if (px >= cols * 8 || py >= rows * 8) continue
            val n = (py / 8) * cols + px / 8
            if (n != loaded) {
                if (!mem.readInto(tiles + n * 32, tile)) return DialogueArrow(y0, pixels)
                loaded = n
            }
            val b = u8(tile, (py % 8) * 4 + (px % 8) / 2)
            pixels[y * DialogueArrow.W + x] = (if (px % 2 == 0) b and 0x0F else b shr 4).toByte()
        }
        return DialogueArrow(y0, pixels)
    }

    /** Not on the screen: window 0's is kept only while it's still printing (the box is put up a few frames after the text
     * starts), a question until the next one (it's printed before the background scrolls to it). */
    private fun hidden(active: Boolean): DialogueFrame? {
        if (!active && !shared) forget()
        return null
    }

    private fun load(from: Int) {
        val buffer = texts[from]
        if (!mem.readInto(buffers[from].first, buffer)) { forget(); return }
        val end = buffer.indexOf(0xFF.toByte())
        if (end < 0) { forget(); return }
        val old = source
        val at = (u32(printer, 0) - buffers[from].first).toInt()
        val again = at < reached
        reached = at
        // The same words printed anew are another message: someone else may be saying them.
        if (!again && old != null && old.size == end + 1 && old.indices.all { old[it] == buffer[it] }) return
        val bytes = buffer.copyOf(end + 1)
        source = bytes
        fromBattle = from == 1 || shared
        message = DialogueMessage.parse(bytes, u8(printer, FG_COLOR) shr 4, u8(printer, BG_COLOR) shr 4, at)
    }

    /**
     * The printer has finished and the box is still up: are its letters the ones it printed? A text put in the box at once
     * goes round the printer, so the tiles are compared with what they were when the last letter had reached them.
     */
    private fun sameLetters(addr: Long, size: Int): Boolean {
        if (tiles.size != size) tiles = ByteArray(size)
        if (!mem.readInto(addr, tiles)) return false
        if (idle < SETTLE_FRAMES) { idle++; return true }
        val kept = settled ?: run { settled = tiles.copyOf(); return true }
        return kept.contentEquals(tiles)
    }

    private fun rgb(c: Int): Int {
        fun up(v: Int) = (v and 31).let { it shl 3 or (it shr 2) }
        return (0xFF shl 24) or (up(c) shl 16) or (up(c shr 5) shl 8) or up(c shr 10)
    }

    companion object {
        const val IO = 0x04000000L
        const val PALETTE = 0x05000000L
        const val VRAM = 0x06000000L
        const val WINDOW_SIZE = 12
        const val ROWS = 4
        const val MIN_COLS = 24
        const val SETTLE_FRAMES = 4

        // struct TextPrinter
        const val PRINTER_SIZE = 0x24
        const val WINDOW_ID = 0x04
        const val TEXT_X = 0x06
        const val TEXT_Y = 0x07
        const val CURRENT_X = 0x08
        const val CURRENT_Y = 0x09
        const val LINE_SPACING = 0x0B
        const val FG_COLOR = 0x0C           // high half
        const val BG_COLOR = 0x0D           // low half; the shadow's the high one
        const val ACTIVE = 0x1B
        const val STATE = 0x1C
        const val SCROLL_LEFT = 0x1F
        const val STATE_CLEAR = 2
        const val STATE_SCROLL_START = 3
        const val STATE_SCROLL = 4
    }
}
