package com.pokedaisy.app

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pokedaisy.app.companion.ReadAloudMode
import com.pokedaisy.app.companion.VoicePicks
import com.pokedaisy.app.companion.VoiceRole
import com.pokedaisy.app.companion.VoiceSettings
import com.pokedaisy.app.companion.data.Speaker
import com.pokedaisy.app.companion.data.SpokenLanguage
import java.util.Locale

/**
 * The device's own voices (Android's TextToSpeech), as SETTINGS > VOICE has them: what READ ALOUD speaks with, and the page's
 * samples. Offline voices only, so nothing said leaves the device. Everything here runs on the UI thread. It starts when
 * it's first needed, never before; [release] lets the engine go.
 */
internal class DeviceVoice(private val context: Context, private val prefs: () -> Prefs, private val onMode: (ReadAloudMode) -> Unit = {}) : VoiceSettings {
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var count = 0
    private var ended: (() -> Unit)? = null
    private val waiting = ArrayList<(Boolean) -> Unit>()
    /** The voice the engine has on, "" its default for the language, null not known. */
    private var worn: String? = null

    /** The running game's language, for AUTO; English without a game. */
    private var gameLanguage = SpokenLanguage.ENGLISH
    /** Read on the emu thread too. English until the first [tune]: the settings can't be read while the activity is being made. */
    @Volatile override var language: SpokenLanguage = SpokenLanguage.ENGLISH
        private set

    /** The game's language, or the player's pick changed: the engine starts afresh in it when it's next needed. */
    fun tune(game: SpokenLanguage = gameLanguage) {
        gameLanguage = game
        val now = prefs().voiceLanguage ?: game
        if (now == language) return
        language = now
        if (state == VoiceSettings.State.READY || state == VoiceSettings.State.NONE) release()
        voices = emptyList()
    }

    override var state by mutableStateOf(VoiceSettings.State.STOPPED)
        private set
    override var voices by mutableStateOf(emptyList<String>())
        private set

    /** Starts the engine if it isn't up; [then] hears whether there's a voice. */
    fun start(then: (Boolean) -> Unit = {}) {
        when (state) {
            VoiceSettings.State.READY -> { then(true); return }
            VoiceSettings.State.STARTING -> { waiting += then; return }
            else -> Unit
        }
        waiting += then
        state = VoiceSettings.State.STARTING
        tts = TextToSpeech(context.applicationContext) { status -> main.post { started(status) } }
    }

    private fun started(status: Int) {
        val t = tts ?: return
        val locale = Locale(language.tag, language.country)
        val answer = if (status == TextToSpeech.SUCCESS) runCatching { t.setLanguage(locale) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED) else TextToSpeech.ERROR
        val there = answer >= TextToSpeech.LANG_AVAILABLE
        worn = if (there) "" else null
        if (there) {
            voices = runCatching {
                // "en-US-language" is another name for the engine's default one.
                t.voices.filter { it.locale.language == locale.language && !it.name.endsWith("-language") && !it.isNetworkConnectionRequired && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features }
                    .sortedWith(compareBy({ it.locale != locale }, { it.name })).map { it.name }
            }.getOrDefault(emptyList())
            t.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String) = Unit
                override fun onDone(id: String) = done(id)
                @Deprecated("Deprecated in Java") override fun onError(id: String) = done(id)
            })
            Log.i(TAG, "${voices.size} voices of ${t.defaultEngine}: ${voices.joinToString()}")
        } else {
            Log.w(TAG, "no voice: status=$status language=${language.tag}: $answer")
            runCatching { t.shutdown() }
            tts = null
        }
        state = if (there) VoiceSettings.State.READY else VoiceSettings.State.NONE
        val then = waiting.toList()
        waiting.clear()
        then.forEach { it(there) }
    }

    private fun done(id: String) {
        main.post { if (id == count.toString()) finish() }
    }

    private fun finish() {
        val then = ended
        ended = null
        then?.invoke()
    }

    /** Says [text] as [role] does, instead of whatever was being said; [then] once it's over, or when it can't be said. */
    fun speak(text: String, role: VoiceRole, then: () -> Unit) {
        stop()
        ended = then
        val t = tts
        val p = prefs()
        val volume = gameAudioGain(p.voiceVolume, muted = false)
        if (t == null || state != VoiceSettings.State.READY || volume <= 0f) { finish(); return }
        val name = VoicePicks.pick(role, p.voiceFor(role, language), voices).orEmpty()
        runCatching {
            if (name != worn) {
                if (name.isEmpty()) t.setLanguage(Locale(language.tag, language.country)) else t.voices.firstOrNull { it.name == name }?.let { t.voice = it }
                worn = name
            }
        }
        Log.d(TAG, "says ${text.length} letters as $role with ${t.voice?.name}")
        t.setSpeechRate(p.voiceSpeed / 100f)
        val params = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volume) }
        if (t.speak(text, TextToSpeech.QUEUE_FLUSH, params, count.toString()) != TextToSpeech.SUCCESS) finish()
    }

    /** Something is being said. */
    val busy: Boolean get() = ended != null

    /** Quiet at once. */
    fun stop() {
        count++
        runCatching { tts?.stop() }
        finish()
    }

    /** The engine goes; a later [start] brings it back. */
    fun release() {
        main.removeCallbacks(sample)
        stop()
        waiting.clear()
        runCatching { tts?.shutdown() }
        tts = null
        state = VoiceSettings.State.STOPPED
    }

    /** Back from the store or the device's settings: a voice may be there now. */
    fun again(then: (Boolean) -> Unit = {}) {
        if (state == VoiceSettings.State.NONE) start(then)
    }

    override var mode: ReadAloudMode
        get() = prefs().readAloud
        set(v) { prefs().readAloud = v; onMode(v) }
    override var speed: Int
        get() = prefs().voiceSpeed
        set(v) { prefs().voiceSpeed = v; sampleSoon() }
    override var volume: Int
        get() = prefs().voiceVolume
        set(v) { prefs().voiceVolume = v; sampleSoon() }
    override var byCharacter: Boolean
        get() = prefs().voiceByCharacter
        set(v) { prefs().voiceByCharacter = v }

    override var battles: Boolean
        get() = prefs().readBattles
        set(v) { prefs().readBattles = v }
    override var pickedLanguage: SpokenLanguage?
        get() = prefs().voiceLanguage
        set(v) { prefs().voiceLanguage = v; tune() }

    override fun chosen(role: VoiceRole) = prefs().voiceFor(role, language)
    override fun choose(role: VoiceRole, voice: String?) = prefs().setVoiceFor(role, language, voice)
    override fun open() { tune(); start() }
    override fun tryIt(role: VoiceRole) = start { there -> if (there) speak(language.sample, role) {} }

    override var testing by mutableStateOf<VoiceRole?>(null)
        private set

    override fun test() {
        if (testing != null) { stop(); return }
        start { there -> if (there) testNext(VoiceRole.used(byCharacter)) }
    }

    private fun testNext(roles: List<VoiceRole>) {
        val role = roles.firstOrNull()
        testing = role
        if (role == null) return
        // [speak] counts one up; one more by the time it's over = something else took over, or it was stopped.
        val mine = count + 1
        speak(language.sample, role) { if (count == mine) testNext(roles.drop(1)) else testing = null }
    }

    /** A slider moved: heard once the finger rests. */
    private val sample = Runnable { tryIt(VoiceRole.of(Speaker.MALE, byCharacter)) }
    private fun sampleSoon() {
        main.removeCallbacks(sample)
        main.postDelayed(sample, REST_MS)
    }

    override fun getVoice() {
        val engine = context.packageManager.queryIntentServices(Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE), 0).isNotEmpty()
        val tries = if (engine) listOf(Intent("com.android.settings.TTS_SETTINGS"), Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
            else listOf(
                Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$GOOGLE_VOICES")),
                Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$GOOGLE_VOICES")),
            )
        tries.firstOrNull { i -> runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }
    }

    private companion object {
        const val TAG = "pokedaisy/voice"
        /** Speech Services by Google: free, and with more than one voice. */
        const val GOOGLE_VOICES = "com.google.android.tts"
        const val REST_MS = 500L
    }
}
