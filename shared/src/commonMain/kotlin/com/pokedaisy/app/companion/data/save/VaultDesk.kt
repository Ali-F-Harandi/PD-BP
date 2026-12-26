package com.pokedaisy.app.companion.data.save

import com.pokedaisy.app.companion.i18n.tr
import kotlinx.datetime.LocalDate

/**
 * The vault being worked on, with the games' saves open beside it: several Pokémon moved at once, in and out of as many
 * games as the player likes, nothing written until SAVE. [saved] is the vault's file as read: what [undoAll] goes back to.
 *
 * Every move goes Pokémon by Pokémon, by [Vault]'s rules: one the rules refuse stays where it is and never stops the rest
 * ([Moved.stayed] says which and why).
 */
class VaultDesk(private val saved: ByteArray) {
    var book: VaultBook = read()
        private set
    /** The last change, when it was a sort: what puts it back ([undoSort]). Any change after it drops that. */
    private var sorted: Map<BoxSlot, BoxSlot>? = null
    private var bookChanged = false
        set(value) { field = value; sorted = null }
    private val open = LinkedHashMap<String, VaultSide>()

    /** One that stayed where it was, and the reason. */
    class Stayed(val card: VaultCard, val why: String)

    /** What a move did: the [places] they went to, in the order they were picked, and the ones that stayed. [items]: something
     * they held went back to the bag. */
    class Moved(val places: List<MonRef>, val stayed: List<Stayed>, val items: Boolean = false)

    private fun read() = (VaultBook.parse(saved) as VaultBook.Parsed.Ok).book

    val changed: Boolean get() = bookChanged || open.values.any { it.editor.changed }
    /** The games' saves this changed, by the key they were opened under. */
    val changedGames: Map<String, VaultSide> get() = open.filterValues { it.editor.changed }

    fun game(key: String): VaultSide? = open[key]

    /** [side]'s save, read just now, under [key] (one per save file). What it knows now counts for its Pokémon here. */
    fun open(key: String, side: VaultSide): VaultSide {
        book.saw(side.source)
        open[key] = side
        return side
    }

    /** The library's [sides] as read now: what each knows counts for its Pokémon here, opened beside the vault or not. */
    fun saw(sides: Collection<VaultSide>) = sides.forEach { book.saw(it.source) }

    /** Everything back to how it was read. */
    fun undoAll() {
        book = read()
        for ((key, side) in open.toMap()) open(key, if (side.editor.changed) side.fresh() else side)
        bookChanged = false
    }

    /** The Pokémon at [from] in [game]'s save into the vault: to the empty places from [at] on. */
    fun deposit(game: VaultSide, from: List<MonRef>, at: BoxSlot, today: LocalDate): Moved {
        var items = false
        return each(game, from, at) { ref, next ->
            val to = book.free(next) ?: throw SaveEditRefused(tr("The Vault is full"))
            val held = game.editor.monAt(ref)?.heldItem != 0
            book.put(Vault.deposit(game, ref), today, to)
            bookChanged = true
            items = items || held
            to
        }.let { Moved(it.places, it.stayed, items) }
    }

    /** The vault's Pokémon at [from] into [game]'s PC: to its empty slots from [at] on. [gen4]: see [Vault.withdraw]. */
    fun withdraw(from: List<BoxSlot>, game: VaultSide, at: BoxSlot, gen4: Gen4GameData?, today: LocalDate): Moved {
        val places = mutableListOf<MonRef>()
        val stayed = mutableListOf<Stayed>()
        var next = at
        for (slot in from) {
            val mon = book.mon(slot) ?: continue
            val keep = game.editor.snapshot()
            try {
                val to = Vault.withdraw(mon, game, freeIn(game, next) ?: throw SaveEditRefused(tr("The PC is full")), gen4, today)
                book.takeOut(slot, game.source, today)
                bookChanged = true
                places += MonRef.Pc(to)
                next = to
            } catch (e: SaveEditRefused) {
                game.editor.restore(keep)
                stayed += Stayed(mon.card, e.message.orEmpty())
            }
        }
        return Moved(places, stayed)
    }

    /** The vault's Pokémon at [from] to its empty places from [at] on. */
    fun arrange(from: List<BoxSlot>, at: BoxSlot): Moved {
        val places = mutableListOf<MonRef>()
        var next = at
        for (slot in from) {
            if (book.stored(slot) == null) continue
            val to = book.free(next) ?: break
            book.move(slot, to)
            bookChanged = true
            places += MonRef.Pc(to)
            next = to
        }
        return Moved(places, emptyList())
    }

    /** The Vault ([box]: that box alone) put in [order]. Nothing changes when it is already. */
    fun sort(order: VaultSort.Order, box: Int?): VaultSort.Plan {
        val plan = VaultSort.plan(book, order, box)
        if (plan.moves.isEmpty()) return plan
        val before = bookChanged
        book.rearrange(plan.moves)
        bookChanged = true
        changedBeforeSort = before
        sorted = plan.moves.entries.associate { (from, to) -> to to from }
        return plan
    }

    private var changedBeforeSort = false
    val canUndoSort: Boolean get() = sorted != null

    /** Everyone back where they were before the sort just made. */
    fun undoSort() {
        book.rearrange(sorted ?: return)
        bookChanged = changedBeforeSort
    }

    /** [game]'s own Pokémon at [from] to its PC's empty slots from [at] on, as its PC moves them. */
    fun arrange(game: VaultSide, from: List<MonRef>, at: BoxSlot): Moved = each(game, from, at, inGame = true) { ref, next ->
        val free = MonRef.Pc(freeIn(game, next) ?: throw SaveEditRefused(tr("The PC is full")))
        // Asked before the move, and moved to the empty slot: in a Game Boy box, where it lands has another one in it until then.
        val lands = game.editor.landing(ref, free) as MonRef.Pc
        game.editor.move(ref, free)
        lands.at
    }

    /** One of [game]'s PC Pokémon at the end of its party. */
    fun toParty(game: VaultSide, from: BoxSlot) = game.editor.move(MonRef.Pc(from), MonRef.Party(game.editor.data.partyCount))

    /** [move] for each of [from], the next one starting where the last one landed. */
    private fun each(game: VaultSide, from: List<MonRef>, at: BoxSlot, inGame: Boolean = false, move: (MonRef, BoxSlot) -> BoxSlot): Moved {
        val places = mutableListOf<MonRef>()
        val stayed = mutableListOf<Stayed>()
        var next = at
        val left = from.toMutableList()
        while (left.isNotEmpty()) {
            val ref = left.removeAt(0)
            val card = game.editor.monAt(ref)?.takeIf { !it.isEmpty }?.let { VaultCard.of(it) } ?: continue
            val keep = game.editor.snapshot()
            try {
                next = move(ref, next)
                // The party closes up behind one that left, and so does a Game Boy box: those still to go, and those [arrange] put in it.
                fun closeUp(list: MutableList<MonRef>) = list.indices.forEach { list[it] = closedUp(list[it], ref, game) }
                closeUp(left)
                if (inGame) closeUp(places)
                places += MonRef.Pc(next)
            } catch (e: SaveEditRefused) {
                game.editor.restore(keep)
                stayed += Stayed(card, e.message.orEmpty())
            }
        }
        return Moved(places, stayed)
    }

    /** Where [ref] is once the one at [gone] has left [game]'s list. */
    private fun closedUp(ref: MonRef, gone: MonRef, game: VaultSide): MonRef = when {
        ref is MonRef.Party && gone is MonRef.Party && ref.index > gone.index -> MonRef.Party(ref.index - 1)
        ref is MonRef.Pc && gone is MonRef.Pc && game.editor is GbSaveEditor && ref.at.box == gone.at.box && ref.at.slot > gone.at.slot ->
            MonRef.Pc(BoxSlot(ref.at.box, ref.at.slot - 1))
        else -> ref
    }

    /** [game]'s first empty PC slot from [from] on, then round from its first box. */
    fun freeIn(game: VaultSide, from: BoxSlot): BoxSlot? {
        val data = game.editor.data
        for (i in 0..data.boxCount) {
            val box = (from.box + i) % data.boxCount
            val mons = data.boxMons(box)
            val slots = when (i) { 0 -> from.slot until mons.size; data.boxCount -> 0 until from.slot; else -> mons.indices }
            slots.firstOrNull { mons[it].isEmpty }?.let { return BoxSlot(box, it) }
        }
        return null
    }

    /** Let go: kept in [VaultBook.out]. */
    fun release(from: List<BoxSlot>, today: LocalDate) {
        for (slot in from) if (book.stored(slot) != null) { book.release(slot, today); bookChanged = true }
    }

    /** One that left, back in the boxes: the first empty place from [at] on. */
    fun putBack(out: VaultBook.Out, at: BoxSlot, today: LocalDate): BoxSlot {
        val to = book.free(at) ?: throw SaveEditRefused(tr("The Vault is full"))
        book.putBack(out, today, to)
        bookChanged = true
        return to
    }

    /** The games open here whose save has the Pokémon [card] is. */
    fun alsoIn(card: VaultCard): List<VaultSide> = open.values.filter { Vault.isIn(card, it) }

    fun setBox(box: Int, name: String, colour: Int) {
        if (book.boxes[box] == VaultBook.Box(name.trim(), colour)) return
        book.setBox(box, name, colour)
        bookChanged = true
    }

    /** An exported vault's Pokémon this one doesn't have, added. Returns how many. */
    fun import(bytes: ByteArray): Int {
        val other = when (val p = VaultBook.parse(bytes)) {
            is VaultBook.Parsed.Ok -> p.book
            VaultBook.Parsed.Newer -> throw SaveEditRefused(tr("That file is from a newer PokeDaisy: update the app first"))
            VaultBook.Parsed.Damaged -> throw SaveEditRefused(tr("That file isn't a Vault, or it's damaged"))
        }
        val before = book.out.size
        val n = book.merge(other)
        if (n > 0 || book.out.size != before) bookChanged = true
        return n
    }

    companion object {
        /** The games one write takes beside the vault (SaveTradeJournal's sides). */
        const val MAX_GAMES = 15
    }
}
