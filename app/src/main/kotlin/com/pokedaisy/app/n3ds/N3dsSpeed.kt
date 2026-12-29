package com.pokedaisy.app.n3ds

import com.pokedaisy.app.companion.data.BATTLE_INPUT_BAG_OPEN
import com.pokedaisy.app.companion.data.BATTLE_INPUT_PARTY_OPEN
import com.pokedaisy.app.companion.smartSlows

/**
 * A 3DS game's pace, Azahar's frame limit in percent: GAME SPEED's ([base]) with FF off, FF SPEED's ([ff]) while FF is on
 * or held, half while the slow-motion hold is down. FF MODE SMART ([smart]) puts FF back to [base] where the other games
 * do ([smartSlows]): while the battle waits for the player ([battleInput], [Gen6Reader.battleInput]'s BATTLE_INPUT_*), and
 * out of a battle on the game's menus and screens ([scene] MENU / SCREEN: the X menu, the party, the bag...).
 * With FF off, SCENE SPEEDS' BATTLE and MENU ([battle], [menu]: percent, 0 = GAME SPEED's) set the pace in a battle and on
 * the menus and screens (a battle's bag and party screens are MENU's, as in the other games).
 */
object N3dsSpeed {
    fun wanted(
        ffOn: Boolean, ffHeld: Boolean, slowHeld: Boolean, smart: Boolean,
        battleInput: Int, scene: Gen6Reader.Scene, base: Int, ff: Int,
        battle: Int = 0, menu: Int = 0,
    ): Int = when {
        slowHeld -> SLOW_PERCENT
        !ffOn && !ffHeld -> {
            val onMenu = scene == Gen6Reader.Scene.MENU || scene == Gen6Reader.Scene.SCREEN ||
                scene == Gen6Reader.Scene.BATTLE && (battleInput == BATTLE_INPUT_BAG_OPEN || battleInput == BATTLE_INPUT_PARTY_OPEN)
            when {
                onMenu && menu > 0 -> menu
                scene == Gen6Reader.Scene.BATTLE && !onMenu && battle > 0 -> battle
                else -> base
            }
        }
        smart && ff > base && smartSlows(battleInput, scene == Gen6Reader.Scene.MENU || scene == Gen6Reader.Scene.SCREEN, false) -> base
        else -> ff
    }

    /** SPEED ON SCREEN's speed for a frame limit of [percent]: from [uncapped] up it has no number. */
    fun shown(percent: Int, uncapped: Int): Float = if (percent >= uncapped) Float.POSITIVE_INFINITY else percent / 100f

    const val SLOW_PERCENT = 50
}
