package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr

/**
 * Shared Settings > HIDDEN GAMES page: lists games hidden via HIDE in the library menu,
 * letting the player unhide one or SHOW ALL.
 */
@Composable
fun <T> HiddenGamesPage(
    hidden: List<T>,
    label: (T) -> String,
    m: GbaTextMetrics,
    small: GbaTextMetrics,
    onUnhide: (T) -> Unit,
    onShowAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        OptionListWindow(m, Modifier.fillMaxWidth()) {
            GbaText(
                tr("Games hidden from the library with HIDE in their menu. Tap one to show it in the library again."),
                OptionColors.muted, OptionColors.mutedShadow, small, maxLines = Int.MAX_VALUE,
                modifier = Modifier.padding(horizontal = m.u * 4),
            )
        }
        Spacer(Modifier.height(m.u * 4))
        OptionListWindow(m, Modifier.fillMaxWidth().weight(1f, fill = false)) {
            if (hidden.isEmpty()) {
                GbaText(
                    tr("NO HIDDEN GAMES"), OptionColors.muted, OptionColors.mutedShadow, m,
                    modifier = Modifier.padding(horizontal = m.u * 8, vertical = m.u * 4),
                )
            } else {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    hidden.forEachIndexed { i, rom ->
                        OptionLine(
                            label(rom), tk("SHOW"), selected = false, m,
                            height = m.rowHeight * 1.2f, labelWeight = 0.8f, divider = i < hidden.lastIndex, stripe = i % 2 == 1,
                        ) {
                            onUnhide(rom)
                        }
                    }
                }
            }
        }
        if (hidden.size > 1) {
            Spacer(Modifier.height(m.u * 4))
            Row {
                Spacer(Modifier.weight(1f))
                OptionButton(tk("SHOW ALL"), m, onClick = onShowAll)
            }
        }
    }
}
