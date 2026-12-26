package com.pokedaisy.app.companion

import com.pokedaisy.app.companion.data.SpokenLanguage
import com.pokedaisy.app.Hotkeys
import com.pokedaisy.app.companion.data.Speaker
import com.pokedaisy.app.companion.ui.RowAsks
import com.pokedaisy.app.companion.ui.voiceRows
import com.pokedaisy.app.shown
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** READ ALOUD's settings: which voice speaks for whom, and what shows of it. */
class ReadAloudSettingsTest {
    @AfterTest fun off() { FlaggedFeatures.accessibility = false }

    private val google = listOf("en-us-x-iol-local", "en-us-x-iom-local", "en-us-x-sfg-local", "en-gb-x-rjs-local")

    @Test fun menAndWomenGetVoicesOfTheirOwn() {
        val man = VoicePicks.pick(VoiceRole.MALE, null, google)
        val woman = VoicePicks.pick(VoiceRole.FEMALE, null, google)
        val sign = VoicePicks.pick(VoiceRole.OTHER, null, google)
        assertEquals("en-us-x-iom-local", man)
        assertEquals("en-us-x-sfg-local", woman)
        assertEquals("en-us-x-iol-local", sign)
        assertEquals(man, VoicePicks.pick(VoiceRole.ONE, null, google))
    }

    @Test fun thePlayersPickWinsWhileTheDeviceHasIt() {
        assertEquals("en-gb-x-rjs-local", VoicePicks.pick(VoiceRole.FEMALE, "en-gb-x-rjs-local", google))
        assertEquals("en-us-x-sfg-local", VoicePicks.pick(VoiceRole.FEMALE, "gone", google))
    }

    @Test fun voicesWeDontKnowAreLeftToTheDevice() {
        for (r in VoiceRole.entries) assertNull(VoicePicks.pick(r, null, listOf("en-US-SMTx01", "en-US-SMTx02")))
        assertEquals("en-us-x-iom-local", VoicePicks.pick(VoiceRole.OTHER, null, listOf("en-us-x-iom-local")))
    }

    @Test fun oneVoiceIsEveryones() {
        for (s in Speaker.entries) assertEquals(VoiceRole.ONE, VoiceRole.of(s, byCharacter = false))
        assertEquals(VoiceRole.FEMALE, VoiceRole.of(Speaker.FEMALE, byCharacter = true))
    }

    @Test fun nothingOfItShowsWhileItsFlagIsOff() {
        fun hotkeys() = Hotkeys.Action.entries.filter { it.shown }
        fun tiles() = QuickAction.entries.filter { it.shown }
        assertFalse(Hotkeys.Action.READ_ALOUD in hotkeys() || Hotkeys.Action.SAY_AGAIN in hotkeys())
        assertFalse(QuickAction.READ_ALOUD in tiles() || QuickAction.SAY_AGAIN in tiles())
        assertFalse(HomeTab.shortcutTargets.any { it == HomeTab.idOf(QuickAction.READ_ALOUD) || it == HomeTab.idOf(QuickAction.SAY_AGAIN) })
        FlaggedFeatures.accessibility = true
        assertEquals(Hotkeys.Action.entries.toList(), hotkeys())
        assertEquals(QuickAction.entries.toList(), tiles())
    }

    private class Fake(override val state: VoiceSettings.State, override val voices: List<String>) : VoiceSettings {
        override var battles = true
        override var pickedLanguage: SpokenLanguage? = null
        override val language get() = pickedLanguage ?: SpokenLanguage.ENGLISH
        override var mode = ReadAloudMode.BUTTON
        override var speed = 100
        override var volume = 100
        override var byCharacter = true
        val picks = HashMap<VoiceRole, String?>()
        val said = ArrayList<VoiceRole>()
        override fun chosen(role: VoiceRole) = picks[role]
        override fun choose(role: VoiceRole, voice: String?) { picks[role] = voice }
        override fun open() {}
        override fun tryIt(role: VoiceRole) { said += role }
        override var testing: VoiceRole? = null
        override fun test() { testing = if (testing == null) VoiceRole.used(byCharacter).first() else null }
        override fun getVoice() {}
    }

    @Test fun aPickIsKeptByTheVoicesNameAndHeard() {
        val v = Fake(VoiceSettings.State.READY, google)
        val asks = RowAsks(choose = { _, options, _, _, onPick -> onPick(options[2]) }, slide = { _, _ -> })
        fun row(label: String) = voiceRows(v, asks) {}.first { it.label == label }
        assertEquals("AUTO", row("WOMEN").value)
        row("WOMEN").onClick()
        assertEquals("en-us-x-iom-local", v.picks[VoiceRole.FEMALE])
        assertEquals(listOf(VoiceRole.FEMALE), v.said)
        assertTrue(row("WOMEN").value!!.contains("2"))
        row("VOICES").onClick()
        assertFalse(voiceRows(v, asks) {}.any { it.label == "WOMEN" })
        assertTrue(voiceRows(v, asks) {}.any { it.label == "WHICH VOICE" })
    }

    @Test fun aDeviceWithoutAVoiceSaysSo() {
        val rows = voiceRows(Fake(VoiceSettings.State.NONE, emptyList()), RowAsks({ _, _, _, _, _ -> }, { _, _ -> })) {}
        assertEquals("GET A VOICE", rows.first().label)
        assertFalse(rows.first { it.label == "TEST VOICE" }.enabled)
    }

    @Test fun testVoiceShowsWhoSpeaksAndSaysWhyItCant() {
        val v = Fake(VoiceSettings.State.READY, google)
        fun row() = voiceRows(v, RowAsks({ _, _, _, _, _ -> }, { _, _ -> })) {}.first()
        assertEquals("TEST VOICE", row().label)
        assertNull(row().value)
        row().onClick()
        assertEquals("MEN", row().value)
        row().onClick()
        assertNull(v.testing)
        v.volume = 0
        assertFalse(row().enabled)
        assertEquals("VOICE VOLUME is at 0%", row().subtitle)
        row().onClick()
        assertNull(v.testing)
        assertEquals(listOf(VoiceRole.MALE, VoiceRole.FEMALE, VoiceRole.OTHER), VoiceRole.used(byCharacter = true))
        assertEquals(listOf(VoiceRole.ONE), VoiceRole.used(byCharacter = false))
    }

    @Test fun aLanguageWithoutAVoiceIsNamed() {
        val v = Fake(VoiceSettings.State.NONE, emptyList())
        val asks = RowAsks(choose = { _, options, _, _, onPick -> onPick(options.last()) }, slide = { _, _ -> })
        assertEquals("AUTO", voiceRows(v, asks) {}.first { it.label == "VOICE LANGUAGE" }.value)
        voiceRows(v, asks) {}.first { it.label == "VOICE LANGUAGE" }.onClick()
        assertEquals(SpokenLanguage.ITALIAN, v.pickedLanguage)
        assertEquals("ITALIANO", voiceRows(v, asks) {}.first { it.label == "VOICE LANGUAGE" }.value)
        assertTrue(voiceRows(v, asks) {}.first().subtitle!!.contains("ITALIANO"))
        voiceRows(v, asks) {}.first { it.label == "READ BATTLES" }.onClick()
        assertFalse(v.battles)
    }
}
