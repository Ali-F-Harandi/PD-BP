package com.pokedaisy.app.companion

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.pokedaisy.app.companion.data.BATTLE_INPUT_ACTION_SELECT
import com.pokedaisy.app.companion.data.BATTLE_INPUT_MOVE_SELECT
import com.pokedaisy.app.companion.data.BATTLE_INPUT_NONE
import com.pokedaisy.app.companion.data.BATTLE_INPUT_PARTY_OPEN
import com.pokedaisy.app.companion.data.BATTLE_INPUT_TARGET_SELECT

/**
 * Two screens, a DS or 3DS game with the companion over its touch screen: the game's battle menu is on that touch screen,
 * so nobody sees what the D-pad does in it, and the companion's battle buttons were touch only (Discord, 1.7.2-beta.3: X
 * Legacy on a Retroid Pocket Duo). So the first D-pad press on one of the battle's menus gives the companion the buttons,
 * its cursor on them, and they're the game's again as the turn starts. Once used, they go down by themselves with the next
 * menu, until the player touches the companion or sends them back. Pure: the host moves the buttons. UI thread.
 */
class BattleButtons {
    /** The battle menu the companion's buttons stand for now ([LocalBattleMenu]), BATTLE_INPUT_NONE while they aren't up. */
    var menu = BATTLE_INPUT_NONE
    /** The buttons are down there for the battle (not by the COMPANION hotkey). Compose state. */
    var held by mutableStateOf(false)
        private set
    private var keyed = false
    /** The companion picks a double battle's target itself ([BattleInput.doubles]): that screen is one of its menus too.
     * Elsewhere (a 3DS game's) it's the game's own touch screen. */
    var targets = false
    private var shown = false

    /** The companion's buttons stood for the commands or the moves just before, so the target screen is its picker. With INFO
     * or another tab there instead, nobody could see who to hit: it's the game's touch screen, as without [targets]. */
    val picksTargets get() = targets && shown

    enum class Move { TAKE, RELEASE }

    /** A D-pad press in the game: true = it and what follows go to the companion. [reachable]: the host can send them. */
    fun press(reachable: Boolean): Boolean {
        if (held || !reachable || !mine(menu)) return false
        keyed = true
        held = true
        return true
    }

    /** The battle's menu as the game has it ([input]), on each change: what to do with the buttons. */
    fun sync(input: Int, reachable: Boolean): Move? {
        if (input == BATTLE_INPUT_ACTION_SELECT || input == BATTLE_INPUT_MOVE_SELECT) shown = menu != BATTLE_INPUT_NONE
        return when {
            held && !mine(input) -> { held = false; Move.RELEASE }
            !held && keyed && reachable && mine(input) && mine(menu) -> { held = true; Move.TAKE }
            else -> null
        }
    }

    /** The buttons went back to the game some other way: a pick ([byPlayer] false), or the player sending them back. */
    fun released(byPlayer: Boolean) {
        if (held && byPlayer) keyed = false
        held = false
    }

    /** A finger on the companion: the next menu waits for a D-pad press again. */
    fun touched() { if (!held) keyed = false }

    private fun mine(input: Int) = input in MENUS || targets && input == BATTLE_INPUT_TARGET_SELECT

    companion object {
        private val MENUS = setOf(BATTLE_INPUT_ACTION_SELECT, BATTLE_INPUT_MOVE_SELECT, BATTLE_INPUT_PARTY_OPEN)
    }
}

/** Told which of the battle's menus the companion's battle buttons stand for, as it changes (BATTLE_INPUT_NONE: they went
 * away). Only in a companion the game's buttons can reach. */
val LocalBattleMenu = staticCompositionLocalOf<((Int) -> Unit)?> { null }
