package com.pokedaisy.app.cloud

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.CloudSettingsPages
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.GbaText
import com.pokedaisy.app.companion.ui.GbaTextMetrics
import com.pokedaisy.app.companion.ui.OptionBadge
import com.pokedaisy.app.companion.ui.OptionButton
import com.pokedaisy.app.companion.ui.OptionColors
import com.pokedaisy.app.companion.ui.OptionListWindow
import com.pokedaisy.app.companion.ui.OptionOverlay
import com.pokedaisy.app.companion.ui.OptionTitleWindow
import com.pokedaisy.app.companion.ui.rememberGbaTextMetrics

/** "Checking your cloud save…" over the game while [Cloud.beforeLaunch] runs (a few seconds at most); SKIP plays now. */
@Composable
fun CloudChecking(m: GbaTextMetrics, onSkip: () -> Unit) {
    OptionOverlay(onDismiss = onSkip, modifier = Modifier.widthIn(max = 520.dp)) {
        Column {
            OptionTitleWindow(tk("CLOUD SYNC"), m)
            OptionListWindow(m, Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(m.u * 4), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    GbaText(tr("CHECKING YOUR CLOUD SAVE…"), OptionColors.label, OptionColors.labelShadow, m)
                    OptionButton(tk("SKIP"), m, onClick = onSkip)
                }
            }
        }
    }
}

/**
 * Both this device and the cloud changed the game since they last agreed (this device played offline, or hadn't
 * pulled): THIS DEVICE and THE CLOUD side by side, the one that looks further on tagged, and the player picks. The other
 * side is never lost: the cloud keeps it as a version (a local one for [CloudLimits.CONFLICT_DAYS] days), and a save
 * replaced here is backed up first. [first]: a device's first sync (or another account), no "since" to speak of.
 */
@Composable
fun CloudConflictWindow(
    title: String, local: SaveSummary?, head: CloudHead, first: Boolean, m: GbaTextMetrics,
    onLocal: () -> Unit, onCloud: () -> Unit, onLater: () -> Unit,
) {
    val small = rememberGbaTextMetrics(1f)
    val further = SyncPlanner.furtherSide(local, head.summary)
    OptionOverlay(onDismiss = onLater, modifier = Modifier.widthIn(max = 760.dp)) {
        Column {
            OptionTitleWindow(tk("WHICH SAVE?"), m)
            OptionListWindow(m, Modifier.fillMaxWidth()) {
                Column(Modifier.padding(m.u * 4), verticalArrangement = Arrangement.spacedBy(m.u * 4)) {
                    GbaText(
                        if (first) tr("{0} has a different save on this device than in the cloud.", title)
                        else tr("{0} was played here and on {1} since they last synced.", title, head.deviceName),
                        OptionColors.label, OptionColors.labelShadow, small, maxLines = 3,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(m.u * 4)) {
                        SaveCard(tk("THIS DEVICE"), local, null, further == SyncPlanner.Side.LOCAL, m, small, Modifier.weight(1f))
                        SaveCard(tr("CLOUD ({0})", head.deviceName.uppercase()), head.summary, head.updatedAt, further == SyncPlanner.Side.CLOUD, m, small, Modifier.weight(1f))
                    }
                    GbaText(tr("The one you don't pick is kept too: find it in CLOUD SYNC > CLOUD SAVES."),
                        OptionColors.muted, OptionColors.mutedShadow, small, maxLines = 2)
                    Choices(m,
                        Triple(tk("DECIDE LATER"), false, onLater),
                        Triple(tk("USE THIS DEVICE'S"), further == SyncPlanner.Side.LOCAL, onLocal),
                        Triple(tk("USE THE CLOUD'S"), further != SyncPlanner.Side.LOCAL, onCloud),
                    )
                }
            }
        }
    }
}

/** The save here looks older than the cloud's (an old state was loaded?): upload it anyway, or take the cloud's. */
@Composable
fun CloudRollbackWindow(
    local: SaveSummary?, head: CloudHead, m: GbaTextMetrics,
    onUpload: () -> Unit, onCloud: () -> Unit, onLater: () -> Unit,
) {
    val small = rememberGbaTextMetrics(1f)
    OptionOverlay(onDismiss = onLater, modifier = Modifier.widthIn(max = 760.dp)) {
        Column {
            OptionTitleWindow(tk("AN OLDER SAVE?"), m)
            OptionListWindow(m, Modifier.fillMaxWidth()) {
                Column(Modifier.padding(m.u * 4), verticalArrangement = Arrangement.spacedBy(m.u * 4)) {
                    GbaText(tr("The save on this device looks older than the cloud's, from {0}. Loading an old save state does that. Send it anyway?", head.deviceName),
                        OptionColors.label, OptionColors.labelShadow, small, maxLines = 4)
                    Row(horizontalArrangement = Arrangement.spacedBy(m.u * 4)) {
                        SaveCard(tk("THIS DEVICE"), local, null, false, m, small, Modifier.weight(1f))
                        SaveCard(tr("CLOUD ({0})", head.deviceName.uppercase()), head.summary, head.updatedAt, true, m, small, Modifier.weight(1f))
                    }
                    Choices(m,
                        Triple(tk("DECIDE LATER"), false, onLater),
                        Triple(tk("SEND IT ANYWAY"), false, onUpload),
                        Triple(tk("USE THE CLOUD'S"), true, onCloud),
                    )
                }
            }
        }
    }
}

/** The window's answers: side by side, or one under another where they wouldn't fit (a phone held upright). */
@Composable
private fun Choices(m: GbaTextMetrics, vararg choices: Triple<String, Boolean, () -> Unit>) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        val h = Modifier.height(m.rowHeight * 1.4f)
        if (maxWidth < 600.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(m.u * 3)) {
                for ((label, hot, go) in choices.reversed()) OptionButton(label, m, onClick = go, emphasis = hot, modifier = h.fillMaxWidth())
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(m.u * 4)) {
                for ((label, hot, go) in choices) OptionButton(label, m, onClick = go, emphasis = hot, modifier = h.weight(1f))
            }
        }
    }
}

/** One side of a conflict: who, how long played, badges, Pokédex, when. */
@Composable
private fun SaveCard(title: String, s: SaveSummary?, savedAt: Long?, further: Boolean, m: GbaTextMetrics, small: GbaTextMetrics, modifier: Modifier) {
    OptionListWindow(m, modifier, fill = OptionColors.well) {
        Column(Modifier.padding(m.u * 3), verticalArrangement = Arrangement.spacedBy(m.u)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(m.u * 2)) {
                GbaText(title, OptionColors.value, OptionColors.valueShadow, small)
                if (further) OptionBadge(tk("FURTHER"), small, fill = OptionColors.newBadge)
            }
            val lines = buildList {
                s?.trainer?.let { add(it) }
                CloudSettingsPages.playTime(s?.playMinutes)?.let { add(it) }
                s?.badges?.let { add(tr("{0} badges", it)) }
                s?.dexCaught?.let { add(tr("{0} caught", it)) }
                savedAt?.let { add(tr("Saved {0}", CloudSettingsPages.ago(it).lowercase())) }
                if (isEmpty()) add(tr("No details for this game"))
            }
            for (l in lines) GbaText(l, OptionColors.label, OptionColors.labelShadow, small)
        }
    }
}
