package com.pokedaisy.app.companion.ui

import com.pokedaisy.app.companion.data.SpokenLanguage
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.ScreenOrientation
import com.pokedaisy.app.companion.CompanionSettings
import com.pokedaisy.app.companion.DialogueFont
import com.pokedaisy.app.companion.GameFont
import com.pokedaisy.app.companion.FieldHudLook
import com.pokedaisy.app.companion.FieldHudStyle
import com.pokedaisy.app.companion.FlaggedFeatures
import com.pokedaisy.app.companion.QuickAction
import com.pokedaisy.app.companion.ReadAloudMode
import com.pokedaisy.app.companion.VoiceRole
import com.pokedaisy.app.companion.VoiceSettings
import com.pokedaisy.app.companion.ui.theme.AppView
import com.pokedaisy.app.companion.ui.theme.AppViews
import com.pokedaisy.app.companion.ui.theme.DarkMode
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** A device's voices as SETTINGS > VOICE shows them. */
private class SampleVoice(override val state: VoiceSettings.State, override var byCharacter: Boolean = true, override val testing: VoiceRole? = null) : VoiceSettings {
    override var battles = true
    override var pickedLanguage: SpokenLanguage? = null
    override val language get() = pickedLanguage ?: SpokenLanguage.ENGLISH
    override var mode = ReadAloudMode.BUTTON
    override var speed = 90
    override var volume = 100
    override val voices = if (state == VoiceSettings.State.NONE) emptyList() else List(8) { "voice$it" }
    override fun chosen(role: VoiceRole) = if (role == VoiceRole.FEMALE) voices.getOrNull(2) else null
    override fun choose(role: VoiceRole, voice: String?) {}
    override fun open() {}
    override fun tryIt(role: VoiceRole) {}
    override fun test() {}
    override fun getVoice() {}
}

/** READ ALOUD (behind FlaggedFeatures.accessibility): its rows and the VOICE page on the companion (1240x1080). */
class ReadAloudSettingsScreenshotTest {
    @Before fun hosts() = installTestHosts(paparazzi.context)
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(screenWidth = 1240, screenHeight = 1080, orientation = ScreenOrientation.LANDSCAPE),
        theme = "android:Theme.Material.NoActionBar",
    )
    private val setup = CompanionScreenshotTest()

    @Before fun game() { setup.game(); FlaggedFeatures.accessibility = true }
    @After fun off() { FlaggedFeatures.accessibility = false; DarkMode.override = null; AppViews.override = null }

    private fun shot(page: String? = null, row: String? = null, voice: VoiceSettings = SampleVoice(VoiceSettings.State.READY), readable: Boolean = true) = paparazzi.snapshot {
        val settings = object : CompanionSettings by SampleCompanion.Settings() {
            override val voice get() = voice
            override val readAloudSupported get() = readable
            override val dialogueFont: GameFont get() = DialogueFont.GAME
            override val dialogueFontSupported get() = readable
        }
        CompanionScreen(SampleCompanion.snapshot, SampleCompanion.Slots, settings, initialTab = "SETTINGS", initialSettingsPage = page, initialSettingsRow = row)
    }

    @Test fun rows() = shot(row = "READ ALOUD")
    @Test fun rowsUnavailable() = shot(row = "READ ALOUD", readable = false)
    @Test fun page() = shot("VOICE")
    @Test fun access() = shot("ACCESS")
    @Test fun accessModern() { AppViews.override = AppView.MODERN; shot("ACCESS") }
    @Test fun accessNoVoice() = shot("ACCESS", voice = SampleVoice(VoiceSettings.State.NONE))
    @Test fun pageTesting() = shot("VOICE", voice = SampleVoice(VoiceSettings.State.READY, testing = VoiceRole.FEMALE))
    @Test fun pageOneVoice() = shot("VOICE", voice = SampleVoice(VoiceSettings.State.READY, byCharacter = false))
    @Test fun pageNoVoice() = shot("VOICE", voice = SampleVoice(VoiceSettings.State.NONE))
    @Test fun pageDark() { DarkMode.override = true; shot("VOICE") }
    @Test fun rowsModern() { AppViews.override = AppView.MODERN; shot(row = "READ ALOUD") }
    @Test fun pageModern() { AppViews.override = AppView.MODERN; shot("VOICE") }
    @Test fun pageModernDark() { AppViews.override = AppView.MODERN; DarkMode.override = true; shot("VOICE") }
}

/** READ ALOUD over the game (1920x1080): the card on a device without a voice, and the QUICK MENU's two tiles. */
class ReadAloudGameScreenshotTest {
    @Before fun hosts() = installTestHosts(paparazzi.context)
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(screenWidth = 1920, screenHeight = 1080, orientation = ScreenOrientation.LANDSCAPE),
        theme = "android:Theme.Material.NoActionBar",
    )
    private val setup = FieldHudScreenshotTest()

    @Before fun game() { setup.game(); FlaggedFeatures.accessibility = true }
    @After fun reset() { setup.reset(); FlaggedFeatures.accessibility = false }

    @Test fun noVoice() = paparazzi.snapshot {
        Box(Modifier.fillMaxSize()) {
            FieldHudScene(FieldHudStyle(), FieldHudScreenshotTest.wild)
            Box(Modifier.fillMaxWidth().padding(top = 12.dp), contentAlignment = Alignment.TopCenter) {
                val w = with(androidx.compose.ui.platform.LocalDensity.current) { 1040.toDp() }
                FeatureTipCard(voiceAskText(), Modifier.width(w), maxWidth = w, badge = "NEW", noLabel = "NOT NOW")
            }
        }
    }

    private object Tiles : QuickActions {
        override fun offered(action: QuickAction) = true
        override fun run(action: QuickAction) {}
        override fun readingAloud() = true
    }

    private fun tiles(ring: Boolean) = paparazzi.snapshot {
        val shown = QuickAction.entries.filter { it.shown }.takeLast(8)
        val state = QuickMenuState().apply { trigger(true); this.ring = ring; labels = true; items = shown }
        Box(Modifier.fillMaxSize()) {
            FieldHudScene(FieldHudStyle(), FieldHudScreenshotTest.wild)
            QuickMenu(state, FieldHudScreenshotTest.snapshot, Tiles, shown.toSet(), FieldHudLook.GLASS)
        }
    }

    @Test fun quickMenu() = tiles(ring = false)
    @Test fun quickMenuRing() = tiles(ring = true)
}
