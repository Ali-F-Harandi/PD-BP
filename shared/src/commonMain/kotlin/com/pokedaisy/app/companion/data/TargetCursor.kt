package com.pokedaisy.app.companion.data

/**
 * A Gen 3 game's target cursor (gMultiUsePlayerCursor): the battler a move will hit while the game asks "which one?" in
 * a double battle, found from the game's own code rather than a table. HandleInputChooseTarget (the config's
 * `handleInputChooseTarget`) loads it far more often than anything else in IWRAM - 8 times in Emerald, 9 in FireRed and
 * Ruby, against 2 or 3 for gMain and its neighbours - so the most loaded IWRAM word in its literal pools is the cursor,
 * when it leads clearly. Checked against the decomps' symbols (Emerald 0x03005D74, FireRed rev 1 0x03004FF4, Ruby rev 1
 * 0x03004344) and headless in an Emerald double battle: LEFT / RIGHT step it through the battlers the move can hit
 * (1 -> 0 -> 3 -> 1, the one choosing left out) and A takes the one it's on.
 */
object TargetCursor {
    /** How far into the handler its loads are looked for (Emerald's is 0x3D8 bytes long, FireRed's and Ruby's 0x3A0). */
    private const val SCAN_BYTES = 0x440
    /** The cursor's loads, at the least; and how many times the next one's it must have. */
    private const val MIN_LOADS = 5
    private const val LEAD = 2

    /** The cursor's address, or null when [handler]'s code doesn't show one plainly. [read] reads the bus (ROM included). */
    fun find(handler: Long, read: (Long, Int) -> ByteArray?): Long? {
        if (handler == 0L) return null
        val start = handler and 0xFFFFFFFEL
        if (start !in 0x08000000L until 0x0A000000L) return null
        // The pools sit after the code: read past the scanned code by a pool's reach (a Thumb `ldr rX, [pc]` reaches 1 KB on).
        val code = read(start, SCAN_BYTES + 0x400) ?: return null
        val counts = HashMap<Long, Int>()
        var i = 0
        while (i + 1 < SCAN_BYTES && i + 1 < code.size) {
            val h = (code[i].toInt() and 0xFF) or ((code[i + 1].toInt() and 0xFF) shl 8)
            if (h and 0xF800 == 0x4800) {
                val at = (((start + i + 4) and 0xFFFFFFFCL) + (h and 0xFF) * 4) - start
                if (at >= 0 && at + 4 <= code.size) {
                    val o = at.toInt()
                    val w = (code[o].toLong() and 0xFF) or ((code[o + 1].toLong() and 0xFF) shl 8) or
                        ((code[o + 2].toLong() and 0xFF) shl 16) or ((code[o + 3].toLong() and 0xFF) shl 24)
                    if (w in 0x03000000L until 0x03008000L) counts[w] = (counts[w] ?: 0) + 1
                }
            }
            i += 2
        }
        val ranked = counts.entries.sortedByDescending { it.value }
        val top = ranked.firstOrNull() ?: return null
        val next = ranked.getOrNull(1)?.value ?: 0
        return top.key.takeIf { top.value >= MIN_LOADS && top.value >= next * LEAD }
    }

    /**
     * The move table the target handler reads a move's target from (gBattleMoves: 12-byte records, the target at +6), out of
     * its own literal pools: the ROM word there whose record 1 reads as the first move's (power 40, accuracy 100, 35 PP), as
     * every Gen 3 engine with this table keeps it. Retail's handler loads it to ask whether the user may be picked; an
     * in-place hack repoints it there, and CFRU's handler loads it too. Null when no such word is in the handler.
     */
    fun moveTable(handler: Long, read: (Long, Int) -> ByteArray?): Long? {
        if (handler == 0L) return null
        val start = handler and 0xFFFFFFFEL
        if (start !in 0x08000000L until 0x0A000000L) return null
        val code = read(start, SCAN_BYTES + 0x400) ?: return null
        var i = 0
        while (i + 1 < SCAN_BYTES && i + 1 < code.size) {
            val h = (code[i].toInt() and 0xFF) or ((code[i + 1].toInt() and 0xFF) shl 8)
            if (h and 0xF800 == 0x4800) {
                val o = ((((start + i + 4) and 0xFFFFFFFCL) + (h and 0xFF) * 4) - start).toInt()
                if (o >= 0 && o + 4 <= code.size) {
                    val w = u32le(code, o)
                    if (w in 0x08000000L until 0x0A000000L && w and 3L == 0L) {
                        val r = read(w + MOVE_RECORD, MOVE_RECORD)
                        if (r != null && r.size >= 5 && (r[1].toInt() and 0xFF) == 40 && (r[3].toInt() and 0xFF) == 100 &&
                            (r[4].toInt() and 0xFF) == 35) return w
                    }
                }
            }
            i += 2
        }
        return null
    }

    /** gBattleMoves' record size and its target byte. */
    const val MOVE_RECORD = 12
    const val MOVE_TARGET_OFF = 6
}

/**
 * How a Gen 3 engine's target screen lights the battlers, by the move's target ([TargetCursor.moveTable]'s byte), each
 * measured headless: RIGHT stepped through every box the game's cursor reaches, for every target kind its moves use.
 * - [RETAIL]: the original games' HandleInputChooseTarget and the hacks that kept it (edited in place, or rebuilt from the
 *   same source): every battler on the field but the one choosing, and that one too for MOVE_TARGET_USER_OR_SELECTED (2),
 *   which the originals' moves never use but some hacks' do.
 * - [CFRU]: CFRU's own handler: the same for a one-target move, but its target 2 is "the user or its partner", the two of
 *   them alone.
 * Either way the screen opens only when the game opens it: the companion follows the game's state, never the move.
 */
enum class Gen3TargetRule { RETAIL, CFRU }

/** A Gen 3 game's double battles: its target screen's [handler], the [rule] it lights the boxes by, and its target cursor
 * where the handler's code doesn't show it ([cursor], else 0: [TargetCursor.find]). */
data class Gen3Doubles(val handler: Long, val rule: Gen3TargetRule, val cursor: Long = 0)

/**
 * The hacks whose double battles were played headless (ROM_FEATURES note 140; on their own saves, or a retail one an in-place hack loads), by their config itself
 * (never a copy or a base another build is made from): the target screen opened where the game opens it, RIGHT stepped the
 * game's cursor over exactly the boxes [gen3TargetScreen] lights, A hit the battler picked (its HP fell), and B on the second
 * Pokémon's menu went back to the first's.
 */
private val GEN3_DOUBLES_HACKS: List<Pair<NativeConfig, Gen3TargetRule>> by lazy {
    listOf(
        // Retail Ruby / Sapphire edited in place: their handlers byte for byte, the move table repointed in Light Platinum+.
        NATIVE_LIGHT_PLATINUM to Gen3TargetRule.RETAIL,
        NATIVE_LIGHT_PLATINUM_B to Gen3TargetRule.RETAIL,
        NATIVE_ROYAL_SAPPHIRE to Gen3TargetRule.RETAIL,
        // FireRed 1.0 edited in place (Elysium's second part: retail FireRed's save loads), its move table repointed; a move of
        // its own is MOVE_TARGET_USER_OR_SELECTED, whose screen walked all four.
        NATIVE_ELYSIUM_B to Gen3TargetRule.RETAIL,
        // FireRed's code at other addresses: the handlers instruction for instruction retail's, pool words and calls aside.
        NATIVE_FRLG_PLUS to Gen3TargetRule.RETAIL,
        // CFRU: its own handler and target cursor in the config.
        NATIVE_RHYTHM_V1_7_1 to Gen3TargetRule.CFRU,
    )
}

/** The engine rule [cfg]'s double battles were proven on, or null ([GEN3_DOUBLES_HACKS]). */
fun gen3DoublesRuleFor(cfg: NativeConfig): Gen3TargetRule? = GEN3_DOUBLES_HACKS.firstOrNull { it.first === cfg }?.second

/** MOVE_TARGET_USER_OR_SELECTED in every Gen 3 engine's gBattleMoves. */
const val GEN3_MOVE_TARGET_USER_OR_SELECTED = 2

/** The box ([TargetScreen]'s numbers) battler [battler] stands in: [playerIds] / [opponentIds] are
 * [SnapshotView.battlePlayerIds] / [SnapshotView.battleOpponentIds], so box and Pokémon agree as the target picker draws them
 * (the foes' first battler on the right). -1 = not on the field. */
fun gen3TargetBox(battler: Int, playerIds: List<Int>, opponentIds: List<Int>): Int = when (battler) {
    playerIds.getOrNull(0) -> TARGET_PLAYER_LEFT
    playerIds.getOrNull(1) -> TARGET_PLAYER_RIGHT
    opponentIds.getOrNull(0) -> TARGET_FOE_RIGHT
    opponentIds.getOrNull(1) -> TARGET_FOE_LEFT
    else -> -1
}

/** [gen3TargetBox] the other way: the battler in [box], or -1. */
fun gen3TargetBattler(box: Int, playerIds: List<Int>, opponentIds: List<Int>): Int = when (box) {
    TARGET_PLAYER_LEFT -> playerIds.getOrNull(0)
    TARGET_PLAYER_RIGHT -> playerIds.getOrNull(1)
    TARGET_FOE_RIGHT -> opponentIds.getOrNull(0)
    TARGET_FOE_LEFT -> opponentIds.getOrNull(1)
    else -> null
} ?: -1

/**
 * A Gen 3 double battle's target screen for move [move] chosen by battler [asking], [moveTarget] its target byte in the game's
 * move table and [rule] its engine's way ([Gen3TargetRule]). The original games open that screen for a one-target move alone
 * (HandleInputChooseMove: MOVE_TARGET_SELECTED, the only kind of their moves that asks; a move that hits both foes, everyone
 * or the user never does), and HandleInputChooseTarget's cursor steps over every battler on the field but the one choosing:
 * both foes and the partner, one of them a time; the chooser too for MOVE_TARGET_USER_OR_SELECTED, which CFRU keeps to the
 * player's own two. A fainted one is skipped there too, which the picker draws dark by itself.
 * Null = [asking] isn't on the player's side of the field.
 */
fun gen3TargetScreen(
    move: Int, asking: Int, playerIds: List<Int>, opponentIds: List<Int>,
    rule: Gen3TargetRule = Gen3TargetRule.RETAIL, moveTarget: Int = 0,
): TargetScreen? {
    val self = gen3TargetBox(asking, playerIds, opponentIds)
    if (self != TARGET_PLAYER_LEFT && self != TARGET_PLAYER_RIGHT) return null
    val userToo = moveTarget and GEN3_MOVE_TARGET_USER_OR_SELECTED != 0
    val all = (playerIds + opponentIds).map { gen3TargetBox(it, playerIds, opponentIds) }.filter { it >= 0 }
    val boxes = when {
        userToo && rule == Gen3TargetRule.CFRU -> all.filter { it == TARGET_PLAYER_LEFT || it == TARGET_PLAYER_RIGHT }
        userToo -> all
        else -> all.filter { it != self }
    }.sorted()
    return TargetScreen(move, boxes, together = false)
}
