package com.pokedaisy.app.companion.data

import kotlin.concurrent.Volatile

/**
 * Each move's own category (physical, special or status) in a game on pokeemerald-expansion, where the moves split the
 * later games' way rather than by type as in Gen 3. It's read once per game from the ROM's gMovesInfo (the config's
 * [NativeConfig.movesInfoBase] / [NativeConfig.movesInfoStride], a game kit's too): every entry keeps its type, category
 * and power in one u16 at +0x0A (type:5, category:2, power:9), the field the move tables were generated from. The read
 * is only kept when the types and powers there agree with the game's move table, so an address that's wrong for a
 * build (a config that inherits another build's) turns the numbers off rather than guessing.
 *
 * The same table says which damage formula to use ([formula]): an expansion game works damage out the later games' way.
 */
object MoveSplit {
    /** The running game's categories by move id (0 physical, 1 special, 2 status), or null: the Gen 3 split by type. */
    @Volatile
    var categories: ByteArray? = null
        private set

    /** The running game's (from the Poller, once per game; a CFRU game's from [CfruMoves]); null for a game without a split. */
    fun use(c: ByteArray?) {
        categories = c
    }

    /** How damage is worked out in the running game ([damageRange]). */
    val formula: DamageFormula get() = if (categories != null) DamageFormula.EXPANSION else DamageFormula.GEN3

    /** Move [id]'s kind from the table, or null when there's no table or the id is past it. */
    fun kind(id: Int): MoveKind? = when (categories?.getOrNull(id)?.toInt()) {
        0 -> MoveKind.PHYSICAL
        1 -> MoveKind.SPECIAL
        2 -> MoveKind.STATUS
        else -> null
    }

    /**
     * Reads the categories of [moves]' ids from gMovesInfo at [base] ([stride] bytes an entry): null when there's no
     * table ([base] 0), the read fails, or under 90% of the entries checked have the type and power [moves] has for
     * them (too few to check: under [MIN_CHECKED]). An entry that disagrees is left unknown ([kind] null).
     */
    fun read(reader: MemoryReader, base: Long, stride: Int, moves: Map<Int, MoveInfo>): ByteArray? {
        if (base <= 0L || stride < BITS_OFF + 2 || moves.isEmpty()) return null
        val count = (moves.keys.max() + 1).coerceAtMost(MAX_MOVES)
        val records = runCatching { reader.readCoreMemory(base, count * stride) }.getOrNull() ?: return null
        val out = ByteArray(count) { UNKNOWN }
        var checked = 0
        var agree = 0
        for ((id, info) in moves) {
            if (id !in 1 until count) continue
            val at = id * stride + BITS_OFF
            val bits = (records[at].toInt() and 0xFF) or ((records[at + 1].toInt() and 0xFF) shl 8)
            checked++
            // An entry whose type or power disagrees with the move table is left unknown: its category is no surer.
            if ((bits and 0x1F) != info.type || (bits ushr 7) != info.power) continue
            out[id] = ((bits ushr 5) and 3).toByte()
            agree++
        }
        return out.takeIf { checked >= MIN_CHECKED && agree * 10 >= checked * 9 }
    }

    private const val BITS_OFF = 0x0A
    private const val MAX_MOVES = 4096
    private const val MIN_CHECKED = 50
    private const val UNKNOWN: Byte = 3
}

/**
 * The games' damage formulas, as [damageRange] works them out.
 * - [GEN3]: Gen 3's own: the base, then the same-type bonus and the type matchup, the 85-100% roll last, every step
 *   rounded down.
 * - [EXPANSION]: pokeemerald-expansion's (the later games'): the base, then the roll, then the same-type bonus and
 *   the matchup, each a 4.12 fixed-point multiplier rounded half down (Heart and Soul 2.0.6's battle_util.c,
 *   DoMoveDamageCalcVars / ApplyModifiersAfterDmgRoll). The two can be a point of damage apart.
 */
enum class DamageFormula { GEN3, EXPANSION }
