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
    /** The game's own save, asked first ([GameSaveAction]): the original GBA and Game Boy games. */
    SAVE_GAME(tk("SAVE GAME")),
    /** Gold / Silver / Crystal's own weekday and time, picked from a list (companion.data.Gen2Clock). */
    CLOCK(tk("CLOCK")),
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
    /** The HUD over the game, shown or hidden (SETTINGS > HUD's switch). */
    HUD(tk("HUD")),
    /** The game's own soft reset (the SOFT RESET hotkey's A + B + START + SELECT), asked first: a GBA or Game Boy game. */
    SOFT_RESET(tk("SOFT RESET")),
    /** READ ALOUD's voice, on and off. */
    READ_ALOUD(tk("READ ALOUD")),
    /** What it said last, once more. */
    SAY_AGAIN(tk("SAY AGAIN"));

    /** Not one of a feature players can't see yet ([FlaggedFeatures]). */
    val shown: Boolean get() = (this != READ_ALOUD && this != SAY_AGAIN) || FlaggedFeatures.accessibility
}

/** How the QUICK MENU lays its tiles out (SETTINGS > QUICK MENU > STYLE, [com.pokedaisy.app.Prefs.quickMenuStyle]): a tap
 * flips it. */
enum class QuickMenuStyle(val label: String) {
    /** The default. A circle, like a modern game's weapon wheel: the left stick points at a tile. */
    RING(tk("RING")),

    /** Rows of tiles: the D-pad steps through them. */
    GRID(tk("GRID")),
}

/** The most tiles the RING takes: more and they get hard to tell apart and to point at (the user's call). The GRID takes them all. */
const val RING_MAX = 12

/** What the RING leaves out first when a game offers more than [RING_MAX]: what a hotkey or the game's own menu does as well. */
private val RING_LEAVES_OUT = listOf(
    // First: it came last, and takes no tile from a ring that was full.
    QuickAction.CLOCK, QuickAction.SOFT_RESET, QuickAction.TURBO, QuickAction.ROD, QuickAction.SAY_AGAIN, QuickAction.FLASH, QuickAction.FLIGHT, QuickAction.READ_ALOUD,
    QuickAction.BIKE, QuickAction.LOAD_STATE,
)

/** The RING's tiles out of [offered], in the menu's order: all of them up to [RING_MAX]. */
fun ringActions(offered: List<QuickAction>): List<QuickAction> {
    val over = offered.size - RING_MAX
    if (over <= 0) return offered
    val out = RING_LEAVES_OUT.filter { it in offered }.take(over).toSet()
    return offered.filter { it !in out }.take(RING_MAX)
}

/**
 * The QUICK MENU as it last came up on this device ([com.pokedaisy.app.Prefs.quickMenuRoom]), in pixels: one tile's size, the
 * gap between two and the room the RING may take, and what the game [offered]. SETTINGS knows from it when RING can't be had.
 */
data class QuickMenuRoom(val w: Int, val h: Int, val gap: Int, val limW: Int, val limH: Int, val offered: Set<QuickAction>) {
    fun encode() = listOf(w, h, gap, limW, limH).joinToString(",") + ";" + offered.joinToString(",") { it.name }

    companion object {
        fun decode(text: String?): QuickMenuRoom? {
            val (sizes, names) = text?.split(';')?.takeIf { it.size == 2 } ?: return null
            val n = sizes.split(',').mapNotNull { it.toIntOrNull() }.takeIf { it.size == 5 } ?: return null
            val offered = names.split(',').mapNotNull { s -> QuickAction.entries.firstOrNull { it.name == s } }.toSet()
            return QuickMenuRoom(n[0], n[1], n[2], n[3], n[4], offered)
        }
    }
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
