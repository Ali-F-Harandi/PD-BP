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
 * A newer version on offer: what's new, then LATER / RELEASE PAGE / UPDATE. Only the notes scroll. The download's percent
 * and bar ([progress], 0..1) and what went wrong ([error]) stay right over the buttons, in view however long the notes are.
 */
@Composable
fun UpdateWindow(
    version: String,
    current: String,
    notes: String,
    progress: Float?,
    error: String?,
    m: GbaTextMetrics,
    small: GbaTextMetrics,
    onLater: () -> Unit,
    onReleasePage: () -> Unit,
    onUpdate: () -> Unit,
) {
    val u = m.u
    OptionOverlay(onDismiss = onLater, modifier = Modifier.widthIn(max = 720.dp)) {
        Column {
            OptionTitleWindow(tr("UPDATE AVAILABLE"), m)
            Spacer(Modifier.height(u * 4))
            OptionListWindow(m, Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = u * 6, vertical = u * 2)) {
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                        GbaText(
                            tr("PokeDaisy {0} is out - you have {1}.", version, current),
                            OptionColors.label, OptionColors.labelShadow, m, maxLines = Int.MAX_VALUE,
                        )
                        if (notes.isNotEmpty()) {
                            Spacer(Modifier.height(u * 4))
                            MarkdownText(notes, m, small)
                        }
                    }
                    if (progress != null) {
                        Spacer(Modifier.height(u * 5))
                        GbaText(tr("DOWNLOADING… {0}%", (progress * 100).toInt()), OptionColors.label, OptionColors.labelShadow, m)
                        Spacer(Modifier.height(u * 3))
                        SetupProgressBar(progress, m)
                    } else if (error != null) {
                        Spacer(Modifier.height(u * 5))
                        GbaText(error, OptionColors.value, OptionColors.valueShadow, small, maxLines = Int.MAX_VALUE)
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(top = u * 6, bottom = u * 2),
                        horizontalArrangement = Arrangement.spacedBy(u * 4),
                    ) {
                        OptionButton(tr("LATER"), m, enabled = progress == null, modifier = Modifier.weight(1f), onClick = onLater)
                        OptionButton(tr("RELEASE PAGE"), m, modifier = Modifier.weight(1f), onClick = onReleasePage)
                        OptionButton(
                            tr("UPDATE"), m, emphasis = true, enabled = progress == null,
                            modifier = Modifier.weight(1f), onClick = onUpdate,
                        )
                    }
                }
            }
        }
    }
}
