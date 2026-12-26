package com.pokedaisy.app.companion

/**
 * Bridge for the bottom-screen touch battle control: BattleControlsScreen asks to
 * select an action or move, and the emulator drives the real battle menu via
 * synthetic button presses (see EmulatorEngine/BattleInputController).
 * Implemented by PokeDaisyActivity so the companion module stays
 * independent of the emulator. See PLAN.md Phase 5.
 */
interface BattleInput {
    /** The game can't be heard right now (FF with a STEADY clip, or muted): a button that presses the game's own
     * button then makes the companion's click, since the game's select sound is silent too. */
    val gameSilent: Boolean get() = false

    /** True while a queued button sequence hasn't fully drained — the UI
     * should disable further taps while this is true. */
    val busy: Boolean

    /** Optional observable [busy] stream so UI screens don't need a 60 Hz frame-polling loop. */
    val busyFlow: kotlinx.coroutines.flow.StateFlow<Boolean>? get() = null

    /** The game's cursor in the open battle menu (the same numbers as [selectAction] / [selectMove]); -1 unknown. */
    val menuCursor: Int get() = -1

    /** HIDE BATTLE MENU is on: the game's own battle menus are off its screen and the companion's buttons are the menu. So
     * they show the game's cursor ([menuCursor]) from the moment it opens - the D-pad steers it round them - and FIGHT /
     * POKéMON press the game's own (its moves, its party screen) rather than opening ours over its action menu, so the
     * game is always on the menu the buttons show. */
    val menuOnCompanion: Boolean get() = false

    /** actionIndex: 0=FIGHT, 1=BAG, 2=POKEMON, 3=RUN. */
    fun selectAction(actionIndex: Int)

    /** moveIndex 0-3; opens the FIGHT menu first if it isn't already open. */
    fun selectMove(moveIndex: Int)

    /** Backs out of move-select to action-select (a single B press), or out of a double battle's target screen. */
    fun back()

    /** The buttons work in a double battle: the game's target screen is tapped through [selectTarget]. False = a double
     * battle hides them (the game's own menu is used). */
    val doubles: Boolean get() = false

    /** A double battle's target screen ([com.pokedaisy.app.companion.data.BATTLE_INPUT_TARGET_SELECT]): its box [box],
     * laid out as the battle is seen from behind the player's side - 0 the foe on the left (the foe's right-hand battler),
     * 1 the foe on the right, 2 the player's left Pokémon, 3 the player's right. */
    fun selectTarget(box: Int) {}

    /** The target screen up now: its move and the boxes it lights ([selectTarget]'s numbers); null = none up, or unknown. */
    val targetScreen: com.pokedaisy.app.companion.data.TargetScreen? get() = null

    /** LAST BALL: the ball [throwBall] would throw now (its icon and count on the button); null = no button (not a wild battle
     * with one foe and room for a catch, no ball in the bag, a game it can't throw in, or the option off). */
    val lastBall: com.pokedaisy.app.companion.data.ItemView? get() = null

    /** Throws [lastBall] from the action menu, without the bag. */
    fun throwBall() {}

    /** Whether [switchTo] works in this game (PokeDaisyActivity's switchAddrsFor knows it). */
    val canSwitch: Boolean get() = false

    /** Switches to the party mon with this personality ([com.pokedaisy.app.companion.data.MonView.personality]):
     * opens POKéMON if needed, steers the party menu's cursor to it and picks SHIFT. */
    fun switchTo(personality: Long) {}

    /** [switchTo] for the party mon at place [slot] of the companion's party too: a party can hold several
     * Pokémon with the same personality (a Ninjask and its Shedinja; on a DS / 3DS game also 0, ones made outside the
     * game), which only the place tells apart. */
    fun switchTo(personality: Long, slot: Int) = switchTo(personality)

    /** UNDO TURN: turns it can go back now (0 = no button); [undoTurn] goes one back. */
    val undoTurns: Int get() = 0
    fun undoTurn() {}
}
