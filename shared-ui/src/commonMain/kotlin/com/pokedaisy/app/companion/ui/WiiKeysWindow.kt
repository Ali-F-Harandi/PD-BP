package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.companion.i18n.tr

/**
 * WII KEYS (the library, before a Wii disc starts without them: app's wii/WiiKeys.kt): asks for the keys.bin BootMii
 * saved from the player's own Wii. [error] is what the last pick was refused for, already in words.
 */
@Composable
fun WiiKeysWindow(
    game: String, error: String?, m: GbaTextMetrics, small: GbaTextMetrics,
    onAdd: () -> Unit, onClose: () -> Unit,
) {
    OptionOverlay(onDismiss = onClose, modifier = Modifier.widthIn(max = 620.dp)) {
        Column {
            OptionTitleWindow(tr("WII KEYS"), m, onBack = onClose)
            Spacer(Modifier.height(m.u * 4))
            OptionListWindow(m, Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = m.u * 6, vertical = m.u * 2)) {
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                        GbaText(game, OptionColors.value, OptionColors.valueShadow, m, maxLines = Int.MAX_VALUE)
                        Spacer(Modifier.height(m.u * 4))
                        GbaText(
                            tr("A Wii disc is read with your own Wii's keys. Back up your Wii with BootMii and pick the keys.bin file it saved next to the backup. The app keeps it for every Wii game."),
                            OptionColors.label, OptionColors.labelShadow, small, maxLines = Int.MAX_VALUE,
                        )
                        if (error != null) {
                            Spacer(Modifier.height(m.u * 4))
                            GbaText(error, OptionColors.value, OptionColors.valueShadow, small, maxLines = Int.MAX_VALUE)
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(top = m.u * 6, bottom = m.u * 2),
                        horizontalArrangement = Arrangement.spacedBy(m.u * 4),
                    ) {
                        OptionButton(tr("CANCEL"), m, modifier = Modifier.weight(1f), onClick = onClose)
                        OptionButton(tr("PICK KEYS.BIN"), m, emphasis = true, modifier = Modifier.weight(1f), onClick = onAdd)
                    }
                }
            }
        }
    }
}
