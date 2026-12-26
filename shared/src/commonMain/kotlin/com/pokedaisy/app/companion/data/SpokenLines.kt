package com.pokedaisy.app.companion.data

/**
 * READ ALOUD: what a voice says of the dialogue on the screen. The game prints a message a box at a time and waits for a
 * button before the next page or line, so each wait ends one thing to say: [line] gives the piece that has just come up, and
 * [speakers] whose it is. A battle's messages go by on their own, faster than they can be read out: they're here only while
 * [battles] says so, and it's the voice that skips the ones it's too late for.
 */
class SpokenLines(
    private val speakers: Speakers? = null, private val language: () -> SpokenLanguage = { SpokenLanguage.ENGLISH },
    private val battles: () -> Boolean = { false },
) {
    /** Something to say, once: two reads of the same box give the same one. Null [text]: nothing in it a voice can say. */
    class Line(val text: String?, val speaker: Speaker = Speaker.OTHER, val battle: Boolean = false)

    private var message: DialogueMessage? = null
    private var page = -1
    private var top = -1
    private var gone = 0

    /** What's being said now ([DialogueReader]'s frame, after every frame); null once the box has closed. */
    var line: Line? = null
        private set

    /** True when [line] changed. The question a battle asks every turn isn't one. */
    fun read(frame: DialogueFrame?): Boolean {
        if (frame == null || frame.question || frame.battle && !battles()) {
            // The box blinks off for a frame or two between some messages.
            if (line == null || ++gone < CLOSED_FRAMES) return false
            message = null
            line = null
            return true
        }
        gone = 0
        if (message === frame.message && page == frame.page && top == frame.top) return false
        message = frame.message
        page = frame.page
        top = frame.top
        val lines = frame.message.pages[page]
        // The lines from the last scroll to the next one.
        val starts = listOf(0) + lines.indices.filter { lines[it].scrolled }
        val from = starts[top.coerceIn(0, starts.lastIndex)]
        val to = starts.getOrNull(top + 1) ?: lines.size
        val box = lines.subList(from, to).map { it.text.trim() }
        line = Line(
            speakable(box.joinToString(" "), language()),
            if (frame.battle) Speaker.OTHER else speakers?.of(frame.message, box) ?: Speaker.OTHER, frame.battle,
        )
        return true
    }

    companion object {
        private const val CLOSED_FRAMES = 6

        private val CAPITALS = Regex("\\p{Lu}[\\p{Lu}é]+")
        private val SENTENCE = Regex("[^.!?]+")
        /** "Hello, there!" is said in one breath; a voice stops at the comma. */
        private const val ONE_BREATH_WORDS = 3

        /** [text] the way a voice reads it well: the games write names in capitals, which it would spell out. */
        fun speakable(text: String, language: SpokenLanguage = SpokenLanguage.ENGLISH): String? {
            val said = CAPITALS.replace(text) { m -> if (m.value in language.initials) m.value else m.value.take(1) + m.value.drop(1).lowercase() }
                .replace("♂", " ${language.male} ").replace("♀", " ${language.female} ")
                .replace(Regex("(…|\\.{2,})[\\s…]*"), "... ")
                .replace(Regex("\\s+"), " ").trim().removePrefix("... ")
                .replace(SENTENCE) { m -> if (language == SpokenLanguage.ENGLISH && m.value.trim().split(' ').size <= ONE_BREATH_WORDS) m.value.replace(", ", " ") else m.value }
            return said.takeIf { s -> s.any { it.isLetterOrDigit() } }
        }
    }
}
