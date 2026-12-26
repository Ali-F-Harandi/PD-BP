package com.pokedaisy.app.companion.data

/**
 * The boxes Black, White and their sequels light on a double battle's target screen ([TargetScreen]'s numbers) for a move of
 * [target] (its record's byte 20, the same numbering as Origin HeartGold's: [originTargetBoxes]) when the player's [asking]
 * Pokémon (0 left, 1 right) chooses. Every kind, 0 to 13, put in front of Black 2 headless on both Pokémon's turns: Origin's
 * boxes but for Counter's kind (13), which lights the user alone here. Black lights the same (kinds 0, 3, 5, 6 and 13).
 */
internal fun gen5TargetBoxes(target: Int, asking: Int): Pair<List<Int>, Boolean> =
    if (target == 13) gen4TargetBoxes(RANGE_USER, asking) else originTargetBoxes(target, asking)

/**
 * The target screen of a Gen 5 double battle, while it's up ([readGen5BattleInputAt] says so): the move is in the asking
 * Pokémon's command ([Gen5Battle.offActions]); [targets] the cart's kinds by move ([NdsArt.Names.moveTargets]).
 */
fun readGen5TargetScreen(r: MemoryReader, b: Gen5Battle, targets: IntArray): TargetScreen? =
    readGen5TargetScreen(r, b) { move, asking -> gen5TargetBoxes(targets.getOrNull(move)?.takeIf { it >= 0 } ?: 0, asking) }

/** [readGen5TargetScreen] with a move's boxes from [boxesOf] (the move, the asking Pokémon): a Gen 4 game on this engine
 * keeps its moves' Gen 4 ranges ([gen4TargetBoxes]). */
internal fun readGen5TargetScreen(r: MemoryReader, b: Gen5Battle, boxesOf: (Int, Int) -> Pair<List<Int>, Boolean>): TargetScreen? {
    val (battler, state) = readGen5BattleInputAt(r, b)
    if (state != BATTLE_INPUT_TARGET_SELECT) return null
    val asking = if (battler == BATTLE_POS_PLAYER_RIGHT) 1 else 0
    val client = gen5Client(r, b) ?: return null
    val move = ((u32le(r.readCoreMemory(client + b.offActions + asking * 4, 4), 0) ushr 7) and 0xFFFF).toInt()
    val (boxes, together) = boxesOf(move, asking)
    return TargetScreen(move, boxes, together)
}

/** The battle's client 0, the player's; null outside a battle. */
private fun gen5Client(r: MemoryReader, b: Gen5Battle): Long? {
    fun p(a: Long) = u32le(r.readCoreMemory(a, 4), 0)
    fun main(a: Long) = a in 0x02000000L until 0x02400000L
    val main = p((gen5BattleProc(b, ::p) ?: return null) + b.offProcWork).takeIf(::main) ?: return null
    return p(main + b.offClient).takeIf(::main)
}
