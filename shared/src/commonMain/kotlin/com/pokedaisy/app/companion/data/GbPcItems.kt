package com.pokedaisy.app.companion.data

/** What a move between the bag and the PC's item storage did. */
enum class PcItemResult {
    /** It moved. */
    MOVED,
    /** Not on the free field (a script, a menu, a text box): try again there. */
    NOT_NOW,
    IN_BATTLE,
    /** The bag (that pocket) has no room: the game's "no room" for a withdrawal. */
    PACK_FULL,
    /** The PC holds as many kinds as it can: the game's "no room" for a deposit. */
    PC_FULL,
    /** The item isn't where the companion saw it any more (the lists changed meanwhile). */
    CHANGED,
    FAILED,
}

/**
 * The PC's item storage on a Game Boy game, moved from the companion's BAG the PC's own way (Gen 2: [Gen2PcItems]; Gen 1:
 * [Gen1PcItems]). [stack] is which stack of the item it means, counted among that item's stacks in its list (the PC's,
 * or its bag pocket's), so a second stack of 99 moves from where it is.
 */
interface GbPcItems {
    fun codeMatches(rom: (Long, Int) -> ByteArray?): Boolean

    /** Items of bag [pocket] the PC takes in (the game's deposit menu lists them). */
    fun deposits(pocket: Int): Boolean

    /** [quantity] of [itemId] out of the PC into the bag. */
    fun withdraw(g: GameCalls, itemId: Int, quantity: Int, stack: Int): PcItemResult

    /** [quantity] of [itemId] (from bag pocket [pocket]) into the PC. */
    fun deposit(g: GameCalls, itemId: Int, quantity: Int, pocket: Int, stack: Int): PcItemResult
}

/** How a call into the game went: [REFUSED] = never set up (the game ran nothing), [DONE] = it ran and returned,
 * [STUCK] = set up but not back yet (it may still run). */
internal enum class GbRun { REFUSED, DONE, STUCK }

/** The bytes after a count: {item, quantity} pairs up to 0xFF, as (item, quantity). */
internal fun gbItemPairs(raw: ByteArray, max: Int): List<Pair<Int, Int>>? {
    val n = raw[0].toInt() and 0xFF
    if (n > max || 2 + 2 * n > raw.size || raw[1 + 2 * n].toInt() and 0xFF != 0xFF) return null
    return (0 until n).map { (raw[1 + 2 * it].toInt() and 0xFF) to (raw[2 + 2 * it].toInt() and 0xFF) }
}

/** The index in [pairs] of [itemId]'s [stack]-th stack, or -1. */
internal fun gbStackIndex(pairs: List<Pair<Int, Int>>, itemId: Int, stack: Int): Int {
    var seen = 0
    for ((i, p) in pairs.withIndex()) if (p.first == itemId) { if (seen == stack) return i; seen++ }
    return -1
}

/**
 * Crystal's and Gold / Silver's PC items, by pokecrystal's engine/events/pokecenter_pc.asm and engine/items/items.asm:
 *
 * - WITHDRAW: ReceiveItem on wNumItems (the bag: its own pocket by the item, PutItemInPocket / ReceiveKeyItem / ReceiveTMHM),
 *   and only when that took ("no room" otherwise) TossItem on wNumPCItems, wCurItemQuantity = the PC stack's index.
 * - DEPOSIT: ReceiveItem on wNumPCItems (refused at MAX_PC_ITEMS kinds), then TossItem on wNumItems (the item's pocket;
 *   wCurItemQuantity = the stack's index there, a key item's 0xFF: TossKeyItem would take whatever sits at that index).
 *   The game's deposit menu shows ITEMS, BALLS and KEY ITEMS here; TMs and HMs stay in the bag.
 *
 * Both are home functions in bank 0 ([Gen2ItemCalls.tossItem], ReceiveItem right after it in every cart: [receiveItem]),
 * called from the overworld loop ([GameCalls.gbCallAt]) with wCurItem / wItemQuantityChange written once the call is set
 * up, each one's result read back from the lists before the next runs. The PC's list is RAM, saved with the game.
 */
class Gen2PcItems(private val calls: Gen2ItemCalls, private val cfg: Gen2Config) : GbPcItems {
    /** ReceiveItem: TossItem's 19 bytes on (push hl / de / bc ... ret), in every Crystal, Gold and Silver cart. */
    private val receiveItem = calls.tossItem + TOSS_ITEM_SIZE
    private val curItemQuantity = calls.curItem + 1

    override fun codeMatches(rom: (Long, Int) -> ByteArray?): Boolean {
        if (cfg.numPcItems < 0 || !calls.codeMatches(rom)) return false
        val toss = rom(calls.tossItem.toLong(), TOSS_ITEM_SIZE) ?: return false
        val got = rom(receiveItem.toLong(), RECEIVE_HEAD.size) ?: return false
        // ReceiveItem: push bc; ldh a, [hROMBank]; push af; ld a, BANK(_ReceiveItem); rst Bankswitch; push hl; push de; call
        // - hROMBank and _ReceiveItem's bank as TossItem has them.
        val want = RECEIVE_HEAD.copyOf().also { it[2] = toss[4]; it[5] = toss[7] }
        return got.contentEquals(want)
    }

    override fun deposits(pocket: Int) = pocket == POCKET_ITEMS || pocket == POCKET_POKE_BALLS || pocket == POCKET_KEY_ITEMS

    private fun u8(g: GameCalls, addr: Long) = g.read(addr, 1)[0].toInt() and 0xFF
    private fun list(g: GameCalls, addr: Long, max: Int) = gbItemPairs(g.read(addr, 2 + 2 * max), max)
    private fun pcList(g: GameCalls) = list(g, cfg.numPcItems, cfg.pcItemsMax)

    /** How many [itemId] the bag holds, every pocket. */
    private fun inBag(g: GameCalls, itemId: Int): Int? {
        val items = list(g, cfg.numItems, cfg.itemsMax) ?: return null
        val balls = list(g, cfg.numBalls, cfg.ballsMax) ?: return null
        val keyRaw = g.read(cfg.numKeyItems, 2 + cfg.keyItemsMax)
        val nKeys = keyRaw[0].toInt() and 0xFF
        if (nKeys > cfg.keyItemsMax) return null
        val keys = (0 until nKeys).count { keyRaw[1 + it].toInt() and 0xFF == itemId }
        val tm = cfg.tmItems.indexOf(itemId).takeIf { it in 0 until GEN2_TMS_HMS }?.let { u8(g, cfg.tmsHms + it) } ?: 0
        return (items + balls).filter { it.first == itemId }.sumOf { it.second } + keys + tm
    }

    private fun inPc(g: GameCalls, itemId: Int) = pcList(g)?.filter { it.first == itemId }?.sumOf { it.second }

    /** [fn] on list [hl], wCurItem = [itemId], wItemQuantityChange = [quantity], wCurItemQuantity = [index]: [GbRun.DONE] once
     * the loop comes by again (the call has returned). */
    private fun run(g: GameCalls, fn: Int, hl: Long, itemId: Int, quantity: Int, index: Int): GbRun {
        if (!g.gbCallAt(calls.at, fn, 0, 0, (hl and 0xFFFF).toInt())) return GbRun.REFUSED
        g.write(calls.curItem, byteArrayOf(itemId.toByte(), index.toByte()))
        g.write(calls.quantityChange, byteArrayOf(quantity.toByte()))
        return if ((0 until SETTLE_TRIES).any { g.gbCallAt(calls.at, SETTLE, 0, 0, 0) }) GbRun.DONE else GbRun.STUCK
    }

    /** The index of a stack of [itemId] holding [quantity] or more in the bag pocket it sits in, else past every stack
     * (RemoveItemFromPocket then finds it itself; TossKeyItem / TossTMHM go by the item). */
    private fun bagIndex(g: GameCalls, itemId: Int, quantity: Int): Int {
        for ((addr, max) in listOf(cfg.numItems to cfg.itemsMax, cfg.numBalls to cfg.ballsMax)) {
            val l = list(g, addr, max) ?: continue
            val i = l.indexOfFirst { it.first == itemId && it.second >= quantity }
            if (i >= 0) return i
        }
        return KEY_ITEM_SEARCH
    }

    /**
     * The second half of a move didn't take ([second]: the source still holds it, the game ran nothing or turned it down):
     * the half that did is taken back, TossItem on [hl] (the list that was given it), so the item is never in both. True
     * when it's back as it was ([countNow] = [before]).
     */
    private fun undo(g: GameCalls, second: GbRun, sourceUnchanged: Boolean, hl: Long, itemId: Int, quantity: Int, index: Int,
                     countNow: () -> Int?, before: Int): Boolean {
        if (second == GbRun.STUCK || !sourceUnchanged) return false
        return run(g, calls.tossItem, hl, itemId, quantity, index) == GbRun.DONE && countNow() == before
    }

    override fun withdraw(g: GameCalls, itemId: Int, quantity: Int, stack: Int): PcItemResult {
        val pc = pcList(g) ?: return PcItemResult.FAILED
        val at = gbStackIndex(pc, itemId, stack)
        if (at < 0 || quantity !in 1..pc[at].second) return PcItemResult.CHANGED
        val bagBefore = inBag(g, itemId) ?: return PcItemResult.FAILED
        val pcBefore = inPc(g, itemId) ?: return PcItemResult.FAILED
        if (run(g, receiveItem, cfg.numItems, itemId, quantity, at) != GbRun.DONE) return PcItemResult.NOT_NOW
        val bagAfter = inBag(g, itemId) ?: return PcItemResult.FAILED
        if (bagAfter == bagBefore) return PcItemResult.PACK_FULL
        if (bagAfter != bagBefore + quantity) return PcItemResult.FAILED
        // The bag has it: the PC lets go of it (the game does this right away too, no frame between).
        val second = run(g, calls.tossItem, cfg.numPcItems, itemId, quantity, at)
        val pcAfter = inPc(g, itemId)
        if (second == GbRun.DONE && pcAfter == pcBefore - quantity) return PcItemResult.MOVED
        return if (undo(g, second, pcAfter == pcBefore, cfg.numItems, itemId, quantity, bagIndex(g, itemId, quantity),
                { inBag(g, itemId) }, bagBefore)) PcItemResult.NOT_NOW else PcItemResult.FAILED
    }

    override fun deposit(g: GameCalls, itemId: Int, quantity: Int, pocket: Int, stack: Int): PcItemResult {
        if (!deposits(pocket) || quantity < 1) return PcItemResult.FAILED
        val index = when (pocket) {
            POCKET_KEY_ITEMS -> if (quantity != 1) return PcItemResult.FAILED else KEY_ITEM_SEARCH
            else -> {
                val list = list(g, if (pocket == POCKET_POKE_BALLS) cfg.numBalls else cfg.numItems,
                    if (pocket == POCKET_POKE_BALLS) cfg.ballsMax else cfg.itemsMax) ?: return PcItemResult.FAILED
                val at = gbStackIndex(list, itemId, stack)
                if (at < 0 || quantity > list[at].second) return PcItemResult.CHANGED
                at
            }
        }
        val bagBefore = inBag(g, itemId) ?: return PcItemResult.FAILED
        if (bagBefore < quantity) return PcItemResult.CHANGED
        val pcBefore = inPc(g, itemId) ?: return PcItemResult.FAILED
        if (run(g, receiveItem, cfg.numPcItems, itemId, quantity, index) != GbRun.DONE) return PcItemResult.NOT_NOW
        val pcAfter = inPc(g, itemId) ?: return PcItemResult.FAILED
        if (pcAfter == pcBefore) return PcItemResult.PC_FULL
        if (pcAfter != pcBefore + quantity) return PcItemResult.FAILED
        val second = run(g, calls.tossItem, cfg.numItems, itemId, quantity, index)
        val bagAfter = inBag(g, itemId)
        if (second == GbRun.DONE && bagAfter == bagBefore - quantity) return PcItemResult.MOVED
        val pcAt = pcList(g)?.indexOfFirst { it.first == itemId && it.second >= quantity } ?: -1
        return if (pcAt >= 0 && undo(g, second, bagAfter == bagBefore, cfg.numPcItems, itemId, quantity, pcAt,
                { inPc(g, itemId) }, pcBefore)) PcItemResult.NOT_NOW else PcItemResult.FAILED
    }

    private companion object {
        const val TOSS_ITEM_SIZE = 0x13
        val RECEIVE_HEAD = byteArrayOf(0xC5.toByte(), 0xF0.toByte(), 0x9D.toByte(), 0xF5.toByte(), 0x3E, 0x03, 0xD7.toByte(),
            0xE5.toByte(), 0xD5.toByte(), 0xCD.toByte())
        const val SETTLE = 0x0015
        const val SETTLE_TRIES = 6
        /** wCurItemQuantity past every key item: TossKeyItem looks the item up instead of taking that index's. */
        const val KEY_ITEM_SEARCH = 0xFF
    }
}

/**
 * Red's, Blue's and Yellow's PC items, by pokered's engine/menus/players_pc.asm: one bag list (wNumBagItems), the PC's
 * wNumBoxItems ([numBoxItems], 50 kinds), both moved by the home bank's AddItemToInventory (hl = the list, wCurItem,
 * wItemQuantity; it merges into the item's stack, a new one past 99, and does nothing without room) and
 * RemoveItemFromInventory (hl, wWhichPokemon = the stack's place, wItemQuantity; it takes from that place whatever is
 * there, so the place is checked first):
 *
 * - WITHDRAW: AddItemToInventory on the bag ("You can't carry any more items." when it doesn't take), then
 *   RemoveItemFromInventory on the PC.
 * - DEPOSIT: AddItemToInventory on the PC ("No room left to store items."), then RemoveItemFromInventory on the bag.
 *   Any item: the game's deposit list is the whole bag, a key item one at a time.
 *
 * AddItemToInventory follows RemoveItemFromInventory in every cart (both in home/inventory.asm; [Gen1ItemCalls.addItem]): checked
 * against the ROM, and its far function against AddItemToInventory_'s first bytes. The lists are RAM, saved with the game.
 */
class Gen1PcItems(private val calls: Gen1ItemCalls, private val numBoxItems: Long) : GbPcItems {
    private val addItem = calls.addItem

    override fun codeMatches(rom: (Long, Int) -> ByteArray?): Boolean {
        if (numBoxItems < 0 || !calls.codeMatches(rom)) return false
        val size = addItem - calls.removeItem
        if (size !in 8..0x20) return false
        val remove = rom(calls.removeItem.toLong(), size) ?: return false
        val add = rom(addItem.toLong(), size + 1) ?: return false
        // RemoveItemFromInventory is one homecall ending in `ret`; AddItemToInventory is push bc, then the same homecall
        // up to its far call (`call` into 0x4000-0x7FFF) to the same bank (`ld a, BANK` at +4).
        if (remove[size - 1] != 0xC9.toByte() || add[0] != 0xC5.toByte()) return false
        val far = (1 until size - 2).firstOrNull { i ->
            add[i] == 0xCD.toByte() && (add[i + 2].toInt() and 0xFF) in 0x40..0x7F
        } ?: return false
        if (!add.copyOfRange(1, far).contentEquals(remove.copyOfRange(0, far - 1)) || add[4] != 0x3E.toByte()) return false
        val bank = add[5].toInt() and 0xFF
        val target = (add[far + 1].toInt() and 0xFF) or ((add[far + 2].toInt() and 0xFF) shl 8)
        val body = rom(bank * 0x4000L + (target - 0x4000), ADD_BODY.size + 3) ?: return false
        // AddItemToInventory_: ld a, [wItemQuantity]; push af / bc / de / hl / hl; ld d, PC_ITEM_CAPACITY
        val q = calls.itemQuantity.toInt()
        return body[0] == 0xFA.toByte() && body[1] == q.toByte() && body[2] == (q shr 8).toByte() &&
            body.copyOfRange(3, body.size).contentEquals(ADD_BODY)
    }

    override fun deposits(pocket: Int) = true

    private fun bag(g: GameCalls) = gbItemPairs(g.read(calls.numBagItems, 2 + 2 * BAG_KINDS), BAG_KINDS)
    private fun pc(g: GameCalls) = gbItemPairs(g.read(numBoxItems, 2 + 2 * PC_KINDS), PC_KINDS)
    private fun count(l: List<Pair<Int, Int>>?, itemId: Int) = l?.filter { it.first == itemId }?.sumOf { it.second }

    /** [fn] on list [hl] with wCurItem / wItemQuantity / wWhichPokemon written; [GbRun.DONE] once it has returned. */
    private fun run(g: GameCalls, fn: Int, hl: Long, itemId: Int, quantity: Int, index: Int): GbRun {
        if (!g.gbCallAt(calls.at, fn, 0, 0, (hl and 0xFFFF).toInt())) return GbRun.REFUSED
        g.write(calls.game.curItem, byteArrayOf(itemId.toByte()))
        g.write(calls.itemQuantity, byteArrayOf(quantity.toByte()))
        g.write(calls.whichPokemon, byteArrayOf(index.toByte()))
        return if ((0 until SETTLE_TRIES).any { g.gbCallAt(calls.at, calls.ret, 0, 0, 0) }) GbRun.DONE else GbRun.STUCK
    }

    /** [quantity] of [itemId]'s [stack] from list [from] to list [to]: [full] when [to] took none of it. */
    private fun move(g: GameCalls, fromBag: Boolean, itemId: Int, quantity: Int, stack: Int, full: PcItemResult): PcItemResult {
        val src = (if (fromBag) bag(g) else pc(g)) ?: return PcItemResult.FAILED
        val at = gbStackIndex(src, itemId, stack)
        if (at < 0 || quantity !in 1..src[at].second) return PcItemResult.CHANGED
        val (fromList, toList) = if (fromBag) calls.numBagItems to numBoxItems else numBoxItems to calls.numBagItems
        val list = { bagSide: Boolean -> if (bagSide) bag(g) else pc(g) }
        val toBefore = count(list(!fromBag), itemId) ?: return PcItemResult.FAILED
        val fromBefore = count(src, itemId) ?: return PcItemResult.FAILED
        if (run(g, addItem, toList, itemId, quantity, at) != GbRun.DONE) return PcItemResult.NOT_NOW
        val toAfter = count(list(!fromBag), itemId) ?: return PcItemResult.FAILED
        if (toAfter == toBefore) return full
        if (toAfter != toBefore + quantity) return PcItemResult.FAILED
        // RemoveItemFromInventory takes from the place whatever is there: still the item's stack (AddItemToInventory
        // changed the other list only).
        val second = if (list(fromBag)?.getOrNull(at)?.first != itemId) GbRun.REFUSED
            else run(g, calls.removeItem, fromList, itemId, quantity, at)
        val fromAfter = count(list(fromBag), itemId)
        if (second == GbRun.DONE && fromAfter == fromBefore - quantity) return PcItemResult.MOVED
        // That half didn't take: the other list gives back what it was given (from a stack that holds it all), so the item
        // is never in both.
        if (second == GbRun.STUCK || fromAfter != fromBefore) return PcItemResult.FAILED
        val back = list(!fromBag)?.indexOfFirst { it.first == itemId && it.second >= quantity } ?: -1
        val undone = back >= 0 && run(g, calls.removeItem, toList, itemId, quantity, back) == GbRun.DONE &&
            count(list(!fromBag), itemId) == toBefore
        return if (undone) PcItemResult.NOT_NOW else PcItemResult.FAILED
    }

    override fun withdraw(g: GameCalls, itemId: Int, quantity: Int, stack: Int) =
        move(g, fromBag = false, itemId, quantity, stack, PcItemResult.PACK_FULL)

    override fun deposit(g: GameCalls, itemId: Int, quantity: Int, pocket: Int, stack: Int) =
        move(g, fromBag = true, itemId, quantity, stack, PcItemResult.PC_FULL)

    private companion object {
        val ADD_BODY = byteArrayOf(0xF5.toByte(), 0xC5.toByte(), 0xD5.toByte(), 0xE5.toByte(), 0xE5.toByte(), 0x16, 0x32)
        const val BAG_KINDS = 20
        const val PC_KINDS = 50
        const val SETTLE_TRIES = 6
    }
}
