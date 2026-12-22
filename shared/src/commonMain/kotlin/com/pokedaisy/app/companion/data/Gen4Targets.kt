package com.pokedaisy.app.companion.data

/**
 * A Gen 4 double battle's target screen (HeartGold / SoulSilver, Platinum, Origin HeartGold): the move it asks about and
 * the boxes it lights, which BATTLE BUTTONS' picker shows. The boxes are laid out as the battle is seen from behind the
 * player's side, whoever is choosing: [TARGET_FOE_LEFT] (the foes' second battler, [SnapshotView.battleOpponent]'s second),
 * [TARGET_FOE_RIGHT] (their first), [TARGET_PLAYER_LEFT], [TARGET_PLAYER_RIGHT] ([SnapshotView.battlePlayer]'s order). With
 * [together] one tap on any lit box takes them all (a move that hits several), else the player picks one.
 */
data class TargetScreen(val move: Int, val boxes: List<Int>, val together: Boolean)

const val TARGET_FOE_LEFT = 0
const val TARGET_FOE_RIGHT = 1
const val TARGET_PLAYER_LEFT = 2
const val TARGET_PLAYER_RIGHT = 3

/**
 * The boxes a retail Gen 4 game lights for a move of [range] (pret's RANGE_* bits, the cart's move record +8) when the
 * player's [asking] Pokémon (0 left, 1 right) chooses: each kind put in front of both games headless, on both Pokémon's
 * turns. Counter's and the random foe's (Outrage) light only the user's box; anything unknown is taken as one target.
 */
internal fun gen4TargetBoxes(range: Int, asking: Int): Pair<List<Int>, Boolean> {
    val self = TARGET_PLAYER_LEFT + asking
    val ally = TARGET_PLAYER_RIGHT - asking
    val foes = listOf(TARGET_FOE_LEFT, TARGET_FOE_RIGHT)
    val (boxes, together) = when (range) {
        RANGE_SINGLE_TARGET_SPECIAL, RANGE_RANDOM_OPPONENT, RANGE_USER -> listOf(self) to false
        RANGE_ADJACENT_OPPONENTS, RANGE_OPPONENT_SIDE -> foes to true
        RANGE_ALL_ADJACENT -> foes + ally to true
        RANGE_USER_SIDE -> listOf(self, ally) to true
        RANGE_FIELD -> foes + listOf(self, ally) to true
        RANGE_ALLY -> listOf(ally) to false
        RANGE_SINGLE_TARGET_USER_SIDE -> listOf(self, ally) to false
        else -> foes + ally to false
    }
    return boxes.sorted() to together
}

/**
 * [gen4TargetBoxes] for Origin HeartGold, whose move records say who a move hits in the newer games' numbering (byte 20):
 * 0 any one but the user, 1 the user or its partner, 2 the partner, 3 a foe, 4 everyone beside the user, 5 both foes,
 * 6 the user's side, 7 the user, 8 everyone, 9 a random foe, 10 the field, 11 the foes' side, 12 the user's side,
 * 13 Counter's kind. Its target screen lights them as HeartGold's would (each put in front of it headless), but for
 * Counter's, which lights all four; 3 and 6 weren't seen and are taken as their nearest kinds.
 */
internal fun originTargetBoxes(target: Int, asking: Int): Pair<List<Int>, Boolean> = when (target) {
    1 -> gen4TargetBoxes(RANGE_SINGLE_TARGET_USER_SIDE, asking)
    2 -> gen4TargetBoxes(RANGE_ALLY, asking)
    3 -> listOf(TARGET_FOE_LEFT, TARGET_FOE_RIGHT) to false
    4 -> gen4TargetBoxes(RANGE_ALL_ADJACENT, asking)
    5 -> gen4TargetBoxes(RANGE_ADJACENT_OPPONENTS, asking)
    6, 12 -> gen4TargetBoxes(RANGE_USER_SIDE, asking)
    7, 9 -> gen4TargetBoxes(RANGE_USER, asking)
    8, 10, 13 -> gen4TargetBoxes(RANGE_FIELD, asking)
    11 -> gen4TargetBoxes(RANGE_OPPONENT_SIDE, asking)
    else -> gen4TargetBoxes(RANGE_SINGLE_TARGET, asking)
}

/**
 * The target screen of a retail Gen 4 double battle, while it's up ([readGen4BattleInputAt] says so): the move is the asking
 * battler's in BattleContext's chosen moves ([Gen4Battle.offChosenMove]); [ranges] the cart's ([NdsArt.Names.moveRanges]).
 */
fun readGen4TargetScreen(r: MemoryReader, b: Gen4Battle, ranges: IntArray): TargetScreen? {
    val (battler, state) = readGen4BattleInputAt(r, b)
    if (state != BATTLE_INPUT_TARGET_SELECT) return null
    val bs = gen4BattleSystem(r, b) ?: return null
    val ctx = u32(r.readCoreMemory(bs + b.offBattleCtx, 4), 0)
    val move = u16(r.readCoreMemory(ctx + b.offChosenMove + battler * 2, 2), 0)
    val asking = if (battler == BATTLE_POS_PLAYER_RIGHT) 1 else 0
    val (boxes, together) = gen4TargetBoxes(ranges.getOrNull(move)?.takeIf { it >= 0 } ?: RANGE_SINGLE_TARGET, asking)
    return TargetScreen(move, boxes, together)
}

/**
 * Origin HeartGold's target screen, while it's up ([readManagedBattleInput]): the panel object keeps an entry a Pokémon
 * ([Gen4ManagedBattle.offPanelMoves], 12 bytes each, the left one's first) whose word holds the move it picked from bit 8
 * (headless, Tackle 0x2151, Acupressure 0x16F51); the asking one is the panel's Pokémon, as [readManagedBattle] finds it.
 */
fun readManagedTargetScreen(r: MemoryReader, b: Gen4ManagedBattle, targets: Map<Int, Int>): TargetScreen? {
    if (readManagedBattleInput(r, b) != BATTLE_INPUT_TARGET_SELECT) return null
    val mgr = u32(r.readCoreMemory(b.managerPtr, 4), 0)
    val panels = u32(r.readCoreMemory(mgr + b.offPanels, 4), 0)
    val mon = u32(r.readCoreMemory(panels + b.offPanelMon, 4), 0)
    val asking = if (mon != 0L && mon == u32(r.readCoreMemory(mgr + b.offPlayerObjs + 4, 4), 0)) 1 else 0
    val move = ((u32(r.readCoreMemory(panels + b.offPanelMoves + asking * 12, 4), 0) ushr 8) and 0xFFFF).toInt()
    val (boxes, together) = originTargetBoxes(targets[move] ?: 0, asking)
    return TargetScreen(move, boxes, together)
}

private fun u16(b: ByteArray, o: Int) = u16le(b, o)
private fun u32(b: ByteArray, o: Int) = u32le(b, o)

// pret's RANGE_* (include/constants/moves.h, in both Gen 4 decomps).
internal const val RANGE_SINGLE_TARGET = 0
internal const val RANGE_SINGLE_TARGET_SPECIAL = 1 shl 0
internal const val RANGE_RANDOM_OPPONENT = 1 shl 1
internal const val RANGE_ADJACENT_OPPONENTS = 1 shl 2
internal const val RANGE_ALL_ADJACENT = 1 shl 3
internal const val RANGE_USER = 1 shl 4
internal const val RANGE_USER_SIDE = 1 shl 5
internal const val RANGE_FIELD = 1 shl 6
internal const val RANGE_OPPONENT_SIDE = 1 shl 7
internal const val RANGE_ALLY = 1 shl 8
internal const val RANGE_SINGLE_TARGET_USER_SIDE = 1 shl 9
