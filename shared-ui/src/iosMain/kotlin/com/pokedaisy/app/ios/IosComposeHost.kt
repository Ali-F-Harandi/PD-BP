package com.pokedaisy.app.ios

import androidx.compose.runtime.ExperimentalComposeApi
import androidx.compose.ui.platform.AccessibilitySyncOptions
import androidx.compose.ui.uikit.ComposeUIViewControllerConfiguration
import platform.Foundation.NSProcessInfo

/**
 * Every Compose host's settings. Compose 1.7 exposes semantics only while accessibility services run: opted in for
 * XCUITest, not gameplay.
 */
@OptIn(ExperimentalComposeApi::class)
internal fun ComposeUIViewControllerConfiguration.configureHost() {
    if (NSProcessInfo.processInfo.environment["POKEDAISY_UI_TEST"] == "1") {
        accessibilitySyncOptions = AccessibilitySyncOptions.Always(debugLogger = null)
    }
}
