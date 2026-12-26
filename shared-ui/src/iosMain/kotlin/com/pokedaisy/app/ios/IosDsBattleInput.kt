package com.pokedaisy.app.ios

import com.pokedaisy.app.NdsBattleTaps
import com.pokedaisy.app.companion.BattleInput
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.Gen4Battle
import com.pokedaisy.app.companion.data.InProcessReader
import com.pokedaisy.app.companion.data.MemoryReader
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.data.gen4ConfigFor
import com.pokedaisy.app.companion.data.Gen5Battle
import com.pokedaisy.app.companion.data.gen4SwitchSlot
import com.pokedaisy.app.companion.data.gen5ConfigFor
import com.pokedaisy.app.companion.data.gen5SwitchSlot
import com.pokedaisy.app.companion.data.blazeBlack
import com.pokedaisy.app.companion.data.isBw2
import com.pokedaisy.app.companion.data.isGen5
import com.pokedaisy.app.companion.data.isHgss
import com.pokedaisy.app.companion.data.originHeartGold
import com.pokedaisy.app.companion.data.renegadePlatinum

/** Gen 4 DS battle config supporting stylus party switches (HeartGold / SoulSilver and Platinum, matching Android's
 * PokeDaisyActivity.dsSwitchBattle). */
internal fun iosDsSwitchBattle(game: GameKind?): Gen4Battle? {
    if (!game.isHgss && game != GameKind.PLATINUM) return null
    if (game == GameKind.PLATINUM && renegadePlatinum) return null
    return gen4ConfigFor(game)?.takeIf { it.gen5Battle == null }?.battle?.takeIf { it.offBattleInput != 0 && !originHeartGold }
}

/** Black 2 / White 2's and their hacks', and Black / White's (matching Android's PokeDaisyActivity.dsSwitchBattle5). */
internal fun iosDsSwitchBattle5(game: GameKind?): Gen5Battle? {
    gen4ConfigFor(game)?.gen5Battle?.let { return it }
    if (!game.isGen5 || (!game.isBw2 && blazeBlack)) return null
    return gen5ConfigFor(game)?.battle?.takeIf { it.offView != 0 }
}

/**
 * iOS [BattleInput] backed by shared [NdsBattleTaps] for Gen 4 and Gen 5 DS battles, matching Android's
 * `PokeDaisyActivity.battleInput` (closes floating companion window on action != FIGHT, moves, and switches).
 */
internal fun createIosDsBattleInput(
    taps: NdsBattleTaps,
    audioSilent: () -> Boolean,
    snapshot: () -> SnapshotView,
    readTargetScreen: () -> com.pokedaisy.app.companion.data.TargetScreen? = { null },
    closeCompanionWindow: () -> Unit,
    reader: MemoryReader = InProcessReader,
): BattleInput = object : BattleInput {
    override val menuCursor: Int get() = -1
    override val busy: Boolean get() = taps.busy
    override val gameSilent: Boolean get() = audioSilent()
    // A single battle's alone, as Android's dsSwitchWorks: a double's party is the game's own screen.
    override val canSwitch: Boolean get() = taps.layout.partySlots != null && !snapshot().isDoubleBattle &&
        snapshot().game.let { iosDsSwitchBattle(it) != null || iosDsSwitchBattle5(it) != null }

    override fun selectAction(actionIndex: Int) {
        if (actionIndex != 0) closeCompanionWindow()
        taps.selectAction(actionIndex)
    }

    override fun selectMove(moveIndex: Int) {
        // A double battle asks who to hit next, on the companion: it stays the player's.
        if (!(doubles && snapshot().isDoubleBattle)) closeCompanionWindow()
        taps.selectMove(moveIndex)
    }

    override fun back() {
        taps.back()
    }

    override val doubles: Boolean get() = taps.layout.targets != null
    override val targetScreen: com.pokedaisy.app.companion.data.TargetScreen? get() = if (doubles) readTargetScreen() else null

    override fun selectTarget(box: Int) {
        closeCompanionWindow()
        taps.selectTarget(box)
    }

    override fun switchTo(personality: Long) = switchTo(personality, -1)

    override fun switchTo(personality: Long, slot: Int) {
        closeCompanionWindow()
        val game = snapshot().game
        val place = runCatching {
            iosDsSwitchBattle(game)?.let { gen4SwitchSlot(reader, it, personality, slot) }
                ?: iosDsSwitchBattle5(game)?.let { gen5SwitchSlot(reader, it, personality, slot) }
        }.getOrNull() ?: return
        taps.switchTo(place)
    }
}
