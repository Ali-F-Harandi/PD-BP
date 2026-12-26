package com.pokedaisy.app.companion.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import com.pokedaisy.app.companion.data.localNow
import com.pokedaisy.app.companion.data.readsAsText
import com.pokedaisy.app.companion.data.save.BoxSlot
import com.pokedaisy.app.companion.data.save.Gen4GameData
import com.pokedaisy.app.companion.data.save.LivingDex
import com.pokedaisy.app.companion.data.save.MonRef
import com.pokedaisy.app.companion.data.save.SaveCollection
import com.pokedaisy.app.companion.data.save.SaveEditRefused
import com.pokedaisy.app.companion.data.save.TradeSide
import com.pokedaisy.app.companion.data.save.Vault
import com.pokedaisy.app.companion.data.save.VaultBook
import com.pokedaisy.app.companion.data.save.VaultCard
import com.pokedaisy.app.companion.data.save.VaultDesk
import com.pokedaisy.app.companion.data.save.VaultMon
import com.pokedaisy.app.companion.data.save.VaultSide
import com.pokedaisy.app.companion.data.save.VaultSort
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import kotlinx.datetime.LocalDate

/** A game whose save the Vault can open: [key] names its save file ([VaultDesk]'s). */
class VaultGame(val key: String, val title: String)

/** A stored Pokémon's sprite from whichever of the player's ROMs has it, or null. Blocking: off the UI thread. */
fun interface VaultIcons { fun load(mon: VaultMon): ImageBitmap? }

/**
 * THE VAULT on screen: its boxes on one side, the game picked on the other. A tap picks a Pokémon (PICK SEVERAL: as many as
 * the player likes); then DEPOSIT / WITHDRAW sends the picked ones across, or a tap on an empty slot puts them right there.
 * It all piles up in [desk] until SAVE writes the Vault and every save it changed together.
 */
class VaultState(val desk: VaultDesk) {
    var revision by mutableIntStateOf(0)
        private set
    var boxVault by mutableIntStateOf(0)
    var boxGame by mutableIntStateOf(0)
    /** On a low screen the party is a page before the game's boxes: it's the one shown. */
    var partyPage by mutableStateOf(false)
    /** The library's games it can open, null while they're looked for. */
    var games by mutableStateOf<List<VaultGame>?>(null)
    /** The game on the other side, and the one being read. */
    var gameKey by mutableStateOf<String?>(null)
        private set
    var opening by mutableStateOf(false)
    /** Being written: nothing may change meanwhile. */
    var saving by mutableStateOf(false)
    /** Every one of those games' saves as read, by key: where a Pokémon could go, and which save has it now. Null until read. */
    var saves by mutableStateOf<Map<String, VaultSide>?>(null)
    /** What's picked: on one side only. */
    val picksVault = mutableStateListOf<BoxSlot>()
    val picksGame = mutableStateListOf<MonRef>()
    /** PICK SEVERAL: a tap adds or drops one. */
    var several by mutableStateOf(false)
    /** The last move's outcome, or why nothing happened. */
    var notice by mutableStateOf<String?>(null)
    /** The window over the page. */
    var over by mutableStateOf<Over?>(null)
    /** Where the Vault's file is, as the player reads it; [goesWithApp]: an uninstall takes it along. */
    var place by mutableStateOf("")
    var goesWithApp by mutableStateOf(false)
    /** The Vault can be moved to another folder (not on an iPhone: EXPORT is the way to keep one there). */
    var hasFolders = true
    /** The day a Pokémon arrives somewhere (the device's). */
    var today: () -> LocalDate = { localNow().date }
    /** A Gen 4 cart's data, for the step from a GBA or Gen 4 game to Black and White. */
    var gen4: () -> Gen4GameData? = { null }

    sealed class Over {
        data object Games : Over()
        data object More : Over()
        data object Save : Over()
        data object Discard : Over()
        data object Release : Over()
        data object BoxName : Over()
        data object BoxColour : Over()
        data object TakenOut : Over()
        /** Looking for one by name. */
        data object Find : Over()
        data object Sort : Over()
        /** Before anything moves: what [order] does ([dex]: a living dex's counts). */
        class SortHow(val order: VaultSort.Order, val dex: VaultSort.Plan?) : Over()
        class PutBack(val out: VaultBook.Out) : Over()
        class Page(val at: BoxSlot) : Over()
        /** The ones that stayed where they were. */
        class Stayed(val left: List<VaultDesk.Stayed>) : Over()
    }

    /** FIND's text, kept while the page is up. */
    var query by mutableStateOf("")
    /** LIVING DEX over the page, and the saves its Pokémon are in ([SaveCollection.Item.source]'s order). */
    var livingDex by mutableStateOf<LivingDexState?>(null)
        private set
    private var dexGames: List<String> = emptyList()
    /** A missing species is a number alone in LIVING DEX: the player hides spoilers. */
    var hideMissing = false

    val book: VaultBook get() { revision; return desk.book }
    val game: VaultSide? get() { revision; return gameKey?.let(desk::game) }
    val changed: Boolean get() { revision; return desk.changed }

    /** [side], read just now, on the other side of the screen. */
    fun show(key: String, side: VaultSide) {
        if (desk.game(key) == null) desk.open(key, side)
        gameKey = key
        boxGame = side.editor.data.currentBox.coerceIn(0, side.editor.data.boxCount - 1)
        clearPicks()
        goTo?.let { if (it.first == key) pickInGame(it.second) }
        goTo = null
        notice = null
        revision++
    }

    /** Every game's save, read: where a Pokémon could go, which save has it, and what each player has done since. */
    fun savesRead(sides: Map<String, VaultSide>) {
        // An open one is asked itself: it may be further than this reading.
        desk.saw(sides.filterKeys { desk.game(it) == null }.values)
        saves = sides
        revision++
    }

    fun clearPicks() { picksVault.clear(); picksGame.clear() }

    fun back(onLeave: () -> Unit) {
        val o = over
        livingDex?.let { if (!it.back()) livingDex = null; return }
        when {
            o is Over.SortHow -> over = Over.Sort
            o is Over.PutBack -> over = Over.TakenOut
            o != null -> over = null
            picksVault.isNotEmpty() || picksGame.isNotEmpty() || several -> { clearPicks(); several = false; notice = null }
            changed -> over = Over.Discard
            else -> onLeave()
        }
    }

    // ---- Taps ----

    fun tapVault(at: BoxSlot) {
        if (saving) return
        notice = null
        if (desk.book.stored(at) != null) { pick(picksVault, at) { picksGame.clear() }; return }
        when {
            picksVault.isNotEmpty() -> send(into = null) { desk.arrange(picksVault.toList(), at) }
            picksGame.isNotEmpty() -> deposit(at)
        }
    }

    fun tapGame(at: MonRef) {
        val g = game ?: return
        if (saving) return
        notice = null
        val mon = g.editor.monAt(at)?.takeIf { !it.isEmpty }
        if (mon != null) {
            if (mon.isBadEgg) { notice = tr("A Bad Egg stays where it is"); return }
            pick(picksGame, at) { picksVault.clear() }
            return
        }
        when {
            at is MonRef.Pc && picksVault.isNotEmpty() -> withdraw(at.at)
            at is MonRef.Pc && picksGame.isNotEmpty() -> send(into = null) { desk.arrange(g, picksGame.toList(), at.at) }
            // Refused anyway: that reason, not where it would go.
            picksVault.isNotEmpty() -> notice = blocker ?: tr("They go into the PC: tap an empty slot in a box")
            else -> (picksGame.singleOrNull() as? MonRef.Pc)?.let {
                try { desk.toParty(g, it.at); clearPicks() } catch (e: SaveEditRefused) { notice = e.message }
                revision++
            }
        }
    }

    private fun <T> pick(list: MutableList<T>, at: T, otherSide: () -> Unit) {
        otherSide()
        when {
            at in list -> list.remove(at)
            several -> list += at
            else -> { list.clear(); list += at }
        }
    }

    /** ALL: every Pokémon in the box shown, or none when they're all picked already. */
    fun wholeBox(vault: Boolean) {
        if (saving) return
        notice = null
        if (vault) {
            picksGame.clear()
            val here = (0 until VaultBook.BOX_SIZE).map { BoxSlot(boxVault, it) }.filter { desk.book.stored(it) != null }
            if (picksVault.containsAll(here)) picksVault.removeAll(here) else picksVault += here.filter { it !in picksVault }
        } else {
            picksVault.clear()
            val mons = game?.editor?.data?.boxMons(boxGame) ?: return
            val here = mons.indices.filter { !mons[it].isEmpty && !mons[it].isBadEgg }.map { MonRef.Pc(BoxSlot(boxGame, it)) }
            if (picksGame.containsAll(here)) picksGame.removeAll(here) else picksGame += here.filter { it !in picksGame }
        }
    }

    // ---- Moves ----

    /** Why the one picked can't cross, or null (several: each one's own reason comes after). */
    val blocker: String? get() {
        val g = game ?: return null
        picksGame.singleOrNull()?.let { return Vault.depositBlocker(g, it) }
        picksVault.singleOrNull()?.let { at -> book.mon(at)?.let { return Vault.withdrawBlocker(it, g, gen4(), today()) } }
        return null
    }

    /** The game's picked ones into the Vault, to the box shown ([at]: from that slot on). */
    fun deposit(at: BoxSlot = BoxSlot(boxVault, 0)) {
        val g = game ?: return
        send(into = "") { desk.deposit(g, picksGame.toList(), at, today()) }
    }

    /** The Vault's picked ones into the game's PC, to the box shown. */
    fun withdraw(at: BoxSlot = BoxSlot(boxGame, 0)) {
        val g = game ?: return
        send(into = g.title) { desk.withdraw(picksVault.toList(), g, at, gen4(), today()) }
    }

    /** Runs [move] on what's picked and says what came of it; [into]: the game they crossed to, "" for the Vault, null = only moved about. */
    private fun send(into: String?, move: () -> VaultDesk.Moved) {
        val only = (picksVault.singleOrNull()?.let { desk.book.stored(it)?.card }
            ?: picksGame.singleOrNull()?.let { game?.editor?.monAt(it) }?.let { VaultCard.of(it) })?.let(::cardLabel)
        val moved = move()
        clearPicks()
        (moved.places.firstOrNull() as? MonRef.Pc)?.let { if (into == "") boxVault = it.at.box else if (into != null) { boxGame = it.at.box; partyPage = false } }
        val n = moved.places.size
        val stayed = moved.stayed
        val said = when {
            n == 0 && stayed.size == 1 -> stayed.single().why
            stayed.isNotEmpty() -> tr("{0} moved, {1} stayed", n, stayed.size)
            into == null -> null
            only != null -> if (into.isEmpty()) tr("{0} is in the Vault now", only) else tr("{0} is in {1}'s PC now", only, into)
            else -> if (into.isEmpty()) tr("{0} Pokémon are in the Vault now", n) else tr("{0} Pokémon are in {1}'s PC now", n, into)
        }
        notice = if (moved.items) said.orEmpty() + ". " + (if (n == 1) tr("What it held is back in the bag") else tr("What they held is back in the bag")) else said
        if (stayed.size > 1 || (stayed.isNotEmpty() && n > 0)) over = Over.Stayed(stayed)
        if (stayed.isEmpty()) several = false
        revision++
    }

    fun release() {
        val names = picksVault.mapNotNull { desk.book.stored(it)?.card }
        desk.release(picksVault.toList(), today())
        clearPicks()
        over = null
        notice = if (names.size == 1) tr("Bye-bye, {0}!", cardLabel(names.single())) else tr("{0} Pokémon left the Vault", names.size)
        revision++
    }

    /** The library's games whose save has the Pokémon [card] is now: the open ones as they are here, the rest as read. */
    fun savesWith(card: VaultCard): List<String> {
        revision
        val now = saves.orEmpty().mapValues { (key, side) -> desk.game(key) ?: side }
        return now.values.filter { Vault.isIn(card, it) }.map { it.title }
    }

    fun putBack(out: VaultBook.Out) {
        over = null
        notice = try {
            val at = desk.putBack(out, BoxSlot(boxVault, 0), today())
            boxVault = at.box
            tr("{0} is in the Vault now", cardLabel(out.card))
        } catch (e: SaveEditRefused) {
            e.message
        }
        revision++
    }

    fun setBox(name: String = desk.book.boxes[boxVault].name, colour: Int = desk.book.boxes[boxVault].colour) {
        desk.setBox(boxVault, name, colour)
        over = null
        revision++
    }

    // ---- Finding and sorting ----

    /** FIND: the Vault's Pokémon with [query] in their name, by number. */
    fun found(): List<SaveCollection.Kept> = SaveCollection.sorted(SaveCollection.kept(book).filter { matches(it, query) }, SaveCollection.Sort.DEX)

    /** The Vault's box with [at], and the Pokémon there picked. */
    fun goTo(at: BoxSlot) {
        over = null
        livingDex = null
        notice = null
        clearPicks()
        boxVault = at.box
        picksVault += at
    }

    fun askSort(order: VaultSort.Order) {
        over = try {
            Over.SortHow(order, if (order == VaultSort.Order.LIVING_DEX) VaultSort.plan(desk.book, order) else null)
        } catch (e: SaveEditRefused) {
            notice = e.message
            null
        }
    }

    /** [box]: the one shown alone. */
    fun sort(order: VaultSort.Order, box: Boolean) {
        over = null
        clearPicks()
        val plan = desk.sort(order, if (box) boxVault else null)
        if (plan.moves.isNotEmpty()) {
            boxBeforeSort = boxVault
            // A living dex often starts with an empty box, which would look like everyone left.
            if (!box) boxVault = desk.book.openingBox(0)
        }
        notice = if (plan.moves.isEmpty()) tr("Already in that order") else tr("Sorted. UNDO SORT in MORE puts it back")
        revision++
    }

    /** The box shown when the last sort began. */
    private var boxBeforeSort = 0

    val canUndoSort: Boolean get() { revision; return desk.canUndoSort }
    fun undoSort() {
        over = null
        clearPicks()
        desk.undoSort()
        boxVault = boxBeforeSort
        notice = tr("Back to how it was before the sort")
        revision++
    }

    // ---- Living dex ----

    /** LIVING DEX over the Vault and every save, as they are here now. */
    fun openLivingDex() {
        over = null
        val read = saves ?: run { notice = tr("Still reading your games' saves. Try again in a moment."); return }
        val now = (read + listOfNotNull(gameKey?.let { k -> game?.let { k to it } })).mapValues { (key, side) -> desk.game(key) ?: side }
        val sides = now.values.map { TradeSide(it.title, it.editor, it.gameCode) }
        dexGames = now.keys.toList()
        val entries: List<SaveCollection.Entry> = SaveCollection.gather(sides) + SaveCollection.kept(desk.book)
        livingDex = LivingDexState(LivingDex(entries), named = !hideMissing, where = { e ->
            when (e) {
                is SaveCollection.Kept -> "${tk("VAULT")} · ${boxLabel(desk.book, e.at.box)}"
                is SaveCollection.Item -> "${sides[e.source].label} · ${whereIn(e, sides[e.source])}"
            }
        })
    }

    fun closeLivingDex() { livingDex = null }

    /** The save one of LIVING DEX's is in, to show beside the Vault with it picked ([onGame] reads it when it isn't open yet). */
    fun goTo(e: SaveCollection.Entry, onGame: (String) -> Unit) {
        when (e) {
            is SaveCollection.Kept -> goTo(e.at)
            is SaveCollection.Item -> {
                val key = dexGames[e.source]
                livingDex = null
                notice = null
                if (key == gameKey) { clearPicks(); pickInGame(e.at) } else { goTo = key to e.at; onGame(key) }
            }
        }
    }

    /** Where to land in the game being opened. */
    private var goTo: Pair<String, MonRef>? = null
    private fun pickInGame(at: MonRef) {
        if (game?.editor?.monAt(at)?.isEmpty != false) return
        partyPage = at is MonRef.Party
        if (at is MonRef.Pc) boxGame = at.at.box
        picksGame += at
    }

    /** An exported Vault's file. */
    fun import(bytes: ByteArray) {
        notice = try {
            when (val n = desk.import(bytes)) {
                0 -> tr("Every Pokémon in that file is here already")
                else -> tr("{0} Pokémon came in from the file. SAVE keeps them", n)
            }
        } catch (e: SaveEditRefused) {
            e.message
        }
        revision++
    }

    fun undoAll() {
        desk.undoAll()
        clearPicks()
        several = false
        notice = null
        if (boxVault >= desk.book.boxes.size) boxVault = 0
        revision++
    }
}

/** A stored Pokémon's name as its game showed it. */
internal fun cardLabel(card: VaultCard): String = when {
    card.egg -> tk("EGG")
    card.nickname.isNotBlank() && card.nickname.readsAsText() -> card.nickname
    else -> caps(card.speciesName).ifEmpty { "#${card.national}" }
}

/** "BOX 3", or the name the player gave it. */
internal fun boxLabel(book: VaultBook, box: Int): String = book.boxes[box].name.ifEmpty { tr("BOX {0}", box + 1) }

/**
 * Stored Pokémon's sprites out of the games read here ([from]: each save with its ROM's sprites): its own game's first, then
 * another of its generation, then any by its National number. A ROM hack's own Pokémon only from that hack.
 */
fun vaultIcons(from: List<Pair<VaultSide, MonIconLoader>>): VaultIcons = VaultIcons { mon ->
    val own = from.sortedByDescending { (side, _) ->
        when { side.home == mon.source.home -> 3; side.gameCode == mon.source.gameCode && side.save.facts.family == mon.from.family -> 2; side.save.facts.family == mon.from.family -> 1; else -> 0 }
    }
    own.firstNotNullOfOrNull { (side, loader) -> Vault.speciesIn(mon, side)?.let { (species, egg) -> loader.load(species, egg) } }
        ?: if (mon.isHack || mon.card.national == 0) null else own.firstNotNullOfOrNull { (side, loader) ->
            if (side.save.facts.family.contains(':')) null else speciesAt(side, mon.card.national)?.let { loader.load(it, mon.card.egg) }
        }
}

/** National number [n]'s species id in [side]'s game, or null when it hasn't got it. A DS game numbers its species by the
 * National Pokédex; a GBA game has ids of its own for Hoenn's. */
internal fun speciesAt(side: VaultSide, n: Int): Int? = side.editor.data.game.let { game ->
    if (side.save.facts.generation == 3) (1..GBA_LAST_SPECIES).firstOrNull { game.nationalDex(it) == n } else n.takeIf { game.speciesName(it) != null }
}

/** CHIMECHO, the GBA games' last species id. */
private const val GBA_LAST_SPECIES = 411
