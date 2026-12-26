package com.pokedaisy.app.companion.data

/**
 * INFINITE HP / PP's other half in a GBA game ([BuiltInCheats]): the battler's record in gPlayerParty. The battle works on
 * gBattleMons and hands each change to the party record as it's made (BtlController_EmitSetMonData); nothing is copied
 * back at the end, so refilling gBattleMons alone left the used PP and lost HP in the party once the battle was over
 * (seen headless on Heart and Soul v2.0.6: 32 -> 31 in both, only the battle's put back).
 *
 * Kept in step with 3ds/core/pd_snapshot.c's pd_party_refill.
 */
internal object PartyRefill {
    /** Bytes to write at an offset into the record. */
    class Patch(val off: Int, val bytes: ByteArray)

    private const val CHECKSUM = 0x1C
    private const val SUBSTRUCTS = 0x20
    private const val WORDS = 12
    /** A bit-packed struct's PP bytes (R.O.W.E.'s and Elite Redux's, [decodePartyMon]). */
    private const val PACKED_STRUCT_PP = 0x34

    private fun u16(b: ByteArray, o: Int) = (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)
    private fun bytes16(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte())
    private fun bytes32(v: Long) = ByteArray(4) { (v shr (8 * it)).toByte() }

    /**
     * The party slot of the battler [mon] (its gBattleMons record): the one with its moves and level, [index]
     * (gBattlerPartyIndexes, -1 = not known) first, else the only such one of its species. Null when none is or when two
     * are alike: a transformed battler's moves aren't its record's, and that record is left alone.
     */
    fun slot(party: ByteArray, stride: Int, cfg: NativeConfig, mon: ByteArray, index: Int): Int? {
        val b = cfg.battleMonLayout
        val moves = IntArray(NUM_MOVES) { u16(mon, b.moves + it * 2) and cfg.moveMask }
        if (moves.all { it == 0 }) return null
        val level = mon[b.level].toInt() and 0xFF
        val species = u16(mon, b.species) and b.speciesMask
        fun at(i: Int): Mon? = decodePartyMon(party, i * stride, cfg.partyMonLayout)?.takeIf { m ->
            m.level == level && (0 until NUM_MOVES).all { m.moves[it] and cfg.moveMask == moves[it] }
        }
        val slots = party.size / stride
        if (index in 0 until slots && at(index) != null) return index
        return (0 until slots).filter { i -> at(i)?.let { it.species and cfg.speciesMask == species } == true }.singleOrNull()
    }

    /**
     * What to write to put the record at [off] of [party] back to at least [pp] (null = leave its PP) and, with [hp], to its
     * full HP while it's above 0. Empty when there's nothing to do, or when the record can't be trusted right now: the game
     * decrypts a record in place while it reads it, and a frame can end in the middle of that. Then its checksum doesn't
     * match, and it's looked at again next frame.
     */
    fun patches(party: ByteArray, off: Int, cfg: NativeConfig, pp: IntArray?, hp: Boolean): List<Patch> = buildList {
        val l = cfg.partyMonLayout
        if (hp) {
            val word = u16(party, off + l.hp)
            val bits = (1 shl l.hpBits) - 1
            val max = u16(party, off + l.maxHp)
            if (word and bits in 1 until max && max <= bits) add(Patch(l.hp, bytes16((word and bits.inv()) or max)))
        }
        if (pp == null) return@buildList
        /**
         * The four PP fields of [old] ([bits] apart) raised to [pp], each under the game's [mask] (a bit above it is something
         * else's). As they are when one is above what the battle has: nothing keeps more there, so it isn't PP (the checksum is
         * a plain sum: a half-open record can match it).
         */
        fun raised(old: Long, bits: Int = 8, mask: Int = cfg.ppMask): Long {
            var out = old
            for (i in 0 until NUM_MOVES) {
                val have = (old shr (bits * i)).toInt() and mask
                val want = pp[i] and mask
                if (have > want) return old
                out = (out and (mask.toLong() shl (bits * i)).inv()) or (want.toLong() shl (bits * i))
            }
            return out
        }
        if (l.rowe || l.eliteRedux) {
            val old = u32le(party, off + PACKED_STRUCT_PP)
            raised(old).let { if (it != old) add(Patch(PACKED_STRUCT_PP, bytes32(it))) }
            return@buildList
        }
        val stored = u16(party, off + CHECKSUM)
        val personality = u32le(party, off)
        val otId = u32le(party, off + 4)
        val key = if (l.monomythKey) monomythKey(personality, otId) else personality xor otId
        var sum = 0
        for (i in 0 until WORDS) {
            val w = u32le(party, off + SUBSTRUCTS + i * 4) xor key
            sum = (sum + (w and 0xFFFF).toInt() + (w ushr 16).toInt()) and 0xFFFF
        }
        if (stored != 0 && sum == stored) {
            val at = SUBSTRUCTS + gen3SubstructOrder[(personality % 24).toInt()].indexOf(1) * 12 + 8
            val old = u32le(party, off + at) xor key
            val new = raised(old)
            if (new == old) return@buildList
            fun halves(w: Long) = (w and 0xFFFF).toInt() + (w ushr 16).toInt()
            add(Patch(at, bytes32(new xor key)))
            add(Patch(CHECKSUM, bytes16((sum - halves(old) + halves(new)) and 0xFFFF)))
            return@buildList
        }
        // A plaintext box: CFRU's keeps 0 for a checksum, SoulGold's and Quetzal's are structs of their own. Anything else
        // is an encrypted record caught half way.
        if (stored != 0 && l.plainBox == VANILLA_PARTY_MON.plainBox && l.size != SOULGOLD_PARTY_MON.size) return@buildList
        val at = l.plainBox + 0x0C + 8
        val old = u32le(party, off + at)
        val new = if (l.packedAttacks) raised(old, bits = 7, mask = 0x7F) else raised(old) // [plainAttacks]
        if (new != old) add(Patch(at, bytes32(new)))
    }
}
