package com.pokedaisy.app.companion.ui

import android.content.Context
import android.view.View
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.ScreenOrientation
import com.pokedaisy.app.LinkGameView
import com.pokedaisy.app.LinkGrid
import com.pokedaisy.app.LinkStage
import com.pokedaisy.app.TouchControlsView
import com.pokedaisy.app.companion.TouchButton
import com.pokedaisy.app.companion.TouchControlsStyle
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** LINK PLAY's two games with the on-screen controls (a phone with no controller): under them upright, over them sideways. */
class LinkStageScreenshotTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, theme = "android:Theme.Material.NoActionBar")

    @Before fun hosts() = installTestHosts(paparazzi.context)

    @Composable
    private fun Stage() = AndroidView(::stage, Modifier.fillMaxSize())

    private fun stage(c: Context): View {
        val grid = LinkGrid(c).apply { repeat(2) { i -> addView(LinkGameView(c, i, 240, 160) {}.also { it.focused = i == 0 }) } }
        val pad = TouchControlsView(c).apply { style = TouchControlsStyle(xyButtons = false, extras = setOf(TouchButton.FF)) }
        return LinkStage(c, grid, pad).apply { showPad(true) }
    }

    @Test fun upright() = paparazzi.snapshot { Stage() }

    @Test fun sideways() {
        paparazzi.unsafeUpdateConfig(DeviceConfig.PIXEL_5.copy(screenWidth = 2340, screenHeight = 1080, orientation = ScreenOrientation.LANDSCAPE))
        paparazzi.snapshot { Stage() }
    }
}
