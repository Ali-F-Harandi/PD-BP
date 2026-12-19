package com.pokedaisy.app.companion.data

/**
 * The POKéMON CENTER anywhere on the Game Boy (Red / Blue / Yellow, Gold / Silver / Crystal, the carts whose bag USE is
 * mapped: [GbBagUse]): HEAL THE PARTY and FORGET A MOVE as plain writes to the party's records, the way the DS games do
 * them. The game keeps nothing about the party anywhere else on the field (no checksum, no encryption), so its records
 * are all there is; the party reaches the save at the next in-game save, as after the nurse.
 *
 *  - HEAL: what the nurse's HealParty does to each Pokémon (pokered's engine/events/heal_party.asm, pokecrystal's
 *    HealPartyMon): the HP to the max HP, the status to 0, every move's PP to its max (the move's base PP from the cart's
 *    Moves table plus min(base / 5, 7) per PP Up, the PP Up bits kept). Gen 2 skips an EGG, as the game does.
 *  - FORGET: Gold / Silver / Crystal's Move Deleter (engine/events/move_deleter.asm): not an EGG, not its only move; the
 *    moves after it move up a place with their PP and the last one is emptied. The GBA's rule is kept too: not the party's
 *    last SURF while NO HMS NEEDED is off. Red / Blue / Yellow have no Move Deleter: the one way the game lets a move go
 *    (learning a new one) never lets an HM's move go (IsMoveHM), so FORGET keeps that rule there, unless NO HMS NEEDED is on.
 *
 * Only on the free field (the bag's PC check, [GbField.pcFree]). RELEARN and NICKNAME aren't offered: Gen 2's Name Rater
 * and either generation's naming screen run inside a script of their own, with no single routine to call from the field.
 */
class GbCenter(
    val partyCount: Long,
    val partyMons: Long,
    private val monSize: Int,
    private val hp: Int,
    private val maxHp: Int,
    private val status: Int,
    private val moves: Int,
    private val pp: Int,
    private val key: (ByteArray, Int) -> Long,
    /** Gen 2: an EGG in wPartySpecies (0xFD) is skipped by HEAL and refused by FORGET. */
    private val eggs: Boolean,
    /** Gen 1: an HM's move is never forgotten (IsMoveHM) while NO HMS NEEDED is off. */
    private val keepHms: Boolean,
    /** A move's max PP for its PP byte (base PP from the cart + the PP Ups'). */
    private val maxPp: (GameCalls, Int, Int) -> Int,
    /** After HEAL: the slots that had fainted. */
    private val revived: (GameCalls, List<Int>) -> Unit = { _, _ -> },
) {
    private fun u8(b: ByteArray, o: Int) = b[o].toInt() and 0xFF
    private fun be16(b: ByteArray, o: Int) = (u8(b, o) shl 8) or u8(b, o + 1)

    private class Party(val count: Int, val species: ByteArray, val mons: ByteArray)

    private fun party(g: GameCalls): Party {
        val count = u8(g.read(partyCount, 1), 0).coerceAtMost(PARTY_MAX)
        return Party(count, g.read(partyCount + 1, PARTY_MAX), g.read(partyMons, PARTY_MAX * monSize))
    }

    private fun egg(p: Party, slot: Int) = eggs && u8(p.species, slot) == EGG

    /** Slot [slot]'s record after HEAL ([p]'s, unchanged where nothing needed it); null = a move's base PP couldn't be read. */
    private fun healed(g: GameCalls, p: Party, slot: Int): ByteArray? {
        val o = slot * monSize
        val rec = p.mons.copyOfRange(o, o + monSize)
        if (egg(p, slot)) return rec
        val max = be16(rec, maxHp)
        rec[hp] = (max shr 8).toByte(); rec[hp + 1] = max.toByte()
        rec[status] = 0
        for (m in 0 until 4) {
            val move = u8(rec, moves + m)
            if (move == 0) continue
            val ppByte = u8(rec, pp + m)
            val full = maxPp(g, move, ppByte)
            if (full <= 0) return null
            rec[pp + m] = ((ppByte and PP_UP_MASK) or (full and PP_MASK)).toByte()
        }
        return rec
    }

    /** HEAL THE PARTY: every record worked out first (a base PP the cart can't give and nothing is written), then written
     * and read back. Emu thread, on the free field. */
    fun heal(g: GameCalls): CenterResult {
        val p = party(g)
        if (p.count == 0) return CenterResult.FAILED
        val out = (0 until p.count).map { healed(g, p, it) ?: return CenterResult.FAILED }
        for (slot in 0 until p.count) g.write(partyMons + slot * monSize, out[slot])
        val after = g.read(partyMons, p.count * monSize)
        if (!(0 until p.count).all { s -> after.copyOfRange(s * monSize, (s + 1) * monSize).contentEquals(out[s]) }) return CenterResult.FAILED
        val up = (0 until p.count).filter { !egg(p, it) && be16(p.mons, it * monSize + hp) == 0 }
        if (up.isNotEmpty()) revived(g, up)
        return CenterResult.OK
    }

    /** FORGET A MOVE: move [moveIndex] (0-3) of slot [slot] ([slotKey]), which must still be [move]. Emu thread, free field. */
    fun forget(g: GameCalls, slot: Int, slotKey: Long, moveIndex: Int, move: Int, hmFree: Boolean): CenterResult {
        val p = party(g)
        if (slot !in 0 until p.count || key(p.mons, slot * monSize) != slotKey) return CenterResult.PARTY_CHANGED
        if (egg(p, slot)) return CenterResult.EGG
        val o = slot * monSize
        val known = (0 until 4).map { u8(p.mons, o + moves + it) }
        if (moveIndex !in 0 until 4 || move == 0 || known[moveIndex] != move) return CenterResult.PARTY_CHANGED
        if (known.count { it != 0 } <= 1) return CenterResult.LAST_MOVE
        if (!hmFree && keepHms && move in GEN1_HM_MOVES) return CenterResult.HM_MOVE
        if (!hmFree && move == MOVE_SURF) {
            val others = (0 until p.count).filter { it != slot && !egg(p, it) }
                .any { s -> (0 until 4).any { u8(p.mons, s * monSize + moves + it) == MOVE_SURF } }
            if (!others) return CenterResult.LAST_SURFER
        }
        val rec = p.mons.copyOfRange(o, o + monSize)
        for (m in moveIndex until 3) {
            rec[moves + m] = rec[moves + m + 1]
            rec[pp + m] = rec[pp + m + 1]
        }
        rec[moves + 3] = 0
        rec[pp + 3] = 0
        g.write(partyMons + o, rec)
        return if (g.read(partyMons + o, monSize).contentEquals(rec)) CenterResult.OK else CenterResult.FAILED
    }

    companion object {
        private const val PARTY_MAX = 6
        private const val EGG = 0xFD
        private const val PP_MASK = 0x3F
        private const val PP_UP_MASK = 0xC0
        /** SURF: 0x39 in both generations. */
        const val MOVE_SURF = 0x39
        /** HM01-HM05's moves in Red / Blue / Yellow (HMMoves): CUT, FLY, SURF, STRENGTH, FLASH. */
        val GEN1_HM_MOVES = setOf(0x0F, 0x13, 0x39, 0x46, 0x94)

        /** Red / Blue / Yellow's party_struct (44 bytes): HP +1, status +4, moves +8, PP +0x1D, max HP +0x22. */
        fun gen1(partyCount: Long, revived: (GameCalls, List<Int>) -> Unit = { _, _ -> }, maxPp: (GameCalls, Int, Int) -> Int) = GbCenter(partyCount, partyCount + 8, 44,
            hp = 0x01, maxHp = 0x22, status = 0x04, moves = 0x08, pp = 0x1D, key = ::gen1MonKey, eggs = false, keepHms = true, maxPp = maxPp,
            revived = revived)

        /** Gold / Silver / Crystal's party_struct (48 bytes): moves +2, PP +0x17, status +0x20, HP +0x22, max HP +0x24. */
        fun gen2(partyCount: Long, partyMons: Long, maxPp: (GameCalls, Int, Int) -> Int) = GbCenter(partyCount, partyMons, 48,
            hp = 0x22, maxHp = 0x24, status = 0x20, moves = 0x02, pp = 0x17, key = ::gen2MonKey, eggs = true, keepHms = false, maxPp = maxPp)
    }
}
