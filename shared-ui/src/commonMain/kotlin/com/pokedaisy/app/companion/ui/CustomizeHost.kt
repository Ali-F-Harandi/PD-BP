package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.pokedaisy.app.companion.data.SnapshotView

/**
 * CUSTOMIZE run over a game (docs/plans/customize-wizard.md's phase 2), as Compose state: while [wizard] is set, a companion on
 * the other screen draws its preview ([CustomizePreview] over the live game) instead of itself, and when the run ends ([ended]
 * goes up) it comes back on SETTINGS' CUSTOMIZE row, where the run was started.
 */
object CustomizeLive {
    var wizard by mutableStateOf<CustomizeWizard?>(null)
        private set
    var ended by mutableIntStateOf(0)
        private set

    fun begin(w: CustomizeWizard) { wizard = w }

    fun end() {
        if (wizard == null) return
        wizard = null
        ended++
    }
}

/**
 * The wizard's whole screen, for every host: CustomizeActivity (from the library / Settings) and the game's activity (over the
 * paused game). [previewElsewhere]: the companion is on the other screen and shows the preview itself ([CustomizeLive]), so the
 * wizard takes the whole screen; else the preview is beside it (sideways) or over it (upright). [overGame] dims the game behind
 * it instead of the app's backdrop. [back] / [overlays] are the host's: it routes BACK and keys there.
 */
@Composable
fun CustomizeHost(
    wizard: CustomizeWizard,
    snapshot: SnapshotView,
    previewElsewhere: Boolean,
    back: CompanionBack,
    overlays: OverlayStack,
    onClose: () -> Unit,
    overGame: Boolean = false,
    itemNames: ((Int) -> String?)? = null,
) {
    CompositionLocalProvider(LocalCompanionBack provides back, LocalOverlayStack provides overlays) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            if (overGame) Box(Modifier.fillMaxSize().background(Color(0xD8101318))) else AppBackdrop()
            val layout = when {
                previewElsewhere -> CustomizeLayout.WIZARD_ONLY
                maxWidth >= maxHeight -> CustomizeLayout.SIDE
                else -> CustomizeLayout.STACKED
            }
            CustomizeScreen(wizard, layout, preview = { mod, zoom ->
                // The companion at the side panel's density: laid out as on a handheld's companion, sharp.
                Box(mod) {
                    SidePanelCompanion {
                        CustomizePreview(wizard, snapshot, Modifier.fillMaxSize(), zoom = zoom, itemNames = itemNames)
                    }
                }
            }, onClose = onClose)
        }
    }
}
