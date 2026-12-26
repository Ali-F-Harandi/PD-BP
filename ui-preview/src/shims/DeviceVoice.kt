package com.pokedaisy.app

import android.content.Context
import com.pokedaisy.app.companion.ReadAloudMode
import com.pokedaisy.app.companion.VoiceRole
import com.pokedaisy.app.companion.VoiceSettings
import com.pokedaisy.app.companion.data.SpokenLanguage

/** The app's DeviceVoice without a voice: SETTINGS > VOICE as a device with three of them shows it, silent. */
internal class DeviceVoice(context: Context, private val prefs: () -> Prefs) : VoiceSettings {
    override var mode: ReadAloudMode
        get() = prefs().readAloud
        set(v) { prefs().readAloud = v }
    override var speed = 100
    override var volume = 100
    override var byCharacter = true
    override var battles = true
    override var pickedLanguage: SpokenLanguage? = null
    override val language get() = pickedLanguage ?: SpokenLanguage.ENGLISH
    override fun chosen(role: VoiceRole): String? = null
    override fun choose(role: VoiceRole, voice: String?) = Unit
    override val voices = listOf("one", "two", "three")
    override val state = VoiceSettings.State.READY
    override fun open() = Unit
    override fun tryIt(role: VoiceRole) = Unit
    override fun test() = Unit
    override val testing: VoiceRole? = null
    override fun getVoice() = Unit
    fun again() = Unit
    fun stop() = Unit
    fun release() = Unit
}
