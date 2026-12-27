package com.pokedaisy.app.companion.data

/**
 * TMs and HMs used from the bag on the DS games (the retail carts [DsCenter.supported] knows): the move written into the
 * party record in main RAM the way the game's TM screen leaves it, so every DS core runs it. The game's own TM use goes
 * through the bag app and the party app, overlays the field can't call (docs/ROM_FEATURES.md's note 61), so it is done
 * here as [DsCenter]'s HEAL is: into the first empty move slot, or over the one the player picked when it knows four (never
 * an HM's move: the game won't forget one either), its PP the cart's PP with no PP Ups (the game's ResetMoveSlot).
 * A Gen 5 machine, which never runs out, gives no PP back: the new move has at most what the old one had left. Platinum and
 * HeartGold / SoulSilver use a TM up, but with REUSABLE TMS on (one out of the TM pocket, an empty slot moved to the end as the game's
 * bag does); Black / White and their sequels keep TMs; nobody uses an HM up.
 *
 * Which Pokémon can learn it is the cart's (the machines' compatibility bits, [MoveLearning.learners]); the write checks
 * again that the slot holds the same Pokémon and that it doesn't know the move.
 */
object DsTm {
    private fun fieldFree(fieldBits: Int) = fieldBits and GameField.SCREEN != 0 &&
        fieldBits and (GameField.LOCKED or GameField.MENU or GameField.BATTLE) == 0

    /** Gen 4 uses a TM up (not with REUSABLE TMS on: [reusable]); Gen 5 keeps them; an HM is never used up. */
    fun usedUp(gen5: Boolean, hm: Boolean, reusable: Boolean = false): Boolean = !gen5 && !hm && !reusable

    /**
     * The party pick for a machine teaching [move]: [able] says who the cart lets learn it (by slot). A Pokémon with four
     * moves picks the one it forgets ([PartyTarget.moves]: never an HM's [hmMoves]); one whose four are all HMs can't.
     */
    fun targets(party: List<MonView>, move: Int, able: (Int) -> Boolean, hmMoves: Set<Int>): PartyTargets =
        PartyTargets(ItemUseResult.USED, move = move, targets = party.take(PARTY_SIZE).mapIndexed { slot, m ->
            val known = m.moves.map { it.id }
            val full = known.count { it != 0 } >= 4
            val forget = if (full) (0 until 4).map { known.getOrElse(it) { 0 }.let { id -> id != 0 && id !in hmMoves } } else emptyList()
            PartyTarget(slot, m.personality, m.heldItemId, when {
                m.isEgg -> SlotVerdict.EGG
                move in known || !able(slot) -> SlotVerdict.NO_EFFECT
                full && forget.none { it } -> SlotVerdict.NO_EFFECT
                else -> SlotVerdict.OK
            }, forget)
        })

    /**
     * [move] taught to [o] over [moveIndex] (or into its first empty slot): its PP the cart's, no PP Ups. [forget]: the move the
     * player picked to lose, which must still be there (0 = not checked). [keepPp]: no more PP than the move it replaces had left
     * (a TM that never runs out would otherwise refill a Pokémon's PP for nothing). False = can't.
     */
    internal fun teach(o: DsCenter.Open, move: Int, moveIndex: Int, basePp: Int, hmMoves: Set<Int>, forget: Int = 0,
                       keepPp: Boolean = false): Boolean {
        val b = o.block('B')
        val moves = IntArray(4) { u16le(o.blocks, b + it * 2) }
        if (move in moves) return false
        val into = moves.indexOfFirst { it == 0 }.takeIf { it >= 0 } ?: moveIndex.takeIf { it in 0 until 4 } ?: return false
        if (moves[into] in hmMoves) return false
        if (moves[into] != 0 && forget != 0 && moves[into] != forget) return false
        val left = o.blocks[b + 8 + into].toInt() and 0xFF
        val pp = if (keepPp && moves[into] != 0) minOf(basePp, left) else basePp
        o.blocks[b + into * 2] = move.toByte()
        o.blocks[b + into * 2 + 1] = (move shr 8).toByte()
        o.blocks[b + 8 + into] = pp.coerceIn(0, 255).toByte()
        o.blocks[b + 0x0C + into] = 0
        return true
    }

    /** The bag's TM pocket: its address and slots ({ u16 item, u16 quantity }); null before a save is up. */
    internal fun tmPocket(game: GameKind?, read: (Long, Int) -> ByteArray): Pair<Long, Int>? {
        gen5ConfigFor(game)?.let { cfg ->
            val img = gen5Image(read, cfg)
            if (img < 0) return null
            val tm = cfg.savePockets.indexOf(POCKET_TM_HM).takeIf { it >= 0 } ?: return null
            return img + cfg.bagOff + cfg.pocketSizes.take(tm).sum() * 4L to cfg.pocketSizes[tm]
        }
        val cfg = gen4ConfigFor(game) ?: return null
        val ptr = u32le(read(cfg.saveDataPtr, 4), 0)
        if (ptr !in 0x02000000L until 0x023E0000L) return null
        // The Bag struct's pockets: items, key items, TMs / HMs, ...
        return ptr + cfg.bodyOff + cfg.bagOff + cfg.pocketSizes.take(2).sum() * 4L to cfg.pocketSizes[2]
    }

    /** Whether Boundless Black 2's player has its added machine [itemId] ([BoundlessBlack2.Build.ownedMachines]). */
    fun ownsAdded(read: (Long, Int) -> ByteArray, itemId: Int): Boolean {
        val build = BoundlessBlack2.data?.build ?: return false
        val i = itemId - BoundlessBlack2.FIRST_MACHINE_ITEM
        if (i < 0) return false
        val b = read(build.ownedMachines + i / 8, 1)
        return b.isNotEmpty() && (b[0].toInt() shr (i % 8)) and 1 != 0
    }

    /** [pocket] with one [itemId] taken out (an emptied slot to the end, the rest moved up); null = none in it. */
    internal fun takeOne(pocket: ByteArray, slots: Int, itemId: Int): ByteArray? {
        val slot = (0 until slots).firstOrNull { u16le(pocket, it * 4) == itemId && u16le(pocket, it * 4 + 2) > 0 } ?: return null
        val out = pocket.copyOf()
        val left = u16le(pocket, slot * 4 + 2) - 1
        if (left > 0) {
            out[slot * 4 + 2] = left.toByte()
            out[slot * 4 + 3] = (left shr 8).toByte()
        } else {
            pocket.copyInto(out, slot * 4, (slot + 1) * 4, slots * 4)
            for (i in (slots - 1) * 4 until slots * 4) out[i] = 0
        }
        return out
    }

    /**
     * TM / HM [itemId] (teaching [move], whose cart PP is [basePp]) used on [slot] ([personality]), forgetting [moveIndex]
     * when it knows four (still [forget]: the moves can change while the player picks). [reusable]: REUSABLE TMS is on. Emu
     * thread, between frames with the field free.
     */
    fun use(game: GameKind?, calls: GameCalls, fieldBits: Int, itemId: Int, move: Int, basePp: Int, hm: Boolean, hmMoves: Set<Int>,
            slot: Int, personality: Long, moveIndex: Int, forget: Int = 0, reusable: Boolean = false): ItemUseOutcome = runCatching {
        if (fieldBits and GameField.BATTLE != 0) return ItemUseOutcome(ItemUseResult.IN_BATTLE)
        if (!fieldFree(fieldBits)) return ItemUseOutcome(ItemUseResult.NOT_NOW)
        if (move <= 0 || basePp <= 0) return ItemUseOutcome(ItemUseResult.FAILED)
        val p = DsCenter.partyAt(game, calls::read) ?: return ItemUseOutcome(ItemUseResult.FAILED)
        if (slot !in 0 until p.count) return ItemUseOutcome(ItemUseResult.PARTY_CHANGED)
        val added = if (p.gen5 && boundlessBlack2) BoundlessBlack2.data?.shownMachine(itemId) else null
        val pocketAt: Long
        val pocket: ByteArray
        val left: ByteArray
        if (added != null) {
            // Boundless Black 2's added machines aren't in the TM pocket: a bit each ([BoundlessBlack2.Build.ownedMachines]), never
            // used up (Gen 5).
            if (!ownsAdded(calls::read, itemId)) return ItemUseOutcome(ItemUseResult.NONE_LEFT)
            pocketAt = 0L; pocket = ByteArray(0); left = pocket
        } else {
            val (at, slots) = tmPocket(game, calls::read) ?: return ItemUseOutcome(ItemUseResult.FAILED)
            pocketAt = at
            pocket = calls.read(pocketAt, slots * 4)
            left = takeOne(pocket, slots, itemId) ?: return ItemUseOutcome(ItemUseResult.NONE_LEFT)
        }
        val at = p.records + slot.toLong() * p.size
        val raw = calls.read(at, p.size)
        val o = DsCenter.open(raw, p.gen5) ?: return ItemUseOutcome(ItemUseResult.FAILED)
        if (o.personality != personality) return ItemUseOutcome(ItemUseResult.PARTY_CHANGED)
        if (o.isEgg) return ItemUseOutcome(ItemUseResult.NO_EFFECT)
        if (!o.atRest) return ItemUseOutcome(ItemUseResult.NOT_NOW)
        if (!teach(o, move, moveIndex, basePp, hmMoves, forget, keepPp = p.gen5)) return ItemUseOutcome(ItemUseResult.NO_EFFECT)
        val record = o.close()
        if (!calls.write(at, record) || !calls.read(at, p.size).contentEquals(record)) {
            calls.write(at, raw)
            return ItemUseOutcome(ItemUseResult.FAILED)
        }
        if (added == null && usedUp(p.gen5, hm, reusable) && !(calls.write(pocketAt, left) && calls.read(pocketAt, left.size).contentEquals(left))) {
            calls.write(pocketAt, pocket)
            calls.write(at, raw)
            return ItemUseOutcome(ItemUseResult.FAILED)
        }
        ItemUseOutcome(ItemUseResult.USED)
    }.getOrElse { ItemUseOutcome(ItemUseResult.FAILED) }
}
