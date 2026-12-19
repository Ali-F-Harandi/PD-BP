package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.ScreenOrientation
import com.pokedaisy.app.companion.N3dsPad
import com.pokedaisy.app.companion.TouchButton
import com.pokedaisy.app.companion.TouchControlsStyle
import com.pokedaisy.app.companion.TouchLook
import com.pokedaisy.app.companion.TouchPreset
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * A 3DS game's touch controls with TOUCH CONTROLS > 3DS GAMES: the circle pad in the D-pad's place (STICK) or over it
 * (BOTH), at rest and pushed, in the looks that draw it their own way. A 20:9 phone held sideways.
 *
 *     ./gradlew :app:recordPaparazziDebug --tests '*N3dsStickScreenshotTest'
 */
class N3dsStickScreenshotTest {
    @Before fun hosts() = installTestHosts(paparazzi.context)
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(screenWidth = 2400, screenHeight = 1080, orientation = ScreenOrientation.LANDSCAPE),
        theme = "android:Theme.Material.NoActionBar",
    )

    @Test fun stick() = paparazzi.snapshot { Pad(TouchControlsStyle(n3dsPad = N3dsPad.STICK)) }
    @Test fun stickPushed() = paparazzi.snapshot { Pad(TouchControlsStyle(n3dsPad = N3dsPad.STICK), push = 0.7f to -0.55f) }
    @Test fun both() = paparazzi.snapshot { Pad(TouchControlsStyle(n3dsPad = N3dsPad.BOTH)) }
    @Test fun bothCompactPushed() = paparazzi.snapshot { Pad(TouchControlsStyle(n3dsPad = N3dsPad.BOTH, preset = TouchPreset.COMPACT), push = -1f to 0f) }
    @Test fun stickModern() = paparazzi.snapshot { Pad(TouchControlsStyle(n3dsPad = N3dsPad.BOTH, look = TouchLook.MODERN), push = 0.5f to 0.5f) }
    @Test fun stickConsole() = paparazzi.snapshot { Pad(TouchControlsStyle(n3dsPad = N3dsPad.STICK, look = TouchLook.CONSOLE), push = 0f to -1f) }
    @Test fun bothUpright() {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_5)
        paparazzi.snapshot { Pad(TouchControlsStyle(n3dsPad = N3dsPad.BOTH), portrait = true) }
    }

    @Composable private fun Pad(style: TouchControlsStyle, push: Pair<Float, Float>? = null, portrait: Boolean = false) {
        val tracker = remember {
            TouchPressTracker(TouchPressed().apply {
                if (push != null) { buttons = 1 shl TouchButton.STICK.ordinal; stickX = push.first; stickY = push.second }
            })
        }
        Box(Modifier.fillMaxSize().background(Color(0xFF3A6B48))) {
            TouchControls(
                style.copy(opacity = 100), portrait = portrait, input = TouchInput(), modifier = Modifier.fillMaxSize(),
                ds = true, n3ds = true, tracker = tracker,
            )
        }
    }
}
