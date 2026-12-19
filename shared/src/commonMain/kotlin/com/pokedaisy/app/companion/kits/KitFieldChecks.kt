package com.pokedaisy.app.companion.kits

import com.pokedaisy.app.companion.data.FieldItemFns
import com.pokedaisy.app.companion.data.FlyFns
import com.pokedaisy.app.companion.data.PartyItemFns
import com.pokedaisy.app.companion.data.PcFns

/**
 * A kit's own PC anywhere / FLY / bag USE tables (`[config.fieldItems]`, docs/game-kits/README.md), checked as the kit is
 * read. The app runs none of their functions until each one's first 32 bytes have the CRC32 the table gives
 * (fieldItemCodeMatches, pcCodeMatches, flyCodeMatches: the same check the built-in tables pass on every game start). What
 * this adds is what makes that check whole for a table nobody here wrote:
 * - every function has its CRC (the built-in checks pair functions with CRCs and would skip an unpaired one);
 * - every function is in the cart's ROM, and every RAM address the app writes or reads through is in the GBA's work RAM;
 * - the numbers that index the game's tables (a special's index, item counts, the Fly list's length) stay small.
 * A kit that fails is refused with the table and the field, like any other line it gets wrong.
 */
object KitFieldChecks {
    private val ROM = 0x08000000L..0x09FFFFFFL
    private val EWRAM = 0x02000000L..0x0203FFFFL
    private val IWRAM = 0x03000000L..0x03007FFFL

    fun check(fns: FieldItemFns, where: String) {
        crcs(fns.functions, fns.codeCrcs, where)
        rom(fns.functions, "$where's functions")
        if (fns.items != 0L) inRange(fns.items, ROM, "$where.items")
        fns.party?.let { party(it, "$where.party") }
        fns.pc?.let { pc(it, "$where.pc") }
        fns.fly?.let { fly(it, "$where.fly") }
        fns.tm?.let { t ->
            crcs(t.functions, t.codeCrcs, "$where.tm")
            rom(t.functions, "$where.tm's functions")
            for ((n, a) in listOf("specialVarItemId" to t.specialVarItemId, "itemUseCb" to t.itemUseCb, "partyMenu" to t.partyMenu, "mainCallback2" to t.mainCallback2))
                inRange(a, EWRAM, "$where.tm.$n", IWRAM)
            if (t.itemUseType != 0L) inRange(t.itemUseType, EWRAM, "$where.tm.itemUseType", IWRAM)
            rom(listOf(t.bagReturn, t.overworld).filter { it != 0L }, "$where.tm")
            if (t.partyMenuSlotOff !in 0..255) throw KitError("`$where.tm.partyMenuSlotOff` is 0 to 255")
            if (t.firstTm !in 1..4095 || t.lastHm !in t.firstTm..t.firstTm + 255) throw KitError("`$where.tm`: firstTm to lastHm is at most 256 items")
            if (fns.party == null) throw KitError("`$where.tm` needs [$where.party] (the party it teaches)")
        }
        fns.flash?.let { f ->
            crcs(f.functions, f.codeCrcs, "$where.flash")
            rom(f.functions, "$where.flash's functions")
            for ((n, a) in listOf("menuFieldCallback" to f.menuFieldCallback, "postMenuFieldCallback" to f.postMenuFieldCallback, "partyMenuSlotId" to f.partyMenuSlotId, "mapHeader" to f.mapHeader))
                inRange(a, EWRAM, "$where.flash.$n", IWRAM)
            rom(listOf(f.badgeCheck, f.badgeFn).filter { it != 0L }, "$where.flash")
            // A badge rule of the kit's would be a call nothing checks: the app finds it itself (flashBadgeRule).
            if (f.badgeFn != 0L) throw KitError("`$where.flash.badgeFn` is the app's to find (give badgeCheck and its CRC)")
            if (f.fieldCallbacks.isEmpty() || f.fieldCallbacks.size > 4) throw KitError("`$where.flash.fieldCallbacks` has 1 to 4 functions")
            if (f.caveOff !in 0..255) throw KitError("`$where.flash.caveOff` is 0 to 255")
            if (fns.party == null) throw KitError("`$where.flash` needs [$where.party] (who knows the move)")
        }
        fns.tradeEvo?.let { t ->
            crcs(t.functions, t.codeCrcs, "$where.tradeEvo")
            rom(t.functions, "$where.tradeEvo's functions")
            inRange(t.afterEvolution, IWRAM, "$where.tradeEvo.afterEvolution", EWRAM)
            // Asking "would it evolve?" puts the Pokémon's bytes back after (TradeEvolution.kt's MON_SIZE).
            if (fns.party?.monStride != 100) throw KitError("`$where.tradeEvo` needs [$where.party] with 100-byte Pokémon")
        }
        fns.flight?.let { f ->
            crcs(f.functions, f.codeCrcs, "$where.flight")
            rom(f.functions, "$where.flight's functions")
        }
    }

    private fun party(p: PartyItemFns, where: String) {
        crcs(p.functions, p.codeCrcs, where)
        rom(p.functions, "$where's functions")
        inRange(p.party, EWRAM, "$where.party", IWRAM)            // Ruby / Sapphire keep the party in IWRAM
        inRange(p.partyCount, EWRAM, "$where.partyCount", IWRAM)
        inRange(p.scratch, EWRAM, "$where.scratch")
        if (p.itemCount !in 0..2048) throw KitError("`$where.itemCount` is 0 to 2048")
        if (p.monStride !in 80..128) throw KitError("`$where.monStride` is 80 to 128")
        rom(p.useFuncs.toList(), "$where.useFuncs")
    }

    private fun pc(p: PcFns, where: String) {
        if (p.nativeMenu != null) throw KitError("`$where` can't name a game's own PC menu (only the PC's special)")
        if (p.codeCrcs.size != 2) throw KitError("`$where.codeCrcs` has two CRCs: setupScript's and pcFn's")
        rom(listOf(p.setupScript, p.pcFn and 1L.inv(), p.specials), where)
        if (p.special !in 0..1023) throw KitError("`$where.special` is 0 to 1023")
        inRange(p.script, EWRAM, "$where.script")
        if (p.fieldLockFlag != 0L) inRange(p.fieldLockFlag, IWRAM, "$where.fieldLockFlag", EWRAM)
    }

    private fun fly(f: FlyFns, where: String) {
        crcs(f.functions, f.codeCrcs, where)
        rom(f.functions, "$where's functions")
        inRange(f.destinations, ROM, "$where.destinations")
        inRange(f.partyMenuSlotId, EWRAM, "$where.partyMenuSlotId", IWRAM)
        if (f.count !in 1..1024) throw KitError("`$where.count` is 1 to 1024")
        f.healWarp?.let { h -> inRange(h.saveBlock2Ptr, IWRAM, "$where.healWarp.saveBlock2Ptr", EWRAM) }
        f.withoutMove?.let { w ->
            rom(listOfNotNull(w.canLearn, w.checkBagHasItem.takeIf { it != 0L }), "$where.withoutMove")
        }
    }

    private fun crcs(functions: List<Long>, crcs: List<Long>, where: String) {
        if (functions.size != crcs.size) throw KitError(
            "`$where.codeCrcs` has ${crcs.size} CRCs for ${functions.size} functions: one each, in order (kit_check.py --crcs prints them)")
        crcs.firstOrNull { it !in 0L..0xFFFFFFFFL }?.let { throw KitError("`$where.codeCrcs` holds a number that isn't a CRC32") }
    }

    private fun rom(addresses: List<Long>, where: String) {
        addresses.firstOrNull { it !in ROM }?.let { throw KitError("$where: ${it.toString(16)} isn't in the cart's ROM") }
    }

    private fun inRange(a: Long, range: LongRange, where: String, or: LongRange? = null) {
        if (a !in range && (or == null || a !in or)) throw KitError(
            "`$where` (${a.toString(16)}) isn't in the ${if (range == ROM) "cart's ROM" else "GBA's work RAM"}")
    }
}
