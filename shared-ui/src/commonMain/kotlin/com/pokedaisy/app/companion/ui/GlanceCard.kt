package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.data.TrainerGlance
import com.pokedaisy.app.companion.i18n.groupedNumber
import com.pokedaisy.app.companion.i18n.tr

/**
 * The CARD tab for a game whose own trainer card isn't drawn (the DS and 3DS games): the trainer's facts as the
 * reader has them ([TrainerGlance]) in the menus' own windows - name, ID, money, play time, the Pokédex's counts and
 * the badges as pips (16 where the game has two regions', none where it has no badges).
 */
@Composable
fun GlanceCardScreen(snapshot: SnapshotView, trainer: TrainerGlance, modifier: Modifier = Modifier) {
    val m = rememberGbaTextMetrics()
    val small = rememberGbaTextMetrics(1f)
    val u = m.u
    val dex = snapshot.pokedex?.let { "${it.caught.size} / ${it.seen.size}" }
        ?: trainer.dexCaught?.let { c -> trainer.dexSeen?.let { "$c / $it" } ?: "$c" }
    Column(modifier.testTag("glance-card"), verticalArrangement = Arrangement.spacedBy(u * 2)) {
        OptionTitleWindow(tr("TRAINER"), m)
        OptionListWindow(m, Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth()) {
                if (trainer.name.isNotBlank()) CardLine(tr("NAME"), trainer.name, m)
                CardLine(tr("ID No."), trainer.trainerId.toString().padStart(5, '0'), m)
                snapshot.money?.let { CardLine(tr("MONEY"), groupedNumber(it), m) }
                CardLine(tr("PLAY TIME"), "${trainer.hours}:${trainer.minutes.toString().padStart(2, '0')}", m)
                dex?.let { CardLine(tr("POKéDEX"), it, m) }
                trainer.badges?.let { badges ->
                    Row(Modifier.fillMaxWidth().height(m.rowHeight).padding(horizontal = u * 4), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(0.42f)) { GbaText(tr("BADGES"), OptionColors.label, OptionColors.labelShadow, m) }
                        BadgePips(badges, small, Modifier.weight(0.58f).height(u * 7))
                    }
                }
            }
        }
    }
}

/** A fact of the card: the label in the menus' grey, the value in their red, as the OPTION rows read (nothing to tap). */
@Composable
private fun CardLine(label: String, value: String, m: GbaTextMetrics) {
    Row(Modifier.fillMaxWidth().height(m.rowHeight).padding(horizontal = m.u * 4), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(0.42f)) { GbaText(label, OptionColors.label, OptionColors.labelShadow, m) }
        Box(Modifier.weight(0.58f)) { GbaText(value, OptionColors.value, OptionColors.valueShadow, m) }
    }
}
