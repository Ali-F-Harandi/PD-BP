package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.ScreenOrientation
import com.pokedaisy.app.companion.ui.theme.AppFont
import com.pokedaisy.app.companion.ui.theme.AppTheme
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.activeGame
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * Cyrillic in the pixel fonts (GalmuriCYR.ttf, scripts/gen_cyrillic_font.py): Black's Russian translation names its
 * Pokemon and nicknames in Cyrillic. The capitals should stand exactly as tall as Pixel Operator's beside them, on the
 * same baseline, crisp at the companion's whole scale:
 *
 *     ./gradlew :app:recordPaparazziDebug --tests '*CyrillicScreenshotTest'
 */
class CyrillicScreenshotTest {
    @Before fun hosts() = installTestHosts(paparazzi.context)

    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(screenWidth = 1240, screenHeight = 1080, orientation = ScreenOrientation.LANDSCAPE),
        theme = "android:Theme.Material.NoActionBar",
    )

    @Before fun setUp() = CompanionScreenshotTest().game()

    private val names = listOf("ЧАРМАНДЕР", "Пиджи", "ЁЖИК", "Щука", "ЮЛЯ", "Жора")

    @After fun reset() {
        CompanionSkins.override = null
        activeGame = GameKind.FIRERED
        OptionColors.inGame = false
    }

    /** Black's party (its own slots, drawn in the app's font) with nicknames in Cyrillic, in the default font. */
    @Test fun party() {
        activeGame = GameKind.BLACK
        OptionColors.inGame = true
        CompanionSkins.override = CompanionSkins.UNOVA
        paparazzi.snapshot {
            val snap = SampleCompanion.snapshot
            val party = snap.party.mapIndexed { i, mon -> mon.copy(name = names[i % names.size]) }
            CompanionScreen(snap.copy(game = GameKind.BLACK, party = party), SampleCompanion.Slots, SampleCompanion.Settings(), initialTab = "PARTY")
        }
    }

    /** Latin and Cyrillic side by side in PIXEL and PIXEL SMALL, for the letters' heights and the baseline. */
    @Test fun lines() = paparazzi.snapshot {
        AppTheme {
            Column(Modifier.background(Color.White).padding(16.dp)) {
                for (font in listOf(AppFont.PIXEL, AppFont.PIXEL_SMALL)) Lines(font)
            }
        }
    }

    @Composable
    private fun Lines(font: AppFont) {
        val m = rememberGbaTextMetrics()
        for (line in listOf("HELLO ПРИВЕТ HELLO", "Hello Привет hello", "Lv12 ЖЩЮЯ Ёё 0123", "ABCDEFGH АБВГДЕЖЗ")) {
            GbaText(line, Color(0xFF303030), Color(0xFFD0D0C8), m, Modifier.padding(vertical = 2.dp), font = font)
        }
    }
}
