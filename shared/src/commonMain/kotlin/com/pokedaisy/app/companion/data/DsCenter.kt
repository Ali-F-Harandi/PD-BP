package com.pokedaisy.app.companion.data

/**
 * The POKéMON CENTER on the DS games (Platinum, HeartGold / SoulSilver, Black / White and their sequels, the retail carts):
 * the QUICK MENU's HEAL, the summary's HEAL THE PARTY and FORGET A MOVE, done in the party's own records in main RAM (the
 * save's Party in Gen 4's SaveData, Gen 5's save image), the way the game's own Party_HealAll / the Move Deleter leave
 * them: HP to the party fields' max, status 0, each move's PP to its max (the cart's move record's PP plus a fifth of it per
 * PP Up); FORGET moves the later moves, their PP and PP Ups up one and clears the last. Plain RAM writes, so every DS core
 * runs them (no job of `pk_nds_call`'s, which is melonDS's alone), between frames with the field free.
 *
 * A record's four blocks are encrypted with the checksum as the seed and its party fields with the personality ([gen4Crypt]).
 * The game decrypts one in place for every value it reads, adds the blocks up and marks the Pokémon a Bad Egg when they don't
 * match the checksum, then encrypts them again; the flags after the personality only say so for a longer edit. A frame ends in
 * the middle of that a third of the time on HeartGold's field (one slot in plaintext with the flags clear), and a record
 * written then fails the sum the game is halfway through: a Bad Egg, from a HEAL (Renegade Platinum, 2026-12-26). So only a
 * record at rest is written ([Open.atRest]: all of it encrypted, the flags clear), and the app waits for a frame where the
 * party is ([atRest]). Never write one in the form it was found in, as this did until 1.7.3 beta 1.
 */
private fun u8(b: ByteArray, o: Int) = b[o].toInt() and 0xFF
private fun u16(b: ByteArray, o: Int) = u16le(b, o)
private fun u32(b: ByteArray, o: Int) = u32le(b, o)

object DsCenter {
    /** MOVE_SURF: the same id on the DS. */
    private const val MOVE_SURF = 57

    /** The running game has it: a retail Gen 4 / Gen 5 cart the reader maps, whose moves' PP the cart gives ([DsMoveStats]). */
    fun supported(game: GameKind?): Boolean =
        game != null && !diamondPearl && (gen4ConfigFor(game) != null || gen5ConfigFor(game) != null) && DsMoveStats.known()

    /** Where the party is now: its first record's address, its count, the record size, Gen 5's or not; null before a save is up. */
    internal class Party(val records: Long, val count: Int, val size: Int, val gen5: Boolean)

    internal fun partyAt(game: GameKind?, read: (Long, Int) -> ByteArray): Party? = party(game, read)

    private fun party(game: GameKind?, read: (Long, Int) -> ByteArray): Party? {
        gen5ConfigFor(game)?.let { cfg ->
            val img = gen5Image(read, cfg)
            if (img < 0) return null
            val count = u32(read(img + cfg.partyOff, 8), 4).toInt().takeIf { it in 1..PARTY_SIZE } ?: return null
            return Party(img + cfg.partyOff + 8, count, GEN5_MON_SIZE, true)
        }
        val cfg = gen4ConfigFor(game) ?: return null
        val ptr = u32(read(cfg.saveDataPtr, 4), 0)
        if (ptr !in 0x02000000L until 0x023E0000L) return null
        val base = ptr + cfg.bodyOff + cfg.partyOff
        val count = u32(read(base, 8), 4).toInt().takeIf { it in 1..PARTY_SIZE } ?: return null
        return Party(base + 8, count, GEN4_MON_SIZE, false)
    }

    /** A record opened for editing: its blocks (plaintext, in their shuffled order) and party fields (plaintext). */
    internal class Open(val record: ByteArray, val blocks: ByteArray, val order: String, val party: ByteArray,
                        internal val blocksPlain: Boolean, internal val partyPlain: Boolean) {
        fun block(c: Char) = order.indexOf(c) * 32
        val isEgg get() = (u32(blocks, block('B') + 0x10) ushr 30) and 1L != 0L
        val personality get() = u32(record, 0)

        /** The game isn't in the middle of reading or changing it: the only time it may be written. */
        val atRest get() = !blocksPlain && !partyPlain && u16(record, 4) and 3 == 0

        /** The game marked it a Bad Egg (the flags' third bit), though its blocks add up ([open] read them). */
        val marked get() = u16(record, 4) and 4 != 0

        /** The record with the edited [blocks] / [party] put back, encrypted as it was. Only for a record [atRest]. */
        fun close(): ByteArray {
            var sum = 0
            for (i in 0 until 0x80 step 2) sum += u16(blocks, i)
            val checksum = sum and 0xFFFF
            val out = record.copyOf()
            out[6] = checksum.toByte(); out[7] = (checksum shr 8).toByte()
            (if (blocksPlain) blocks else gen4Crypt(blocks, 0, 0x80, checksum.toLong())).copyInto(out, 8)
            val partyLen = record.size - GEN4_BOX_SIZE
            val oldPlain = if (partyPlain) record.copyOfRange(GEN4_BOX_SIZE, record.size)
                else gen4Crypt(record, GEN4_BOX_SIZE, partyLen, personality)
            for (i in 0 until partyLen) {
                out[GEN4_BOX_SIZE + i] = (record[GEN4_BOX_SIZE + i].toInt() xor oldPlain[i].toInt() xor party[i].toInt()).toByte()
            }
            return out
        }

        /**
         * This record's Pokémon written in the form [slot]'s record was found in (its flags, plaintext or encrypted blocks and
         * party fields): what goes into [slot]'s place when two Pokémon trade slots.
         */
        fun closeAs(slot: Open): ByteArray {
            var sum = 0
            for (i in 0 until 0x80 step 2) sum += u16(blocks, i)
            val checksum = sum and 0xFFFF
            val out = record.copyOf()
            out[4] = slot.record[4]; out[5] = slot.record[5]
            out[6] = checksum.toByte(); out[7] = (checksum shr 8).toByte()
            (if (slot.blocksPlain) blocks else gen4Crypt(blocks, 0, 0x80, checksum.toLong())).copyInto(out, 8)
            (if (slot.partyPlain) party else gen4Crypt(party, 0, party.size, personality)).copyInto(out, GEN4_BOX_SIZE)
            return out
        }
    }

    /** One party record for the diagnostic log (no names, nothing of the player's): its personality, flags and checksum,
     * the form it's in and its species, or that it doesn't add up (the game's Bad Egg). */
    internal fun describe(record: ByteArray, gen5: Boolean): String {
        if (record.size < GEN4_BOX_SIZE + 0x14) return "short record"
        val head = "pid ${u32(record, 0).hex(8)} flags ${u16(record, 4).hex()} sum ${u16(record, 6).hex(4)}"
        val o = open(record, gen5) ?: return "$head: doesn't add up"
        val species = u16(o.blocks, o.block('A'))
        return "$head: species $species${if (o.isEgg) " egg" else ""}, blocks ${if (o.blocksPlain) "plain" else "encrypted"}, " +
            "party ${if (o.partyPlain) "plain" else "encrypted"}"
    }

    /** Every record of the party is at rest ([Open.atRest]): the frame to write one in. True without a party to wait for. */
    fun atRest(game: GameKind?, read: (Long, Int) -> ByteArray): Boolean = runCatching {
        val p = party(game, read) ?: return true
        val raw = read(p.records, p.count * p.size)
        (0 until p.count).all { s -> open(raw.copyOfRange(s * p.size, (s + 1) * p.size), p.gen5)?.atRest == true }
    }.getOrDefault(true)

    /**
     * [o] is a real Pokémon the game took for a Bad Egg (a write of ours under its sum, before 1.7.3 beta 2): marked, but its
     * blocks add up and hold a species and only moves the cart has. HEAL takes the mark off. A Pokémon whose data really is
     * damaged holds noise, and stays as it is.
     */
    internal fun wronglyMarked(o: Open, basePp: (Int) -> Int?): Boolean {
        if (!o.marked || u16(o.blocks, o.block('A')) !in 1..0x7FF) return false
        val moves = (0 until 4).map { u16(o.blocks, o.block('B') + it * 2) }
        return moves[0] != 0 && moves.all { it == 0 || (basePp(it) ?: 0) > 0 }
    }

    /** [record] opened the way [decodeGen4PartyMon] reads it; null when neither way adds up. */
    internal fun open(record: ByteArray, gen5: Boolean): Open? {
        if (record.size < GEN4_BOX_SIZE + 0x14) return null
        val personality = u32(record, 0)
        val flags = u16(record, 4)
        val checksum = u16(record, 6)
        fun sums(b: ByteArray): Boolean {
            var sum = 0
            for (i in 0 until 0x80 step 2) sum += u16(b, i)
            return sum and 0xFFFF == checksum
        }
        val plain = record.copyOfRange(8, 8 + 0x80)
        val (blocks, blocksPlain) = when {
            flags and 2 != 0 -> (plain.takeIf(::sums) ?: return null) to true
            else -> gen4Crypt(record, 8, 0x80, checksum.toLong()).takeIf(::sums)?.let { it to false }
                ?: (plain.takeIf(::sums) ?: return null) to true
        }
        val partyLen = record.size - GEN4_BOX_SIZE
        fun sane(p: ByteArray) = u8(p, 4) in 1..100 && u16(p, 8) in 1..999 && u16(p, 6) <= u16(p, 8) && dsStatusValid(u32(p, 0), gen5)
        val plainParty = record.copyOfRange(GEN4_BOX_SIZE, record.size)
        val (party, partyPlain) = when {
            flags and 1 != 0 -> (plainParty.takeIf(::sane) ?: return null) to true
            else -> gen4Crypt(record, GEN4_BOX_SIZE, partyLen, personality).takeIf(::sane)?.let { it to false }
                ?: (plainParty.takeIf(::sane) ?: return null) to true
        }
        val order = GEN4_BLOCK_ORDERS[(((personality ushr 13) and 0x1F) % 24).toInt()]
        return Open(record, blocks, order, party, blocksPlain, partyPlain)
    }

    /** A move's max PP: the cart's PP plus a fifth of it per PP Up (Pokemon_GetMaxPP); null where the cart's PP isn't known. */
    internal fun maxPp(move: Int, ppUps: Int, basePp: (Int) -> Int?): Int? {
        val base = basePp(move) ?: return null
        return base + base * ppUps.coerceIn(0, 3) / 5
    }

    /** [o] healed: HP to max, status cleared, every move's PP to its max. True when anything changed. */
    internal fun heal(o: Open, basePp: (Int) -> Int?): Boolean {
        if (o.isEgg) return false
        val before = o.blocks.copyOf() to o.party.copyOf()
        val b = o.block('B')
        for (i in 0 until 4) {
            val move = u16(o.blocks, b + i * 2)
            if (move == 0) continue
            maxPp(move, u8(o.blocks, b + 0x0C + i), basePp)?.let { o.blocks[b + 8 + i] = it.coerceAtMost(255).toByte() }
        }
        for (i in 0 until 4) o.party[i] = 0
        o.party[6] = o.party[8]; o.party[7] = o.party[9]
        return !(before.first.contentEquals(o.blocks) && before.second.contentEquals(o.party))
    }

    /** [o]'s move [index] forgotten: the moves after it, their PP and PP Ups, one up; the last cleared. */
    internal fun forget(o: Open, index: Int) {
        val b = o.block('B')
        for (field in intArrayOf(0, 8, 0x0C)) {
            val width = if (field == 0) 2 else 1
            for (i in index until 3) {
                for (k in 0 until width) o.blocks[b + field + i * width + k] = o.blocks[b + field + (i + 1) * width + k]
            }
            for (k in 0 until width) o.blocks[b + field + 3 * width + k] = 0
        }
    }

    private fun fieldFree(fieldBits: Int) = fieldBits and GameField.SCREEN != 0 &&
        fieldBits and (GameField.LOCKED or GameField.MENU or GameField.BATTLE) == 0

    /** [record] written at [at] and read back; what was there ([before]) put back when it didn't take. */
    internal fun put(calls: GameCalls, at: Long, record: ByteArray, before: ByteArray): Boolean {
        if (calls.write(at, record) && calls.read(at, record.size).contentEquals(record)) return true
        calls.write(at, before)
        return false
    }

    private fun basePp(id: Int): Int? = DsMoveStats.stats(id)?.pp

    /** HEAL THE PARTY. Emu thread, between frames. */
    fun heal(game: GameKind?, calls: GameCalls, fieldBits: Int, basePp: (Int) -> Int? = ::basePp): CenterResult = runCatching {
        if (!fieldFree(fieldBits)) return CenterResult.NOT_NOW
        DsMoveStats.load()
        val p = party(game, calls::read) ?: return CenterResult.FAILED
        val raw = calls.read(p.records, p.count * p.size)
        if (raw.size < p.count * p.size) return CenterResult.FAILED
        // Every record opened first: one that doesn't add up stops the whole heal before anything is written.
        val opened = (0 until p.count).map { s -> open(raw.copyOfRange(s * p.size, (s + 1) * p.size), p.gen5) ?: return CenterResult.FAILED }
        if (opened.any { !it.atRest }) return CenterResult.NOT_NOW
        for ((s, o) in opened.withIndex()) {
            val unmark = wronglyMarked(o, basePp)
            if (!heal(o, basePp) && !unmark) continue
            val record = o.close()
            if (unmark) record[4] = (record[4].toInt() and 4.inv()).toByte()
            if (!put(calls, p.records + s * p.size, record, raw.copyOfRange(s * p.size, (s + 1) * p.size))) return CenterResult.FAILED
        }
        CenterResult.OK
    }.getOrElse { CenterResult.FAILED }

    /**
     * RELEARN A MOVE: [move] (one of [relearnableMoves]' list, its cart PP [basePp]) back into slot [slot] ([personality]), in its
     * first empty move slot or over [forgetIndex] (still [forget]; never an HM's [hmMoves]), the way the game's Move Reminder leaves it: the
     * cart's PP, no PP Ups. Its screen is an overlay of the game's own the field can't open, so this is a RAM write. Emu thread.
     */
    fun relearn(game: GameKind?, calls: GameCalls, fieldBits: Int, slot: Int, personality: Long, move: Int, forgetIndex: Int,
                basePp: Int, hmMoves: Set<Int>, forget: Int = 0): CenterResult = runCatching {
        if (fieldBits and GameField.BATTLE != 0) return CenterResult.IN_BATTLE
        if (!fieldFree(fieldBits)) return CenterResult.NOT_NOW
        if (move <= 0 || basePp <= 0) return CenterResult.FAILED
        val p = party(game, calls::read) ?: return CenterResult.FAILED
        if (slot !in 0 until p.count) return CenterResult.PARTY_CHANGED
        val at = p.records + slot.toLong() * p.size
        val raw = calls.read(at, p.size)
        val o = open(raw, p.gen5) ?: return CenterResult.FAILED
        if (o.personality != personality) return CenterResult.PARTY_CHANGED
        if (o.isEgg) return CenterResult.EGG
        if (!o.atRest) return CenterResult.NOT_NOW
        if (!DsTm.teach(o, move, forgetIndex, basePp, hmMoves, forget)) return CenterResult.PARTY_CHANGED
        val record = o.close()
        if (!put(calls, at, record, raw)) return CenterResult.FAILED
        CenterResult.OK
    }.getOrElse { CenterResult.FAILED }

    /** A nickname's most characters: ten (five for a Japanese or Korean Pokémon, its language byte 1 / 8 at block A + 0x0F). */
    internal fun nicknameMax(o: Open): Int = when (u8(o.blocks, o.block('A') + 0x0F)) { 1, 8 -> 5; else -> 10 }

    /** [name] as block C's 22 bytes: Gen 4's character codes ([Gen4Text]) or Gen 5's UTF-16, the 0xFFFF end, zeroes after. */
    internal fun nameBytes(name: String, gen5: Boolean): ByteArray? {
        if (name.isEmpty() || name.length > 10) return null
        val codes = if (gen5) {
            if (Gen4Text.encode(name) == null) return null
            IntArray(name.length) { i -> when (name[i]) { '♂' -> 0x246D; '♀' -> 0x246E; else -> name[i].code } }
        } else Gen4Text.encode(name) ?: return null
        val out = ByteArray(22)
        codes.forEachIndexed { i, c -> out[i * 2] = c.toByte(); out[i * 2 + 1] = (c shr 8).toByte() }
        out[codes.size * 2] = 0xFF.toByte(); out[codes.size * 2 + 1] = 0xFF.toByte()
        return out
    }

    /** The trainer's ID word (TID | SID << 16) and name (8 u16s) as the save keeps them; null before a save is up. */
    private fun trainer(game: GameKind?, read: (Long, Int) -> ByteArray): Pair<Long, ByteArray>? {
        gen5ConfigFor(game)?.let { cfg ->
            val img = gen5Image(read, cfg)
            if (img < 0) return null
            val t = read(img + cfg.trainerOff, 0x18)
            return u32(t, 0x14) to t.copyOfRange(4, 0x14)
        }
        val cfg = gen4ConfigFor(game) ?: return null
        val ptr = u32(read(cfg.saveDataPtr, 4), 0)
        if (ptr !in 0x02000000L until 0x023E0000L) return null
        val t = read(ptr + cfg.bodyOff + cfg.trainerOff, 0x14)
        return u32(t, 0x10) to t.copyOfRange(0, 0x10)
    }

    /** Two names of 8 u16s the same up to their 0xFFFF end. */
    private fun sameName(a: ByteArray, b: ByteArray): Boolean {
        for (i in 0 until 8) {
            val x = u16(a, i * 2)
            if (x != u16(b, i * 2)) return false
            if (x == 0xFFFF) return true
        }
        return true
    }

    /**
     * NICKNAME: [name] written into slot [slot] ([personality])'s block C, its "nicknamed" bit (block B + 0x10's bit 31) set
     * unless the name is its species' own ([speciesName]). The Name Rater's rules: not an egg, not a Pokémon from a trade (its
     * OT's ID and name must be the trainer's). The game's naming screen is an overlay the field can't open, so the name is
     * typed on the companion. Emu thread, between frames with the field free.
     */
    fun nickname(game: GameKind?, calls: GameCalls, fieldBits: Int, slot: Int, personality: Long, name: String,
                 speciesName: String): CenterResult = runCatching {
        if (fieldBits and GameField.BATTLE != 0) return CenterResult.IN_BATTLE
        if (!fieldFree(fieldBits)) return CenterResult.NOT_NOW
        val p = party(game, calls::read) ?: return CenterResult.FAILED
        if (slot !in 0 until p.count) return CenterResult.PARTY_CHANGED
        val at = p.records + slot.toLong() * p.size
        val raw = calls.read(at, p.size)
        val o = open(raw, p.gen5) ?: return CenterResult.FAILED
        if (o.personality != personality) return CenterResult.PARTY_CHANGED
        if (o.isEgg) return CenterResult.EGG
        if (!o.atRest) return CenterResult.NOT_NOW
        val (id, trainerName) = trainer(game, calls::read) ?: return CenterResult.FAILED
        val d = o.block('D')
        if (u32(o.blocks, o.block('A') + 4) != id || !sameName(o.blocks.copyOfRange(d, d + 0x10), trainerName)) return CenterResult.TRADED
        if (name.length > nicknameMax(o)) return CenterResult.FAILED
        val bytes = nameBytes(name, p.gen5) ?: return CenterResult.FAILED
        bytes.copyInto(o.blocks, o.block('C'))
        val b = o.block('B') + 0x10
        val iv = (u32(o.blocks, b) and 0x7FFFFFFFL) or (if (name != speciesName) 1L shl 31 else 0L)
        for (k in 0 until 4) o.blocks[b + k] = (iv shr (8 * k)).toByte()
        val record = o.close()
        if (!put(calls, at, record, raw)) return CenterResult.FAILED
        CenterResult.OK
    }.getOrElse { CenterResult.FAILED }

    /** FORGET A MOVE: slot [slot] ([personality])'s move [moveIndex], which must still be [move]. Emu thread. */
    fun forget(game: GameKind?, calls: GameCalls, fieldBits: Int, slot: Int, personality: Long, moveIndex: Int, move: Int,
               hmFree: Boolean = false): CenterResult = runCatching {
        if (!fieldFree(fieldBits)) return CenterResult.NOT_NOW
        val p = party(game, calls::read) ?: return CenterResult.FAILED
        if (slot !in 0 until p.count || moveIndex !in 0 until 4 || move == 0) return CenterResult.PARTY_CHANGED
        val raw = calls.read(p.records, p.count * p.size)
        if (raw.size < p.count * p.size) return CenterResult.FAILED
        val opened = (0 until p.count).map { s -> open(raw.copyOfRange(s * p.size, (s + 1) * p.size), p.gen5) }
        val o = opened[slot] ?: return CenterResult.FAILED
        if (o.personality != personality) return CenterResult.PARTY_CHANGED
        if (o.isEgg) return CenterResult.EGG
        if (!o.atRest) return CenterResult.NOT_NOW
        val b = o.block('B')
        val moves = IntArray(4) { u16(o.blocks, b + it * 2) }
        if (moves[moveIndex] != move) return CenterResult.PARTY_CHANGED
        if (moves.count { it != 0 } <= 1) return CenterResult.LAST_MOVE
        if (move == MOVE_SURF && !hmFree) {
            val others = opened.withIndex().any { (s, m) ->
                s != slot && m != null && !m.isEgg && (0 until 4).any { u16(m.blocks, m.block('B') + it * 2) == MOVE_SURF }
            }
            if (!others) return CenterResult.LAST_SURFER
        }
        forget(o, moveIndex)
        if (!put(calls, p.records + slot * p.size, o.close(), raw.copyOfRange(slot * p.size, (slot + 1) * p.size))) return CenterResult.FAILED
        CenterResult.OK
    }.getOrElse { CenterResult.FAILED }
}
