package com.pokedaisy.app.companion.ui

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.android.resources.ScreenOrientation
import org.junit.Rule

/**
 * Every [CompanionScreenshotTest] shot again at an upright iPhone's (an iPhone 15: 1179 px across at 3x), the
 * companion under the game at its default height. Same tests, same names with this class's prefix:
 *
 *     ./gradlew :app:recordPaparazziDebug --tests '*IphoneCompanionScreenshotTest'
 */
class IphoneCompanionScreenshotTest : CompanionScreenshotTest() {
    @get:Rule
    override val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(
            screenWidth = 1179, screenHeight = 1027, density = Density.XXHIGH, xdpi = 460, ydpi = 460,
            orientation = ScreenOrientation.LANDSCAPE,
        ),
        theme = "android:Theme.Material.NoActionBar",
    )
}
