package com.pokedaisy.app.companion.ui

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.android.resources.ScreenOrientation
import org.junit.Rule

/**
 * Every [CompanionScreenshotTest] shot again at the smallest iPhone the app runs on (an iPhone SE: 750 px across at
 * 2x), upright, the companion under the game. Same tests, same names with this class's prefix:
 *
 *     ./gradlew :app:recordPaparazziDebug --tests '*IphoneSeCompanionScreenshotTest'
 */
class IphoneSeCompanionScreenshotTest : CompanionScreenshotTest() {
    @get:Rule
    override val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(
            screenWidth = 750, screenHeight = 653, density = Density.XHIGH, xdpi = 326, ydpi = 326,
            orientation = ScreenOrientation.LANDSCAPE,
        ),
        theme = "android:Theme.Material.NoActionBar",
    )
}
