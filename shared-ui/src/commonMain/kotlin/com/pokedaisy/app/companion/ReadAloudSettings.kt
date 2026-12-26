package com.pokedaisy.app.companion

import com.pokedaisy.app.companion.data.Speaker
import com.pokedaisy.app.companion.data.SpokenLanguage
import com.pokedaisy.app.companion.i18n.tk

/** SETTINGS > READ ALOUD: a voice for what people in the game say. Behind [FlaggedFeatures.accessibility]. */
enum class ReadAloudMode(val label: String) {
    OFF(tk("OFF")),
    /** A button on the text box starts and stops it. */
    BUTTON(tk("BUTTON")),
    /** From the first box of a game; the button still stops it. */
    ALWAYS(tk("ALWAYS"));

    companion object {
        fun of(name: String?) = entries.firstOrNull { it.name == name } ?: OFF
    }
}

/** Who one of the device's voices is picked for ([Speaker]'s three, or everyone with VOICES on ONE VOICE). */
enum class VoiceRole(val key: String, val label: String) {
    MALE("male", tk("MEN")),
    FEMALE("female", tk("WOMEN")),
    OTHER("other", tk("EVERYTHING ELSE")),
    ONE("one", tk("WHICH VOICE"));

    companion object {
        fun of(speaker: Speaker, byCharacter: Boolean): VoiceRole = if (!byCharacter) ONE else when (speaker) {
            Speaker.MALE -> MALE
            Speaker.FEMALE -> FEMALE
            Speaker.OTHER -> OTHER
        }

        /** The ones in use, in the VOICE page's order. */
        fun used(byCharacter: Boolean): List<VoiceRole> = if (byCharacter) listOf(MALE, FEMALE, OTHER) else listOf(ONE)
    }
}

/**
 * Which of the device's voices says something. Android doesn't tell a man's voice from a woman's, so the ones we know are
 * listed here by name, the best first (Google's American ones, told apart by their measured pitch: 133 to 150 Hz the men's, 205 to 235 the
 * women's; tpc, at 156, is in neither list). Where a device has none of them, its own default speaks for that role.
 */
object VoicePicks {
    private val MEN = listOf("en-us-x-iom-local", "en-us-x-iol-local", "en-us-x-tpd-local")
    private val WOMEN = listOf("en-us-x-iog-local", "en-us-x-iob-local", "en-us-x-sfg-local", "en-us-x-tpf-local")

    /** [role]'s voice among the ones [here]: the player's [chosen] one while the device has it, else ours; null = the default. */
    fun pick(role: VoiceRole, chosen: String?, here: List<String>): String? {
        if (chosen != null && chosen in here) return chosen
        val men = MEN.filter { it in here }
        return when (role) {
            VoiceRole.MALE, VoiceRole.ONE -> men.firstOrNull()
            VoiceRole.FEMALE -> WOMEN.firstOrNull { it in here }
            // Neither of the two people's: a sign isn't one of them.
            VoiceRole.OTHER -> men.getOrNull(1) ?: men.firstOrNull()
        }
    }
}

/** READ ALOUD and its VOICE page as a host has them; [CompanionSettings.voice] and the top-screen Settings. */
interface VoiceSettings {
    enum class State { STOPPED, STARTING, READY,
        /** The device has no voice that speaks the language. */
        NONE }

    var mode: ReadAloudMode
    /** Percent of the voice's own speed ([SPEEDS]). */
    var speed: Int
    /** Percent, apart from GAME VOLUME. */
    var volume: Int
    var byCharacter: Boolean
    /** A battle's messages too, as many as there's time for. */
    var battles: Boolean

    /** The language the player picked; null = the game's own. */
    var pickedLanguage: SpokenLanguage?
    /** The one that's spoken. */
    val language: SpokenLanguage

    fun chosen(role: VoiceRole): String?
    /** Null = ours ([VoicePicks]). */
    fun choose(role: VoiceRole, voice: String?)

    /** The device's voices that work without a connection, in the order the list numbers them; empty until it's [State.READY]. */
    val voices: List<String>
    val state: State

    /** The VOICE page is opened: the voice starts, so its list can be read. */
    fun open()
    /** Says a sample, as [role]. */
    fun tryIt(role: VoiceRole)
    /** TEST VOICE: the sample in each voice that's in use, one after the other; again = quiet. */
    fun test()
    /** Whose voice TEST VOICE is on now; null = it isn't running. */
    val testing: VoiceRole?
    /** The store's page of a voice, or the device's own settings for them where it has one. */
    fun getVoice()

    companion object {
        val SPEEDS = 50..150
    }
}
