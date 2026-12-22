package com.pokedaisy.app

import android.graphics.Color
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.pokedaisy.app.companion.ui.AppBackdrop
import com.pokedaisy.app.companion.ui.LocalEdgeInsets
import com.pokedaisy.app.companion.ui.LocalScrimBleed
import com.pokedaisy.app.companion.ui.OptionColors

/**
 * The top screen's pages drawn behind Android's own bar (the gesture line, or its three buttons) instead of stopping above a
 * black strip (the user's call on the Retroid Pocket 6, 2026-12-20). Before [setContent][androidx.activity.compose.setContent],
 * with the content in an [EdgePage].
 */
@Suppress("DEPRECATION")
internal fun ComponentActivity.edgeToEdge() {
    WindowCompat.setDecorFitsSystemWindows(window, false)
    window.navigationBarColor = Color.TRANSPARENT
    if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
}

/**
 * [content] to the screen's edges, told where Android's bar is ([LocalEdgeInsets]: the page, its rail and its footer run under it,
 * what they hold stays clear). [inside], or with the bar down a side of the screen: [content] stops short of the bar instead, the
 * page's backdrop behind it. The keyboard isn't counted, as before.
 */
@Composable
internal fun ComponentActivity.EdgePage(inside: Boolean = false, content: @Composable () -> Unit) {
    val bars = WindowInsets.navigationBars.asPaddingValues()
    val dir = LocalLayoutDirection.current
    val stops = inside || bars.calculateStartPadding(dir) > 0.dp || bars.calculateEndPadding(dir) > 0.dp
    // The three buttons dark on a light page.
    val light = !OptionColors.dark
    SideEffect { WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightNavigationBars = light }
    CompositionLocalProvider(LocalScrimBleed provides bars, LocalEdgeInsets provides if (stops) PaddingValues(0.dp) else bars) {
        Box(Modifier.fillMaxSize()) {
            if (stops) Box(Modifier.fillMaxSize()) { AppBackdrop() }
            Box(if (stops) Modifier.fillMaxSize().padding(bars) else Modifier.fillMaxSize()) { content() }
        }
    }
}
