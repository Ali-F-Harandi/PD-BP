package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pokedaisy.app.companion.BattleInput
import com.pokedaisy.app.companion.data.MonView
import com.pokedaisy.app.companion.data.MoveView
import com.pokedaisy.app.companion.data.TARGET_FOE_LEFT
import com.pokedaisy.app.companion.data.TARGET_FOE_RIGHT
import com.pokedaisy.app.companion.data.TARGET_PLAYER_LEFT
import com.pokedaisy.app.companion.data.TARGET_PLAYER_RIGHT
import com.pokedaisy.app.companion.data.TargetScreen
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.theme.AppColors
import com.pokedaisy.app.companion.ui.theme.pixelFontFamily

/**
 * A double battle's target screen, picked here: the four battlers in the game's own places (the foes on top, yours below),
 * the boxes the game lights for [move] pressable, each foe with the move's verdict on it. A move that hits several lights
 * them all and any one of them takes it, as in the game. CANCEL goes back to the moves.
 */
@Composable
internal fun TargetPicker(
    target: TargetScreen,
    /** [com.pokedaisy.app.companion.data.SnapshotView.battleOpponent]: the foes' first battler stands on the right. */
    foes: List<MonView?>,
    /** [com.pokedaisy.app.companion.data.SnapshotView.battlePlayer], left then right. */
    players: List<MonView?>,
    move: MoveView?,
    battleInput: BattleInput?,
    busy: Boolean,
    showHints: Boolean,
    /** Over BATTLE STYLE GEN 5's dark screen: the words over the boxes are light, as in DARK MODE. */
    onDark: Boolean = false,
) {
    CompanionBackHandler(enabled = battleInput != null && !busy) { battleInput?.back() }
    val tight = TextStyle(fontFamily = pixelFontFamily())
    val lightWords = onDark || com.pokedaisy.app.companion.ui.theme.DarkMode.on
    fun monAt(box: Int): MonView? = when (box) {
        TARGET_FOE_LEFT -> foes.getOrNull(1)
        TARGET_FOE_RIGHT -> foes.getOrNull(0)
        TARGET_PLAYER_LEFT -> players.getOrNull(0)
        else -> players.getOrNull(1)
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Which move is asking, and whether one tap takes every lit Pokémon.
        Row(Modifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically) {
            if (move != null) {
                TypeBadge(move.type, fontSize = 16.sp)
                Spacer(Modifier.width(8.dp))
                FittedText(move.name, if (lightWords) Color.White else AppColors.text, tight, maxSize = 30, minSize = 18, modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(12.dp))
            }
            FittedText(
                if (target.together) tr("HITS ALL LIT") else tr("PICK A TARGET"),
                if (lightWords) Color(0xFFC8C8D0) else AppColors.muted, tight, maxSize = 24, minSize = 14, modifier = Modifier.weight(1f),
            )
        }
        for (row in listOf(listOf(TARGET_FOE_LEFT, TARGET_FOE_RIGHT), listOf(TARGET_PLAYER_LEFT, TARGET_PLAYER_RIGHT))) {
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (box in row) {
                    val mon = monAt(box)
                    val foe = box == TARGET_FOE_LEFT || box == TARGET_FOE_RIGHT
                    // (A fainted one's box is dark in the game, whatever the move reaches.)
                    val lit = box in target.boxes && mon != null && mon.hp > 0
                    val first = lit && target.boxes.none { it < box && (monAt(it)?.hp ?: 0) > 0 }
                    PlatinumButton(
                        fill = if (foe) FightRed else TargetLilac, frame = if (foe) FightRedDark else TargetLilacDark,
                        modifier = Modifier.focusStart(first).weight(1f).fillMaxHeight(),
                        enabled = lit && battleInput != null && !busy, pressesGame = true, battleButton = true,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        onClick = { battleInput?.selectTarget(box) },
                    ) {
                        if (mon != null) TargetBox(mon, move.takeIf { foe && showHints && (move?.power ?: 0) > 0 }, tight)
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.Center) {
            PlatinumButton(
                fill = RunBlue, frame = RunBlueDark, modifier = Modifier.fillMaxWidth(0.6f).fillMaxHeight(),
                enabled = battleInput != null && !busy, pressesGame = true, battleButton = true,
                contentPadding = PaddingValues(0.dp), onClick = { battleInput?.back() },
            ) { ButtonLabel(tr("CANCEL"), 28.sp, outlined = true) }
        }
    }
}

/** One battler's box: its icon and name, and on a foe the move's verdict against it. */
@Composable
private fun TargetBox(mon: MonView, move: MoveView?, tight: TextStyle) {
    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        MonIcon(mon, size = 64.dp)
        Column(Modifier.weight(1f).padding(start = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FittedText(mon.name, Color.White, tight, maxSize = 28, minSize = 14)
            move?.vs?.firstOrNull { it.vsName == mon.name }?.let { v -> MultiplierChip(v.label, v.pct, fontSize = 22.sp) }
        }
    }
}

// The game's own boxes for the player's side (sampled off HeartGold's target screen).
private val TargetLilac = Color(0xFF9890C8)
private val TargetLilacDark = Color(0xFF5C5488)
