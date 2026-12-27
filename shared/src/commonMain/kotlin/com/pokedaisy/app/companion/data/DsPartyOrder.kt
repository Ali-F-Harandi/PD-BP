package com.pokedaisy.app.companion.data

/**
 * The party's order and a Pokémon's moves' order on the DS games (the retail carts [DsCenter.supported] knows): the PARTY tab's
 * drag / the summary's SWITCH and the summary's move drag, done in the party's records in main RAM like [DsCenter]'s heal, so every
 * DS core runs them. A move moves with its PP and PP Ups (the game's own summary swaps them together); two Pokémon trade whole
 * records, on a frame where the game isn't reading either ([DsCenter.Open.atRest]: a record swapped in under a read of the old
 * one comes out scrambled). The Pokémon
 * walking behind the player there (the first that can fight) is picked as the field is built (FollowMon_ChangeMon), so a new
 * lead comes out after the next game menu or door.
 */
object DsPartyOrder {
    private fun fieldFree(fieldBits: Int) = fieldBits and GameField.SCREEN != 0 &&
        fieldBits and (GameField.LOCKED or GameField.MENU or GameField.BATTLE) == 0

    /** [slot] ([personality])'s move at [from] moved to [to], the moves between shifting. Emu thread, between frames. */
    fun reorderMoves(game: GameKind?, calls: GameCalls, fieldBits: Int, slot: Int, personality: Long, from: Int, to: Int): MoveOrderResult =
        runCatching {
            if (fieldBits and GameField.BATTLE != 0) return MoveOrderResult.IN_BATTLE
            if (!fieldFree(fieldBits)) return MoveOrderResult.NOT_NOW
            if (from !in 0 until 4 || to !in 0 until 4) return MoveOrderResult.FAILED
            val p = DsCenter.partyAt(game, calls::read) ?: return MoveOrderResult.FAILED
            if (slot !in 0 until p.count) return MoveOrderResult.CHANGED
            val at = p.records + slot.toLong() * p.size
            val raw = calls.read(at, p.size)
            val o = DsCenter.open(raw, p.gen5) ?: return MoveOrderResult.FAILED
            if (o.personality != personality) return MoveOrderResult.CHANGED
            if (o.isEgg) return MoveOrderResult.FAILED
            if (from == to) return MoveOrderResult.REORDERED
            if (!o.atRest) return MoveOrderResult.NOT_NOW
            if (!moveMove(o, from, to)) return MoveOrderResult.FAILED
            if (!DsCenter.put(calls, at, o.close(), raw)) return MoveOrderResult.FAILED
            MoveOrderResult.REORDERED
        }.getOrElse { MoveOrderResult.FAILED }

    /** [o]'s move [from] (its PP, PP Ups) moved to [to]; false when either place is empty. */
    internal fun moveMove(o: DsCenter.Open, from: Int, to: Int): Boolean {
        val b = o.block('B')
        val moves = IntArray(4) { u16le(o.blocks, b + it * 2) }
        if (moves[from] == 0 || moves[to] == 0) return false
        fun field(off: Int, width: Int) {
            val items = (0 until 4).map { i -> o.blocks.copyOfRange(b + off + i * width, b + off + (i + 1) * width) }.toMutableList()
            items.add(to, items.removeAt(from))
            items.forEachIndexed { i, bytes -> bytes.copyInto(o.blocks, b + off + i * width) }
        }
        field(0, 2)
        field(8, 1)
        field(0x0C, 1)
        return true
    }

    /** Party slots [a] ([personalityA]) and [b] ([personalityB]) trade places. Emu thread, between frames. */
    fun swap(game: GameKind?, calls: GameCalls, fieldBits: Int, a: Int, b: Int, personalityA: Long, personalityB: Long): PartySwapResult =
        runCatching {
            if (fieldBits and GameField.BATTLE != 0) return PartySwapResult.IN_BATTLE
            if (!fieldFree(fieldBits)) return PartySwapResult.NOT_NOW
            val p = DsCenter.partyAt(game, calls::read) ?: return PartySwapResult.FAILED
            if (a == b || a !in 0 until p.count || b !in 0 until p.count) return PartySwapResult.FAILED
            val atA = p.records + a.toLong() * p.size
            val atB = p.records + b.toLong() * p.size
            val rawA = calls.read(atA, p.size)
            val rawB = calls.read(atB, p.size)
            // Every swap goes into the diagnostic log, the records before and after (a Bad Egg after a SWITCH in
            // Boundless Black 2's Definitive Edition, PD-8T2968, left nothing to go on): with DsPartyWatch's line when a
            // slot stops adding up later, a report shows whether the swap wrote it bad or the game did afterwards.
            fun log(what: String) = Logs.i("DS party swap ($game, slots $a and $b of ${p.count}): $what", tag = DIAG_TAG)
            log("before: A ${DsCenter.describe(rawA, p.gen5)}; B ${DsCenter.describe(rawB, p.gen5)}")
            val oa = DsCenter.open(rawA, p.gen5) ?: return PartySwapResult.FAILED.also { log("refused: A doesn't open") }
            val ob = DsCenter.open(rawB, p.gen5) ?: return PartySwapResult.FAILED.also { log("refused: B doesn't open") }
            if (oa.personality != personalityA || ob.personality != personalityB) {
                log("refused: the party moved (asked ${personalityA.hex(8)} / ${personalityB.hex(8)})")
                return PartySwapResult.FAILED
            }
            if (!oa.atRest || !ob.atRest) return PartySwapResult.NOT_NOW.also { log("not now: the game is reading one") }
            val intoA = ob.closeAs(oa)
            val intoB = oa.closeAs(ob)
            val done = calls.write(atA, intoA) && calls.write(atB, intoB) &&
                calls.read(atA, p.size).contentEquals(intoA) && calls.read(atB, p.size).contentEquals(intoB)
            if (done) {
                DsPartyWatch.swapped()
                log("after: A ${DsCenter.describe(calls.read(atA, p.size), p.gen5)}; B ${DsCenter.describe(calls.read(atB, p.size), p.gen5)}")
                return PartySwapResult.SWAPPED
            }
            calls.write(atA, rawA)
            calls.write(atB, rawB)
            log("put back: the write didn't read back")
            PartySwapResult.FAILED
        }.getOrElse { Logs.w("DS party swap failed", it, tag = DIAG_TAG); PartySwapResult.FAILED }

    /** The diagnostic log's tag (the app keeps these lines in a bug report even where Android drops info lines). */
    internal const val DIAG_TAG = "pokedaisy/diag"
}
