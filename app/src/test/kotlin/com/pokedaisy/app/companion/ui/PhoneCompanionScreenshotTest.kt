package com.pokedaisy.app.companion.ui

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.android.resources.ScreenOrientation
import org.junit.Rule

/**
 * Every [CompanionScreenshotTest] shot again at an upright Android phone's (a Pixel 7: 1080 px across at 420 dpi),
 * the companion docked under the game at its default height (the Thor bottom screen's shape, PortraitLayout). Same
 * tests, same names with this class's prefix:
 *
 *     ./gradlew :app:recordPaparazziDebug --tests '*PhoneCompanionScreenshotTest'
 */
class PhoneCompanionScreenshotTest : CompanionScreenshotTest() {
    @get:Rule
    override val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(
            screenWidth = 1080, screenHeight = 940, density = Density.create(420), xdpi = 420, ydpi = 420,
            orientation = ScreenOrientation.LANDSCAPE,
        ),
        theme = "android:Theme.Material.NoActionBar",
    )
}
