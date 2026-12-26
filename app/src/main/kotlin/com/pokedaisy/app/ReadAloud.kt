package com.pokedaisy.app

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pokedaisy.app.companion.ReadAloudMode
import com.pokedaisy.app.companion.VoiceRole
import com.pokedaisy.app.companion.data.DialogueFrame
import com.pokedaisy.app.companion.data.Speakers
import com.pokedaisy.app.companion.data.SpokenLines

/**
 * READ ALOUD: [voice] says what people in the game say, a box at a time, from the moment the box opens. [onDialogue] takes
 * every frame's dialogue on the emu thread; the rest runs on the UI thread. [fast]: fast-forward is on, and it keeps quiet.
 * [onNoVoice]: this device hasn't got one. A battle doesn't wait for the voice ([battles]: it's read at all): a sentence is
 * always finished, then the newest message is said and the ones between are skipped. [onLongTalk]: a conversation has got to its
 * [LONG_TALK]th box (the emu thread).
 */
internal class ReadAloud(
    private val voice: DeviceVoice, private val byCharacter: () -> Boolean, private val fast: () -> Boolean, private val battles: () -> Boolean,
    private val onLongTalk: () -> Unit = {}, private val onNoVoice: () -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private var lines = SpokenLines()
    @Volatile private var fresh = false
    private var boxes = 0
    @Volatile private var speakers: Speakers? = null

    /** The dialogue box's right and top edge in the game's pixels while one is up, for the button. */
    var box by mutableStateOf<Pair<Int, Int>?>(null)
        private set
    var on by mutableStateOf(false)
        private set
    var speaking by mutableStateOf(false)
        private set
    var mode by mutableStateOf(ReadAloudMode.OFF)
        private set

    /** The button is up with the box: its setting, or a hotkey switched the voice on without it. */
    val button: Boolean get() = mode != ReadAloudMode.OFF || on

    private var current: SpokenLines.Line? = null
    private var last: SpokenLines.Line? = null
    /** A battle's newest message, said once the one before it is over. */
    private var next: SpokenLines.Line? = null
    /** What's being said is a battle's. */
    private var inBattle = false
    /** Switched on with no voice to do it: once there is one ([back]). */
    private var wanted = false

    /** A game starts, its people known by [who]; [mode] as the settings have it. */
    fun game(who: Speakers?, mode: ReadAloudMode) {
        speakers = who
        fresh = true
        main.post {
            last = null
            // The same game back from a pause: the voice stays as the player left it.
            if (this.mode != mode) set(mode)
        }
    }

    /** SETTINGS > READ ALOUD, now or from the last time. ALWAYS starts the voice at once, so the first box isn't late. */
    fun set(mode: ReadAloudMode) {
        this.mode = mode
        turn(mode == ReadAloudMode.ALWAYS)
    }

    /** After every frame, on the emu thread. */
    fun onDialogue(frame: DialogueFrame?) {
        if (fresh) { fresh = false; lines = SpokenLines(speakers, { voice.language }, battles) }
        if (!lines.read(frame)) return
        val line = lines.line
        if (line == null) boxes = 0 else if (!line.battle && ++boxes == LONG_TALK) onLongTalk()
        val place = frame?.let { it.x + it.w to it.y }
        main.post {
            current = line
            if (line?.text != null) last = line
            // The button is a conversation's: a battle's box has its own things on it.
            box = if (line == null || line.battle) null else place ?: box
            if (on) when {
                fast() -> hush()
                line == null -> if (!inBattle) hush()
                line.battle && inBattle && voice.busy -> next = line
                else -> say(line)
            }
        }
    }

    /** The button, the hotkey, the QUICK MENU's tile. */
    fun toggle() = turn(!on)

    private fun turn(to: Boolean) {
        if (on == to) return
        on = to
        wanted = to
        if (!to) hush() else withVoice { if (on) current?.let(::say) }
    }

    /** The game's screen is back, maybe from the store with a voice, or from the top screen's Settings with another [mode]. */
    fun back(mode: ReadAloudMode) {
        if (this.mode != mode) set(mode)
        if (wanted && !on) voice.again { there -> if (there) turn(true) }
    }

    /** SAY AGAIN: the box that's up, or the last one that was; false = nothing has been said yet. */
    fun again(): Boolean {
        val line = current?.takeIf { it.text != null } ?: last ?: return false
        withVoice { say(line) }
        return true
    }

    private fun withVoice(then: () -> Unit) = voice.start { there ->
        if (there) then() else { on = false; onNoVoice() }
    }

    /** [line] from its start; whatever was being said stops, as the player has gone on. */
    private fun say(line: SpokenLines.Line) {
        val text = line.text ?: return hush()
        next = null
        voice.speak(text, VoiceRole.of(line.speaker, byCharacter())) {
            quiet()
            next?.let { if (on && !fast()) say(it) else next = null }
        }
        inBattle = line.battle
        // Not when it couldn't be said, over already.
        if (voice.busy) {
            speaking = true
            GameVolume.duck(true)
        }
    }

    private fun hush() {
        next = null
        inBattle = false
        voice.stop()
        quiet()
    }

    private fun quiet() {
        speaking = false
        GameVolume.duck(false)
    }

    /** The game is left or another one starts. */
    fun stop() {
        current = null
        box = null
        fresh = true
        hush()
    }

    fun release() {
        on = false
        hush()
        voice.release()
    }

    private companion object {
        const val LONG_TALK = 4
    }
}
