package com.pokedaisy.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.OptionButton
import com.pokedaisy.app.companion.ui.rememberGbaTextMetrics

private const val DS_SCREEN_W = 256
private const val DS_SCREEN_H = 192

/**
 * A DS game's touch screen on a one-screen device held upright (GitHub #244): the dock under the game, in the companion's
 * place. The same switch as Android's NdsBottomHost: the touch screen at its 4:3, as large as fits, or the [companion]
 * (Prefs.dsBottomCompanion), with COMPANION / GAME SCREEN under it.
 *
 * Platform hosts supply [screen] (Android's NdsTouchScreenView or iOS's Compose NdsBottomScreen) and [onReleaseTouch]
 * so stylus input is always lifted when switching to the companion.
 */
@Composable
fun DsTouchPane(
    showCompanion: Boolean,
    onSwitch: (Boolean) -> Unit,
    /** SETTINGS > COMPANION BUTTON: off, no switch and no bar for it, and the touch screen stays. */
    switchShown: Boolean = true,
    companion: @Composable () -> Unit,
    screen: @Composable (Modifier) -> Unit,
    sideways: Boolean = false,
    onReleaseTouch: () -> Unit = {},
) {
    var on by remember { mutableStateOf(showCompanion) }
    // The game's own turn at the display (a battle's bag, a menu only the touch screen shows) and back.
    LaunchedEffect(showCompanion) { on = showCompanion }
    val m = rememberGbaTextMetrics()
    BoxWithConstraints(Modifier.fillMaxSize().then(if (on && switchShown) Modifier else Modifier.background(Color.Black))) {
        // The switch's bar; the touch screen at full width, centred on the pane's middle (level with the game beside it)
        // as far as the bar still fits under it - at the top in the dock under an upright game. Held sideways the bar
        // goes above it: the touch controls run along the bottom there (SELECT / START), over where it was.
        val bar = if (switchShown) max(56.dp, m.lineHeight + m.u * 12) else 0.dp
        val screenH = minOf(maxWidth * DS_SCREEN_H / DS_SCREEN_W, (maxHeight - bar).coerceAtLeast(0.dp))
        val top = if (sideways) maxOf((maxHeight - screenH) / 2, bar)
            else minOf((maxHeight - screenH) / 2, maxHeight - bar - screenH).coerceAtLeast(0.dp)
        val switch = @Composable {
            if (switchShown) Box(Modifier.fillMaxWidth().height(bar), contentAlignment = Alignment.Center) {
                OptionButton(if (on) tr("GAME SCREEN") else tr("COMPANION"), m, onClick = {
                    on = !on
                    // No stylus left down on a screen that's gone.
                    if (on) onReleaseTouch()
                    onSwitch(on)
                })
            }
        }
        Column(Modifier.fillMaxSize()) {
            // No switch, no way back from the companion here: the touch screen it is (the companion opens over the game).
            if (on && switchShown) {
                Box(Modifier.weight(1f).fillMaxWidth()) { companion() }
                switch()
            } else if (sideways) {
                val spacer = (top - bar).coerceAtLeast(0.dp)
                if (spacer > 0.dp) Spacer(Modifier.height(spacer))
                switch()
                Box(Modifier.fillMaxWidth().height(screenH)) {
                    screen(Modifier.fillMaxSize())
                }
            } else {
                if (top > 0.dp) Spacer(Modifier.height(top))
                Box(Modifier.fillMaxWidth().height(screenH)) {
                    screen(Modifier.fillMaxSize())
                }
                switch()
            }
        }
    }
}
