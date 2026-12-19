package com.pokedaisy.app.companion

import com.pokedaisy.app.companion.data.isDsGame
import com.pokedaisy.app.companion.data.isN3ds
import com.pokedaisy.app.companion.data.isGen1
import com.pokedaisy.app.companion.data.isGen2

import com.pokedaisy.app.companion.i18n.tk

/**
 * The QUICK MENU's actions (companion.ui.QuickMenu, held open by the QUICK MENU hotkey, L3 by default), in the order it
 * shows them. Which ones it shows is the player's (SETTINGS > QUICK MENU, [com.pokedaisy.app.Prefs.quickMenuActions]);
 * one the running game can't do isn't offered at all (no PC code, a layout the BIKE / ROD register isn't known in), and one it
 * can't do right now shows dimmed, saying why.
 */
enum class QuickAction(val label: String) {
    PC(tk("PC")),
    /** The POKéMON CENTER's heal (companion.data.PokemonCenter): the whole party, with the nurse's jingle. */
    HEAL(tk("HEAL")),
    FLY(tk("FLY")),
    /** FREE FLIGHT (Flight.kt): up on the FLY bird, over anything, until LAND (or B). */
    FLIGHT(tk("TAKE OFF")),
    /** The field move, where a party Pokémon knows it: a dark cave lit (companion.data.Flash). */
    FLASH(tk("FLASH")),
    REPEL(tk("REPEL")),
    BIKE(tk("BIKE")),
    ROD(tk("ROD")),
    /** WILD ENCOUNTERS off, or back to what it was. */
    WILD(tk("WILD ENCOUNTERS")),
    SAVE_STATE(tk("SAVE STATE")),
    LOAD_STATE(tk("LOAD STATE")),
    FF(tk("FF")),
    /** Holding A mashes it (GbaInput.turboLatch), until a second tap switches it off; off again each time a game starts. */
    TURBO(tk("TURBO A")),
    /** A DS or 3DS game on one screen: its touch screen floating in, or away again (the TOUCH SCREEN hotkey's; a phone
     * has no L2). */
    TOUCH_SCREEN(tk("TOUCH SCREEN")),
    /** One screen: opens the companion (its window or side panel). */
    COMPANION(tk("COMPANION")),
    /** The game's own soft reset (the SOFT RESET hotkey's A + B + START + SELECT), asked first: a GBA or Game Boy game. */
    SOFT_RESET(tk("SOFT RESET")),
}

/** How the QUICK MENU lays its tiles out (SETTINGS > QUICK MENU > STYLE, [com.pokedaisy.app.Prefs.quickMenuStyle]): a tap
 * flips it. */
enum class QuickMenuStyle(val label: String) {
    /** The default. A circle, like a modern game's weapon wheel: the left stick points at a tile. */
    RING(tk("RING")),

    /** Rows of tiles: the D-pad steps through them. */
    GRID(tk("GRID")),
}

/** REPEL's kinds, weakest first: item id and the steps one lasts (the games' holdEffectParam, the same in every Gen 3 game;
 * a DS or 3DS game's own ids, [com.pokedaisy.app.companion.data.GEN4_REPEL_KINDS]). */
val REPEL_KINDS: List<Pair<Int, Int>>
    get() = when {
        com.pokedaisy.app.companion.data.activeGame.isDsGame || com.pokedaisy.app.companion.data.activeGame.isN3ds -> com.pokedaisy.app.companion.data.GEN4_REPEL_KINDS
        // The Game Boy games' own ids (Gen1ItemUse.kt / Gen2ItemUse.kt), used through their bag USE.
        com.pokedaisy.app.companion.data.activeGame.isGen1 -> GEN1_REPEL_KINDS
        com.pokedaisy.app.companion.data.activeGame.isGen2 -> GEN2_REPEL_KINDS
        // SoulGold renumbered its items (expansion): its own 114..116 (GitHub #242).
        com.pokedaisy.app.companion.data.activeGame == com.pokedaisy.app.companion.data.GameKind.SOULGOLD -> SOULGOLD_REPEL_KINDS
        else -> GBA_REPEL_KINDS
    }

private val GBA_REPEL_KINDS = listOf(86 to 100, 83 to 200, 84 to 250)
private val GEN1_REPEL_KINDS = com.pokedaisy.app.companion.data.Gen1ItemCalls.REPELS.toList()
private val GEN2_REPEL_KINDS = com.pokedaisy.app.companion.data.Gen2ItemCalls.REPELS.toList()
private val SOULGOLD_REPEL_KINDS = listOf(114 to 100, 115 to 200, 116 to 250)
