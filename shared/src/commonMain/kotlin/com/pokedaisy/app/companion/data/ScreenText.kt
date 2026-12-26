package com.pokedaisy.app.companion.data

/**
 * A stretch of the game's own text as it stands on the finished picture (pk_text.c finds it there by the fonts in the ROM): menus,
 * health boxes, lists, popups. Its ink starts at [x] and is [w] wide; its letters' cells start at [y] and their feet stand [feet]
 * under that; it may be drawn as far as [right]. Colours are 0xFFRRGGBB; no shadow: [shadow] 0.
 */
data class ScreenTextRun(
    val x: Int, val y: Int, val w: Int, val right: Int,
    val capital: Int, val small: Int, val feet: Int,
    val ink: Int, val shadow: Int,
    val text: String,
) {
    /** A number, or a count ("81/ 81", "×3"): those stand at the right end of their place. */
    val number: Boolean get() = text.all { it.isDigit() || it in "/ ×%+-" }
}

/** GAME FONT over every text but the line of dialogue [DialogueReader] follows letter by letter. Emu thread. */
class ScreenText(private val scan: (letters: ByteArray, x: Int, y: Int, w: Int, h: Int, out: ByteArray) -> Int) {
    private var raw = ByteArray(MAX * SIZE)
    private var last = ByteArray(MAX * SIZE)
    private var lastCount = 0
    private var lastRuns: List<ScreenTextRun> = emptyList()
    private var letters = ByteArray(256)
    private var lettersOf: Char? = null

    /** The text on the frame just run, but in the box [dialogue] draws itself. The same list while nothing changed. */
    fun read(dialogue: DialogueFrame?): List<ScreenTextRun> {
        if (lettersOf != romLanguage) {
            letters = ByteArray(256) { if (glyph(it) != null) 1 else 0 }
            lettersOf = romLanguage
        }
        val n = if (dialogue == null) scan(letters, 0, 0, 0, 0, raw)
        else scan(letters, dialogue.x, dialogue.y, dialogue.visible, dialogue.h, raw)
        if (n == lastCount && (0 until n * SIZE).all { raw[it] == last[it] }) return lastRuns
        lastRuns = (0 until n).map { run(raw, it * SIZE) }
        lastCount = n
        raw = last.also { last = raw }
        return lastRuns
    }

    private fun run(b: ByteArray, at: Int): ScreenTextRun {
        fun u8(o: Int) = b[at + o].toInt() and 0xFF
        fun s16(o: Int) = (u8(o) or (b[at + o + 1].toInt() shl 8))
        // The frame's pixels are R, G, B from the low byte up.
        fun color(o: Int) = OPAQUE or (u8(o) shl 16) or (u8(o + 1) shl 8) or u8(o + 2)
        val text = buildString { for (i in 0 until u8(11)) append(if (u8(24 + i) == 0) " " else glyph(u8(24 + i)) ?: "") }
        val shadow = color(16)
        return ScreenTextRun(
            s16(0), s16(2), s16(4), s16(6), u8(8), u8(9), u8(10), color(12), if (shadow == color(20)) 0 else shadow, text,
        )
    }

    companion object {
        /** pk_text_run's size, and how many of them a picture has at most. */
        const val SIZE = 72
        private const val MAX = 96
        private const val OPAQUE = 0xFF shl 24
        private const val SIGNS = "!?.,-/:;…·“”‘’×&+%()=¿¡"

        /** What to write for the game's character [code]; null leaves the game's own picture of it ("♂", an arrow). */
        internal fun glyph(code: Int): String? {
            if (code == 0) return null
            return Gen3Text.glyph(code)?.takeIf { s -> s.isNotEmpty() && s.all { it.isLetterOrDigit() || it in SIGNS } }
        }
    }
}
