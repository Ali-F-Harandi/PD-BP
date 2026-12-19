package com.pokedaisy.app.companion.data

/**
 * The battle menu (or the move / target pick) waits for the player: by then the game has loaded both sides' battlers.
 * Not BATTLE_INPUT_BUSY, which the readers give for the whole battle in between (the intro's texts included), nor the
 * party / bag screens, whose own state can outlast them.
 */
internal fun battleMenuWaits(state: Int): Boolean =
    state == BATTLE_INPUT_ACTION_SELECT || state == BATTLE_INPUT_MOVE_SELECT || state == BATTLE_INPUT_TARGET_SELECT

/**
 * The Game Boy games' battle structs (wBattleMon / wEnemyMon) keep the last battle's Pokémon until the new battle loads
 * its own: the game says it's in a battle well before that (a trainer's "wants to battle!" waits for A as long as the
 * player likes), and the BATTLE tab showed the last foe. No battler is shown until they're this battle's:
 *  - the battle menu waits for the player ([fresh]'s `menuUp`): by then the game has loaded both sides;
 *  - or, in a trainer battle, the foe is one of the trainer's party (species and level), which the game reads first;
 *  - or, in a wild battle, the foe isn't the one the last battle ended with (species, level, max HP and moves: the
 *    battle's start clears parts of the struct, so its bytes alone don't tell).
 * The player's battler must also be one of the party. Each reader keeps one of these.
 */
internal class StaleBattlers {
    private var wasInBattle = false
    /** The foe at the last in-battle sample, and the play time it was read at. */
    private var lastFoe: BattleMon? = null
    private var lastFoeAt = 0L
    /** What the battle started over: the last battle's final foe. */
    private var startFoe: BattleMon? = null
    private var startFoeAt = 0L
    private var fresh = false

    /** Forget everything (a game starting, a fixture loaded): nothing from before counts as the last battle. */
    fun reset() {
        wasInBattle = false; lastFoe = null; lastFoeAt = 0L; startFoe = null; startFoeAt = 0L; fresh = false
    }

    /**
     * Whether [mons] (by position) are this battle's. [trainerParty] is the trainer's party (null in a wild battle).
     * [frames] is the play time in frames: a foe equal to an earlier battle's counts as stale only if time has passed
     * since (a state loaded back, or a test reading the same fixture again, reads the same foe at the same time).
     */
    fun fresh(
        inBattle: Boolean, frames: Long, mons: List<BattleMon>, party: List<Mon>, trainerParty: List<Mon>?, menuUp: Boolean,
    ): Boolean {
        if (!inBattle) {
            wasInBattle = false
            fresh = false
            return true
        }
        val foe = mons[BATTLE_POS_OPPONENT_LEFT]
        if (!wasInBattle) {
            wasInBattle = true
            startFoe = lastFoe; startFoeAt = lastFoeAt
            fresh = false
        }
        if (foe.species != 0) { lastFoe = foe; lastFoeAt = frames }
        if (fresh) return true
        val player = mons[BATTLE_POS_PLAYER_LEFT]
        val playerOk = player.species == 0 || party.isEmpty() || party.any { it.species == player.species && it.level == player.level }
        val foeOk = foe.species != 0 && if (trainerParty != null && trainerParty.isNotEmpty()) {
            trainerParty.any { it.species == foe.species && it.level == foe.level }
        } else {
            val old = startFoe
            old == null || frames <= startFoeAt || !sameMon(old, foe)
        }
        fresh = menuUp || (foeOk && playerOk)
        return fresh
    }

    private fun sameMon(a: BattleMon, b: BattleMon) =
        a.species == b.species && a.level == b.level && a.maxHp == b.maxHp && a.moves.contentEquals(b.moves)
}

/** Both Game Boy readers' [StaleBattlers] back to nothing: from [resetNativeBagCache] (a game starting) and the tests'
 * fixture loads, so one game's or fixture's last battle never hides another's battlers. */
fun resetGbStaleBattlers() {
    gen1StaleBattlers.reset()
    gen2StaleBattlers.reset()
}
