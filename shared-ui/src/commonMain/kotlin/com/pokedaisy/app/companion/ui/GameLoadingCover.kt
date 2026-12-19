package com.pokedaisy.app.companion.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import com.pokedaisy.app.companion.i18n.tr

/**
 * Full-screen dimmed loading overlay while a game is being prepared to launch
 * (e.g., big DS cart checksum or archive unpack): rocking Poké Ball [DsLoader],
 * `"Getting {0} ready…"`, and all taps swallowed. Fades in over 180 ms so a fast
 * launch never flashes it.
 */
@Composable
fun GameLoadingCover(label: String, m: GbaTextMetrics, modifier: Modifier = Modifier) {
    val shown = remember(label) { Animatable(0f) }
    LaunchedEffect(label) { shown.animateTo(1f, tween(180)) }
    val noTaps = remember { MutableInteractionSource() }
    Box(
        modifier.fillMaxSize()
            .graphicsLayer { alpha = shown.value }
            .background(Color.Black.copy(alpha = 0.7f))
            .clickable(interactionSource = noTaps, indication = null) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // The loader draws at three GBA pixels a ball pixel: its ball, shadow and dots are ~66 tall.
            Box(Modifier.size(m.u * 60, m.u * 72)) { DsLoader() }
            Spacer(Modifier.height(m.u * 14))
            GbaText(tr("Getting {0} ready…", label), Color.White, Color.Black.copy(alpha = 0.5f), m)
        }
    }
}
