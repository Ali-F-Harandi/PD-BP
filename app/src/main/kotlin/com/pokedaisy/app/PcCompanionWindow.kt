package com.pokedaisy.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.companion.BattleInput
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.CompanionBack
import com.pokedaisy.app.companion.ui.CompanionKeys
import com.pokedaisy.app.companion.ui.CompanionScreen
import com.pokedaisy.app.companion.ui.MenuKey
import com.pokedaisy.app.companion.ui.OptionButton
import com.pokedaisy.app.companion.ui.SidePanelHost
import com.pokedaisy.app.companion.ui.SidePanelOpenTab
import com.pokedaisy.app.companion.ui.rememberGbaTextMetrics

/**
 * A PC fan game's or a Wii game's companion on a device with one screen (PcGameActivity, WiiGameActivity): the companion's window over the running game,
 * as a GBA game's is (SidePanelHost), or, while it's closed, the tab on the screen's right edge that opens it. The window
 * has a CLOSE GAME button on the dim at its top left: a phone's gesture BACK can't be held, and the gear's SETTINGS (with
 * its CLOSE GAME) isn't there for these games.
 */
@Composable
fun PcCompanionWindow(
    open: Boolean,
    snapshot: SnapshotView,
    back: CompanionBack,
    keys: CompanionKeys,
    battleInput: BattleInput?,
    /** The companion's SETTINGS (PcGameActivity's: the rows a PC game has); null = no SETTINGS tab. */
    settings: com.pokedaisy.app.companion.CompanionSettings? = null,
    /** The QUICK MENU's actions, for HOME's shortcuts. */
    quickActions: com.pokedaisy.app.companion.ui.QuickActions? = null,
    onOpen: () -> Unit,
    onClose: () -> Unit,
    onCloseGame: () -> Unit,
    /** The D-pad and A the companion left, for Compose's focus (sendFocusKey); null = moved inside here. */
    focusKeys: ((MenuKey, Boolean, () -> Unit) -> Boolean)? = null,
    compactText: Boolean = false,
    /** The edge tab while the window is closed: off while the HUD's own COMPANION button is up (as a GBA game's steps aside). */
    tabShown: Boolean = true,
) {
    if (!open) {
        // Halfway up the right edge: clear of the touch controls' shoulder buttons above and A / B below.
        if (tabShown) Box(Modifier.fillMaxSize()) { Box(Modifier.align(Alignment.CenterEnd)) { SidePanelOpenTab(onOpen) } }
        return
    }
    Box(Modifier.fillMaxSize()) {
        SidePanelHost(window = true, onClose = onClose, keys = keys, focusKeys = focusKeys, compactText = compactText) {
            CompanionScreen(snapshot = snapshot, settings = settings, back = back, battleInput = battleInput, keys = keys, quickActions = quickActions)
        }
        // Over the dim, so its tap is its own (the dim's closes the window).
        OptionButton(tr("CLOSE GAME"), rememberGbaTextMetrics(), onClick = onCloseGame, modifier = Modifier.align(Alignment.TopStart).padding(12.dp))
    }
}
