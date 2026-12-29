package com.pokedaisy.app.companion.data

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * SoulGold's innate abilities: up to three fixed ones a species has beside the ability in its slot, all of them working at
 * once. Each comes in at its own level unless the game says otherwise ([InnateMode]).
 *
 * Read off v1.2.1: the species' three u16 ids at [off] (GetSpeciesInnate, 0x081F9998), the levels at 0x087DD8FC, the check
 * at 0x081F95E4 and the off switch at 0x0822AE3C. A game without a record of this ([SpeciesInfoDex.innates]) has none.
 */
data class InnateRules(
    val off: Int,
    val levels: List<Int>,
    /** The flag that turns them off outside the battle facilities (the Artifact of Order). */
    val offFlag: Int,
    /** The flag that brings all of them in at any level (the Artifact of Chaos). */
    val allFlag: Int,
    /** The flag that turns them off inside the battle facilities, where all of them work otherwise. */
    val facilityOffFlag: Int,
    /** The byte that isn't 0 in one kind of facility. */
    val facilityByte: Long,
)

/** One of a species' innates: its ability id, its name as the ROM has it and the level it comes in at. */
@Immutable
data class Innate(val id: Int, val name: String, val level: Int) {
    fun shown(): String = abilityText(name, id)

    /** Whether a Pokémon at [monLevel] has it working under [mode] (null = the game's switches aren't read: by level). */
    fun works(monLevel: Int, mode: InnateMode?): Boolean = when (mode) {
        InnateMode.OFF -> false
        InnateMode.ALL -> true
        InnateMode.LEVELS, null -> monLevel >= level
    }
}

/** What the game's own switches do to innates right now. */
enum class InnateMode { LEVELS, ALL, OFF }

object Innates {
    /** The running game's ([buildSnapshotView] sets it from each sample); null = none, or not read yet. */
    var mode: InnateMode? by mutableStateOf(null)

    /** The game's rule: a facility has a switch of its own, and everything works there but when that's set. */
    fun modeOf(rules: InnateRules, facility: Boolean, flag: (Int) -> Boolean): InnateMode = when {
        facility -> if (flag(rules.facilityOffFlag)) InnateMode.OFF else InnateMode.ALL
        flag(rules.offFlag) -> InnateMode.OFF
        flag(rules.allFlag) -> InnateMode.ALL
        else -> InnateMode.LEVELS
    }

    /** [modeOf] from the running game; null for a game with no innates (nothing is read) or before its save is in. */
    fun read(c: MemoryReader, cfg: NativeConfig, progress: SaveProgress?, inBattle: Boolean): InnateMode? {
        val rules = cfg.pokedex?.expansion?.innates ?: return null
        val flags = progress ?: return null
        return modeOf(rules, runCatching { inFacility(c, cfg, rules, inBattle) }.getOrDefault(false), flags::flag)
    }

    /**
     * The game's "in a battle facility" (0x081721E0 / 0x081702BC): a byte of its own, else the frontier's challenge state in
     * SaveBlock2, else the battle's own type. Its last case, two map checks between battles, isn't read: by level there.
     */
    private fun inFacility(c: MemoryReader, cfg: NativeConfig, rules: InnateRules, inBattle: Boolean): Boolean {
        if (c.readCoreMemory(rules.facilityByte, 1)[0].toInt() != 0) return true
        val b = c.readCoreMemory(Gfx.u32(c.readCoreMemory(cfg.saveBlock2Ptr, 4), 0) + FRONTIER_CHALLENGE, 2)
        val state = b[1].toInt() and 0xFF
        return when {
            state and 3 == 2 -> false
            inBattle -> Gfx.u32(c.readCoreMemory(cfg.battleTypeFlags, 4), 0) and FACILITY_BATTLES != 0L
            b[0].toInt() == 1 -> state and 4 == 0
            else -> false
        }
    }

    private const val FRONTIER_CHALLENGE = 0x87C
    private const val FACILITY_BATTLES = 0x3F0100L
}
