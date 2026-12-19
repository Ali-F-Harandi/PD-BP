package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.companion.i18n.tr

/** A core the app downloads before its games run (the app's NativePacks.kt), as its window shows it. */
class PackDownloadView(
    /** The window's title, already in words ("3DS GAMES"). */
    val title: String,
    /** What it's for and how big, already in words. */
    val text: String,
    /** 0..1 while it downloads. */
    val working: Float? = null,
    val error: String? = null,
)

/** The first 3DS or PC game's window: DOWNLOAD once, then the game starts. */
@Composable
fun PackDownloadWindow(
    view: PackDownloadView, m: GbaTextMetrics, small: GbaTextMetrics,
    onDownload: () -> Unit, onClose: () -> Unit,
) {
    val busy = view.working != null
    OptionOverlay(onDismiss = { if (!busy) onClose() }, modifier = Modifier.widthIn(max = 620.dp)) {
        Column {
            OptionTitleWindow(view.title, m, onBack = onClose.takeIf { !busy })
            Spacer(Modifier.height(m.u * 4))
            OptionListWindow(m, Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = m.u * 6, vertical = m.u * 2)) {
                    GbaText(view.text, OptionColors.label, OptionColors.labelShadow, small, maxLines = Int.MAX_VALUE)
                    if (busy) {
                        Spacer(Modifier.height(m.u * 4))
                        GbaText(tr("Downloading… {0}%", ((view.working ?: 0f) * 100).toInt()), OptionColors.label, OptionColors.labelShadow, m)
                        Spacer(Modifier.height(m.u * 3))
                        SetupProgressBar(view.working ?: 0f, m)
                    } else if (view.error != null) {
                        Spacer(Modifier.height(m.u * 4))
                        GbaText(view.error, OptionColors.value, OptionColors.valueShadow, small, maxLines = Int.MAX_VALUE)
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(top = m.u * 6, bottom = m.u * 2),
                        horizontalArrangement = Arrangement.spacedBy(m.u * 4),
                    ) {
                        OptionButton(tr("CANCEL"), m, enabled = !busy, modifier = Modifier.weight(1f), onClick = onClose)
                        OptionButton(if (view.error != null) tr("TRY AGAIN") else tr("DOWNLOAD"), m, emphasis = true, enabled = !busy, modifier = Modifier.weight(1f), onClick = onDownload)
                    }
                }
            }
        }
    }
}
