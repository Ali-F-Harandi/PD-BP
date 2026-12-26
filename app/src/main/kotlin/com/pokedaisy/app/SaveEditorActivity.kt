package com.pokedaisy.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.companion.data.save.GbMonArt
import com.pokedaisy.app.companion.data.save.MissingDex
import com.pokedaisy.app.companion.data.save.MissingTradeRoute
import com.pokedaisy.app.companion.data.save.RomMonSprites
import com.pokedaisy.app.companion.data.save.SaveLibrary
import com.pokedaisy.app.companion.data.save.TradeSide
import com.pokedaisy.app.companion.data.save.VaultSide
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.AppBackdrop
import com.pokedaisy.app.companion.ui.GbaText
import com.pokedaisy.app.companion.ui.OptionColors
import com.pokedaisy.app.companion.ui.MonIconLoader
import com.pokedaisy.app.companion.ui.MonSpriteLoader
import com.pokedaisy.app.companion.ui.OptionListWindow
import com.pokedaisy.app.companion.ui.OptionSelector
import com.pokedaisy.app.companion.ui.OptionTitleWindow
import com.pokedaisy.app.companion.ui.PcBoxesScreen
import com.pokedaisy.app.companion.ui.PcBoxesState
import com.pokedaisy.app.companion.ui.TradeScreen
import com.pokedaisy.app.companion.ui.TradeState
import com.pokedaisy.app.companion.ui.imageBitmap
import com.pokedaisy.app.companion.ui.openCard
import com.pokedaisy.app.companion.ui.rememberGbaTextMetrics
import com.pokedaisy.app.companion.ui.theme.AppTheme
import java.io.File
import okio.Path.Companion.toOkioPath

private typealias Opened = ClosedSaves.Opened
private typealias OpenedGen5 = ClosedSaves.OpenedGen5

/**
 * A game's SAVE EDITOR (its library menu, or TOOLS with the game picked first: [EXTRA_PICK]), and TRADE with another
 * game's save from there: the save files read and edited while the games are closed - the library is in front, so a
 * game's engine has stopped and written its save, and it reloads the file when it starts again. Reading and writing run
 * off the UI thread. TOOLS > TRADE SAVES opens the trade alone ([EXTRA_TRADE]): the two games picked, then the trade,
 * with no editor page before or after it (the user's call, 2026-11-03: it read as a page inside the editor).
 */
class SaveEditorActivity : ComponentActivity() {

    private sealed class Page {
        object Loading : Page()
        /** A pick-list is up (the game, or the trade's two): the title alone behind it. */
        object Picking : Page()
        class Message(val text: String) : Page()
        class Ready(val state: PcBoxesState, val opened: Opened) : Page()
        class Trade(val state: TradeState, val a: Opened, val b: Opened) : Page()
        class PalPark(val state: com.pokedaisy.app.companion.ui.PalParkState, val gba: Opened, val ds: Opened) : Page()
        class Collection(val state: com.pokedaisy.app.companion.ui.CollectionState) : Page()
        class Transfer(val state: com.pokedaisy.app.companion.ui.PokeTransferState, val gen4: Opened, val gen5: OpenedGen5) : Page()
    }

    private lateinit var prefs: Prefs
    private val saves by lazy { ClosedSaves(this, prefs) }
    private lateinit var rom: File
    private var gameName = ""
    private var page by mutableStateOf<Page>(Page.Loading)
    private var saving by mutableStateOf(false)
    /** TRAINER's ADD A CARD: a Wonder Card file of the player's own. */
    private val pickCard = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        val state = (page as? Page.Ready)?.state
        if (uri != null && state != null) Thread {
            val file = runCatching {
                contentResolver.openInputStream(uri)!!.use { s ->
                    // No card is longer: a picked film or ROM is read no further.
                    val buf = ByteArray(com.pokedaisy.app.companion.ui.GIFT_CARD_BYTES)
                    var n = 0
                    while (n < buf.size) { val r = s.read(buf, n, buf.size - n); if (r < 0) break; n += r }
                    buf.copyOf(n)
                }
            }.getOrNull()
            runOnUiThread { if ((page as? Page.Ready)?.state === state) state.openCard(file) }
        }.start()
    }
    /** TRADE's pick-list: the other games with a save it can read. */
    private var partners by mutableStateOf<List<Triple<File, String, String?>>?>(null)
    /** TRADE SAVES: the first game's pick-list, before any game is open. */
    private var firstPick by mutableStateOf<List<Pair<File, String>>?>(null)
    /** TRADE SAVES (TOOLS): the trade alone - its first game is read for it, not opened in the editor. */
    private var tradeOnly = false
    /** TRADE SAVES' first game, read. */
    private var tradeFrom: Opened? = null
    /** SAVE EDITOR (TOOLS): the game's pick-list, before any game is open. */
    private var editPick by mutableStateOf<List<Pair<File, String>>?>(null)
    /** PAL PARK (TOOLS): Pal Park alone - the GBA game picked, then the DS one, then Pal Park. */
    private var palParkOnly = false
    /** PAL PARK's two pick-lists: the GBA game to bring Pokémon from, then the DS game. */
    private var palFromPick by mutableStateOf<List<Pair<File, String>>?>(null)
    private var palToPick by mutableStateOf<List<Pair<File, String>>?>(null)
    private var palFrom: Opened? = null
    /** COLLECTION (TOOLS): every save's Pokémon; OPEN, TRADE and PAL PARK come back to it. */
    private var collectionOnly = false
    /** COLLECTION's saves as read, in the order its items name them. */
    private var collectionOpened: List<Opened> = emptyList()
    /** PAL PARK from COLLECTION: the GBA PC Pokémon to have picked once the DS game is chosen. */
    private var palPick: com.pokedaisy.app.companion.data.save.BoxSlot? = null
    /** POKé TRANSFER (TOOLS): the Gen 4 game picked, then the Gen 5 one, then the transfer alone. */
    private var transferOnly = false
    private var transferFromPick by mutableStateOf<List<Pair<File, String>>?>(null)
    private var transferToPick by mutableStateOf<List<Pair<File, String>>?>(null)
    private var transferFrom: File? = null
    /** MISSING's other saves, in the order its entries name them. */
    private var missingRoms: List<File> = emptyList()
    /** Icons per ROM path, once loaded (absent = none for that ROM). */
    private val icons = mutableStateMapOf<String, MonIconLoader>()
    /** Front pictures per ROM path, once loaded (absent = no known dex tables for that ROM). */
    private val sprites = mutableStateMapOf<String, MonSpriteLoader>()
    /** ROMs whose front pictures were looked for (found or not): a ROM with none isn't hashed again on every load. */
    private val spritesTried = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /** The pop-ups open over the editor (pick-lists, amounts, names, confirms): B / BACK closes the newest. */
    private val overlays = com.pokedaisy.app.companion.ui.OverlayStack()
    /** Where the D-pad starts when nothing has the focus (the selected slot, a pop-up's choice). */
    private val starts = com.pokedaisy.app.companion.ui.FocusStarts()
    private var composeHasFocus = false
    /** B / BACK closed a pop-up: its key up is the pop-up's too. */
    private var backTaken = false

    /** A controller or keyboard steers the editor ([saveEditorKey], SaveEditorKeys.kt). */
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean =
        saveEditorKey(this, event, overlays, starts, composeHasFocus, { backTaken }, { backTaken = it }) ?: super.dispatchKeyEvent(event)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        com.pokedaisy.app.companion.i18n.L10n.apply(prefs.appLanguage, null)
        FeatureFlags.applySaveEditorHacks(this)
        val path = intent?.getStringExtra(EXTRA_ROM)
        // With [EXTRA_ROM] too (a game's SAVE TOOLS, the launcher's save card): that game is the first one, already picked.
        tradeOnly = intent?.getBooleanExtra(EXTRA_TRADE, false) == true
        palParkOnly = intent?.getBooleanExtra(EXTRA_PAL_PARK, false) == true
        collectionOnly = path == null && intent?.getBooleanExtra(EXTRA_COLLECTION, false) == true
        transferOnly = intent?.getBooleanExtra(EXTRA_POKE_TRANSFER, false) == true
        val pick = path == null && intent?.getBooleanExtra(EXTRA_PICK, false) == true
        if (path == null && !tradeOnly && !pick && !palParkOnly && !collectionOnly && !transferOnly) { finish(); return }
        // The editor's text a step smaller everywhere (the user's call: more of the save on screen), like Settings':
        // a font pixel down, so it stays crisp.
        edgeToEdge()
        setContent {
            AppTheme { EdgePage(inside = true) { com.pokedaisy.app.companion.ui.SnowOver { com.pokedaisy.app.companion.ui.BackgroundTasksOver {
                com.pokedaisy.app.companion.ui.SaveEditorText {
                    // The D-pad's pop-ups (focus in, out and back, B closes the newest) and where it starts ([FocusStarts]).
                    androidx.compose.runtime.CompositionLocalProvider(
                        com.pokedaisy.app.companion.ui.LocalOverlayStack provides overlays,
                        com.pokedaisy.app.companion.ui.LocalFocusStarts provides starts,
                    ) {
                        Box(Modifier.fillMaxSize().onFocusChanged { composeHasFocus = it.hasFocus }) { Root() }
                    }
                }
            } } } }
        }
        when {
            path != null && tradeOnly -> openTradeFrom(File(path))
            path != null && palParkOnly -> openPalParkFrom(File(path))
            path != null && transferOnly -> startTransferFrom(File(path))
            path != null -> openGame(File(path))
            tradeOnly -> pickFirst()
            palParkOnly -> pickPalParkFrom()
            collectionOnly -> openCollection()
            transferOnly -> pickTransferFrom()
            else -> pickToEdit()
        }
    }

    /** POKé TRANSFER: which HeartGold / SoulSilver / Platinum save to send from (then [pickTransferTo]). */
    private fun pickTransferFrom() {
        page = Page.Picking
        Thread {
            val from = readableGames(onlyDs = true)
            val to = gen5Games()
            runOnUiThread {
                if (from.isEmpty() || to.isEmpty()) page = Page.Message(tr("POKé TRANSFER needs Diamond, Pearl, HeartGold, SoulSilver or Platinum and Black, White, Black 2 or White 2, each with a save it can read, saved once in the game."))
                else transferFromPick = from
            }
        }.start()
    }

    /** The library's Black / White games (and sequels) with a save. Blocking. */
    private fun gen5Games(): List<Pair<File, String>> = RomFolder.libraryRoms(this, prefs)
        .filter { SaveFileEdits.isGen5(it) && SavesLocation.saveFor(this, prefs, it).isFile }
        .map { it to GameTitles.label(this, prefs, it) }

    /** MEMORY LINK's Black / White games: the library's with a save, each read only when it's picked. Blocking. */
    private fun linkSources(): List<com.pokedaisy.app.companion.ui.LinkSource> = gen5Games()
        .filter { (f, _) -> RomIdentity.ndsGameCode(f)?.take(3) in setOf("IRB", "IRA") }
        .map { (f, name) ->
            com.pokedaisy.app.companion.ui.LinkSource(name) {
                when (val o = openGen5(f)) {
                    is OpenedGen5 -> o.file
                    else -> throw com.pokedaisy.app.companion.data.save.SaveEditRefused(o as String)
                }
            }
        }

    /** POKé TRANSFER from [gen4Rom] (a game's SAVE TOOLS): straight to the Black / White pick, or why there's none. */
    private fun startTransferFrom(gen4Rom: File) {
        transferFrom = gen4Rom
        page = Page.Picking
        Thread {
            val to = gen5Games()
            runOnUiThread {
                if (to.isEmpty()) page = Page.Message(tr("POKé TRANSFER needs Diamond, Pearl, HeartGold, SoulSilver or Platinum and Black, White, Black 2 or White 2, each with a save it can read, saved once in the game."))
                else transferToPick = to
            }
        }.start()
    }

    private fun pickTransferTo() {
        Thread {
            val list = gen5Games()
            runOnUiThread { transferToPick = list }
        }.start()
    }

    /** POKé TRANSFER from MISSING: BACK returns to the Black / White save's editor instead of leaving. */
    private var transferFromEditor = false

    /** POKé TRANSFER between [gen4Rom] and [gen5Rom], [pick] in the Gen 4 PC picked already; [back]: opened from the editor. */
    private fun openTransfer(gen4Rom: File, gen5Rom: File, pick: com.pokedaisy.app.companion.data.save.BoxSlot? = null, back: Boolean = false) {
        val before = page
        page = Page.Loading
        Thread {
            val a = open(gen4Rom)
            val b = openGen5(gen5Rom)
            loadIcons(gen4Rom); loadIcons(gen5Rom)
            runOnUiThread {
                page = if (a is Opened && b is OpenedGen5) {
                    transferFromEditor = back
                    val st = com.pokedaisy.app.companion.ui.PokeTransferState(
                        a.name, a.editor() as com.pokedaisy.app.companion.data.save.Gen4SaveEditor, b.name, b.editor(),
                    )
                    if (pick != null) { st.boxGen4 = pick.box; st.toggle(pick) }
                    Page.Transfer(st, a, b)
                } else if (back) {
                    AppToast.show(this, (a as? String) ?: (b as String), long = true)
                    before
                } else Page.Message((a as? String) ?: (b as String))
            }
        }.start()
    }

    private fun leaveTransfer() {
        if (transferFromEditor) { transferFromEditor = false; load() } else finish()
    }

    private fun saveTransfer(p: Page.Transfer) {
        if (saving) return
        saving = true
        Thread {
            val result = runCatching {
                SaveFileEdits.commitBoth(
                    this, prefs,
                    SaveFileEdits.Edit(p.gen4.rom, p.gen4.bytes, p.state.gen4.build()),
                    SaveFileEdits.Edit(p.gen5.rom, p.gen5.bytes, p.state.gen5.build()),
                )
            }.getOrElse { SaveFileEdits.Result.Failed(it.message ?: it.toString()) }
            runOnUiThread { saved(result) }
        }.start()
    }

    /** COLLECTION: every readable save read off the UI thread, then their Pokémon in one list. */
    private fun openCollection() {
        val st = com.pokedaisy.app.companion.ui.CollectionState()
        (page as? Page.Collection)?.state?.let { old -> st.query = old.query; st.shinyOnly = old.shinyOnly; st.sort = old.sort; st.game = old.game }
        page = Page.Collection(st)
        tradeFrom = null
        palFrom = null
        palPick = null
        Thread {
            val withVault = FeatureFlags.vault(this)
            val collection = SaveLibrary.collection(
                readableGames(gen5 = true), { (file, _) -> open(file) as? Opened }, ClosedSaves.Opened::tradeSide,
            )
            // After the saves: reading them finishes a change to both that was interrupted.
            val book = if (withVault) VaultStore.peek(this, prefs) else null
            val vaultSides = collection.sources.mapNotNull { o -> o.editor().takeIf(VaultSide::takes)?.let { o.rom to VaultSide.of(it, o.name, o.gameCode) } }
            st.hideMissing = prefs.hidesSpoilersAnywhere()
            runOnUiThread {
                if ((page as? Page.Collection)?.state === st) {
                    collectionOpened = collection.sources
                    collectionVaultSides = vaultSides
                    st.load(collection.sides, collection.items, book)
                }
            }
            collection.sources.forEach { loadIcons(it.rom) }
        }.start()
    }

    /** Back from a page COLLECTION opened: to COLLECTION, read again (a save may have changed). False when not from it. */
    /** The saves as the Vault sees them: whose sprites its Pokémon and LIVING DEX's missing ones take. */
    private var collectionVaultSides: List<Pair<File, VaultSide>> = emptyList()
    /** The Vault was opened from COLLECTION: it may have changed it and any save. */
    private var rereadCollection = false

    private fun collectionVault(at: com.pokedaisy.app.companion.data.save.BoxSlot) {
        rereadCollection = true
        startActivity(android.content.Intent(this, VaultActivity::class.java).putExtra(VaultActivity.EXTRA_AT, "${at.box}:${at.slot}"))
    }

    private fun backToCollection(): Boolean {
        if (!collectionOnly) return false
        openCollection()
        return true
    }

    private fun collectionOpen(item: com.pokedaisy.app.companion.data.save.SaveCollection.Item) {
        val o = collectionOpened.getOrNull(item.source) ?: return
        rom = o.rom
        gameName = o.name
        load(focus = item.at)
    }

    private fun collectionTrade(item: com.pokedaisy.app.companion.data.save.SaveCollection.Item) {
        val o = collectionOpened.getOrNull(item.source) ?: return
        rom = o.rom
        gameName = o.name
        tradeFrom = o
        collectionTradePick = item.at
        pickPartner()
    }

    private fun collectionPalPark(item: com.pokedaisy.app.companion.data.save.SaveCollection.Item) {
        val o = collectionOpened.getOrNull(item.source) ?: return
        palFrom = o
        palPick = (item.at as? com.pokedaisy.app.companion.data.save.MonRef.Pc)?.at
        pickPalParkTo()
    }

    /** COLLECTION's TRADE: the Pokémon to have picked on its own side once the other game is chosen. */
    private var collectionTradePick: com.pokedaisy.app.companion.data.save.MonRef? = null

    /** SAVE EDITOR from TOOLS: which game's save to open. */
    private fun pickToEdit() {
        page = Page.Picking
        Thread {
            val list = readableGames(gen5 = true)
            runOnUiThread {
                if (list.isEmpty()) page = Page.Message(tr("SAVE EDITOR needs one of the main Game Boy, GBA or DS games, Red to Black 2 and White 2, saved once in the game."))
                else editPick = list
            }
        }.start()
    }

    /** TRADE SAVES: [f]'s save read as the trade's first side, then the other game's pick-list. */
    private fun openTradeFrom(f: File) {
        rom = f
        gameName = GameTitles.label(this, prefs, rom)
        page = Page.Loading
        Thread {
            val o = open(f)
            runOnUiThread {
                if (o is Opened) { tradeFrom = o; page = Page.Picking; pickPartner() } else page = Page.Message(o as String)
            }
            loadIcons(f)
        }.start()
    }

    /** The trade's two saves read again (after it was saved): further trades start from the files as written. */
    private fun reopenTrade(aRom: File, bRom: File) {
        page = Page.Loading
        Thread {
            val a = open(aRom)
            val b = open(bRom)
            runOnUiThread {
                page = if (a is Opened && b is Opened) {
                    tradeFrom = a
                    Page.Trade(TradeState(a.tradeSide(), b.tradeSide()), a, b)
                } else Page.Message((a as? String) ?: (b as String))
            }
        }.start()
    }

    /** Off the trade: TRADE SAVES' is the trade alone, so it leaves; a game's editor goes back to that game. */
    private fun leaveTrade() {
        if (backToCollection()) return
        if (tradeOnly) finish() else load()
    }

    private fun openGame(f: File) {
        rom = f
        gameName = GameTitles.label(this, prefs, rom)
        load()
    }

    /** TRADE SAVES: which game to trade from (then [pickPartner] for the other). */
    private fun pickFirst() {
        page = Page.Picking
        Thread {
            val list = readableGames(gen5 = true)
            runOnUiThread {
                if (list.size < 2) page = Page.Message(tr("TRADE SAVES needs two games with a save it can read, each saved once in the game: two Game Boy games (Red to Crystal), two GBA games, or two DS games of one generation."))
                else firstPick = list
            }
        }.start()
    }

    /** PAL PARK: which GBA game to bring Pokémon from (then [pickPalParkTo] for the DS game). */
    private fun pickPalParkFrom() {
        page = Page.Picking
        Thread {
            val gba = readableGames(onlyDs = false)
            val ds = readableGames(onlyDs = true)
            runOnUiThread {
                if (gba.isEmpty() || ds.isEmpty()) page = Page.Message(tr("PAL PARK needs a GBA game (FireRed, LeafGreen, Emerald, Ruby or Sapphire) and Diamond, Pearl, HeartGold, SoulSilver or Platinum, each with a save it can read, saved once in the game."))
                else palFromPick = gba
            }
        }.start()
    }

    private fun openPalParkFrom(f: File) {
        page = Page.Loading
        Thread {
            val o = open(f)
            runOnUiThread {
                if (o is Opened) { palFrom = o; page = Page.Picking; pickPalParkTo() } else page = Page.Message(o as String)
            }
            loadIcons(f)
        }.start()
    }

    private fun pickPalParkTo() {
        Thread {
            val list = readableGames(onlyDs = true)
            runOnUiThread { palToPick = list }
        }.start()
    }

    /** Pal Park between [gba] and [ds] (both read), with [pick] in the GBA PC already picked. */
    private fun startPalPark(gba: Opened, ds: Opened, pick: com.pokedaisy.app.companion.data.save.BoxSlot? = null) {
        val st = com.pokedaisy.app.companion.ui.PalParkState(TradeSide(gba.name, gba.editor(), gba.gameCode), TradeSide(ds.name, ds.editor(), ds.gameCode))
        if (pick != null) { st.boxGba = pick.box; st.toggle(pick) }
        page = Page.PalPark(st, gba, ds)
        Thread { loadIcons(gba.rom); loadIcons(ds.rom) }.start()
    }

    private fun openPalPark(gbaRom: File, dsRom: File, pick: com.pokedaisy.app.companion.data.save.BoxSlot? = null) {
        val before = page
        page = Page.Loading
        Thread {
            val a = open(gbaRom)
            val b = open(dsRom)
            runOnUiThread {
                if (a is Opened && b is Opened) startPalPark(a, b, pick)
                else { AppToast.show(this, (a as? String) ?: (b as String), long = true); page = if (palParkOnly) Page.Message((a as? String) ?: (b as String)) else before }
            }
        }.start()
    }

    private fun leavePalPark() {
        if (backToCollection()) return
        if (palParkOnly) finish() else load()
    }

    private fun savePalPark(p: Page.PalPark) {
        if (saving) return
        saving = true
        Thread {
            val result = runCatching {
                SaveFileEdits.commitBoth(
                    this, prefs,
                    SaveFileEdits.Edit(p.gba.rom, p.gba.bytes, p.state.gba.editor.build()),
                    SaveFileEdits.Edit(p.ds.rom, p.ds.bytes, p.state.ds.editor.build()),
                )
            }.getOrElse { SaveFileEdits.Result.Failed(it.message ?: it.toString()) }
            runOnUiThread { saved(result) }
        }.start()
    }

    /**
     * MISSING: the other games' saves this one could get a Pokémon from (its own generation's, and a GBA game's for a DS
     * one through Pal Park), read off the UI thread, then what this Pokédex lacks.
     */
    private fun loadMissing(ready: Page.Ready) {
        val s = ready.state
        val loading = com.pokedaisy.app.companion.ui.MissingView(null, emptyList())
        s.missing = loading
        val target = TradeSide(ready.opened.name, s.editor, ready.opened.gameCode)
        val ds = ready.opened.ds != null
        val gen5 = ready.opened.gen5 != null
        val gb = ready.opened.gb != null
        val n3ds = ready.opened.n3ds != null
        Thread {
            // A Black / White save: the HeartGold / SoulSilver / Platinum saves (Poké Transfer) and the other Gen 5 ones (trades).
            // A Game Boy one: the other Game Boy games.
            // A 3DS one: the other 3DS games.
            val candidates = readableGames(except = ready.opened.rom, gen5 = gen5 || gb || n3ds).map { it.first }
                .filter { if (n3ds || SaveFileEdits.n3dsTitle(it) != null) n3ds && SaveFileEdits.n3dsTitle(it) != null else if (gb) SaveFileEdits.gameBoyCart(it) != null else if (SaveFileEdits.gameBoyCart(it) != null) false else if (gen5) SaveFileEdits.isDsEditable(it) || SaveFileEdits.isGen5(it) else if (ds) true else !SaveFileEdits.isDsEditable(it) }
            val missing = SaveLibrary.missing(target, candidates, { open(it) as? Opened }, ClosedSaves.Opened::tradeSide)
            runOnUiThread {
                if (page === ready && s.missing === loading) {
                    missingRoms = missing.sources.map { it.rom }
                    s.missing = com.pokedaisy.app.companion.ui.MissingView(missing.entries, missing.sides)
                }
            }
            missing.sources.forEach { loadIcons(it.rom) }
        }.start()
    }

    private fun getMissing(ready: Page.Ready, selected: MissingDex.Owned) {
        val state = ready.state
        when (val route = MissingTradeRoute.resolve(selected, missingRoms, state.changed, supportsTransfers = true)) {
            MissingTradeRoute.SaveChangesFirst -> {
                state.missing = null
                state.notice = tr("Save your changes first, then bring it over")
            }
            is MissingTradeRoute.Trade -> startTrade(route.partner, pick = route.secondPick, pickA = route.firstPick)
            is MissingTradeRoute.PalPark -> openPalPark(route.source, rom, route.pick)
            is MissingTradeRoute.PokeTransfer -> openTransfer(route.source, rom, pick = route.pick, back = true)
            null -> Unit
        }
    }

    override fun onResume() {
        super.onResume()
        OptionColors.inGame = false
        if (rereadCollection) { rereadCollection = false; if (page is Page.Collection) openCollection() }
    }

    private fun load(focus: com.pokedaisy.app.companion.data.save.MonRef? = null) {
        page = Page.Loading
        Thread {
            val next = when (val o = open(rom)) {
                is Opened -> Page.Ready(PcBoxesState(o.editor()).also { st ->
                    // From COLLECTION: on the Pokémon picked there.
                    focus?.let(st::focus)
                }, o)
                else -> Page.Message(o as String)
            }
            runOnUiThread { page = next }
            loadIcons(rom)
        }.start()
    }

    /** [rom]'s party icons from the ROM file: a DS cart's own archive (NdsArt.monIcons), a GBA ROM's tables when they're
     * known and check out (RomMonIcons); and a GBA ROM's 64x64 front pictures (RomMonSprites). Blocking; once per ROM. */
    private fun loadIcons(rom: File) {
        // A GBA ROM's front pictures, when its dex tables are known and check out. Looked for once per ROM: hashing a
        // ROM reads the whole file (an archive unpacked), and COLLECTION / MISSING call this for every save.
        val gba = !RomIdentity.isNds(rom) && SaveFileEdits.n3dsTitle(rom) == null
        val sha1 by lazy { RomIdentity.sha1(rom) }
        SaveFileEdits.gameBoyCart(rom)?.let { cart ->
            if (rom.absolutePath in icons) return
            val bytes = runCatching { (RomArchive.playable(rom, cacheDir) ?: rom).readBytes() }.getOrNull() ?: return
            val art = GbMonArt(cart, sha1.orEmpty(), bytes)
            runOnUiThread {
                icons[rom.absolutePath] = MonIconLoader { species, egg -> art.icon(species, egg)?.imageBitmap() }
                sprites[rom.absolutePath] = MonSpriteLoader { art.front(it)?.imageBitmap() }
            }
            return
        }
        if (gba && spritesTried.add(rom.absolutePath)) {
            val tables = RomMonSprites.tablesFor(sha1, RomIdentity.gameCode(rom), RomIdentity.revision(rom))
            if (tables != null) {
                val file = RomArchive.playable(rom, cacheDir) ?: rom
                val source = RomMonSprites.open(file.toOkioPath(), tables)
                if (source != null) runOnUiThread { sprites[rom.absolutePath] = MonSpriteLoader { source.get(it)?.imageBitmap() } }
            }
        }
        if (rom.absolutePath in icons) return
        val loader = saves.icons(rom) { sha1 } ?: return
        runOnUiThread { icons[rom.absolutePath] = loader }
    }

    private fun open(rom: File): Any = saves.open(rom)

    private fun openGen5(rom: File): Any = saves.openGen5(rom)

    private fun readableGames(except: File? = null, with: File? = null, onlyDs: Boolean? = null, gen5: Boolean = false) =
        saves.readableGames(except, with, onlyDs, gen5)

    private fun save(ready: Page.Ready) {
        if (saving) return
        saving = true
        Thread {
            val result = runCatching {
                SaveFileEdits.commit(this, prefs, rom, ready.opened.bytes, ready.state.editor.build())
            }.getOrElse { SaveFileEdits.Result.Failed(it.message ?: it.toString()) }
            runOnUiThread { saved(result) }
        }.start()
    }

    private fun saveTrade(t: Page.Trade) {
        if (saving) return
        saving = true
        Thread {
            val result = runCatching {
                SaveFileEdits.commitBoth(
                    this, prefs,
                    SaveFileEdits.Edit(t.a.rom, t.a.bytes, t.state.a.editor.build()),
                    SaveFileEdits.Edit(t.b.rom, t.b.bytes, t.state.b.editor.build()),
                )
            }.getOrElse { SaveFileEdits.Result.Failed(it.message ?: it.toString()) }
            runOnUiThread { saved(result) }
        }.start()
    }

    private fun saved(result: SaveFileEdits.Result) {
        saving = false
        when (result) {
            is SaveFileEdits.Result.Written -> {
                AppToast.show(this, tr("Saved. The previous save is in {0}", result.backup.parentFile?.name ?: SaveBackups.DIR_NAME), long = true)
                // Further edits start from the files as written.
                val t = page as? Page.Trade
                val pp = page as? Page.PalPark
                val tp = page as? Page.Transfer
                when {
                    tp != null -> openTransfer(tp.gen4.rom, tp.gen5.rom, back = transferFromEditor)
                    (tradeOnly || collectionOnly) && t != null -> reopenTrade(t.a.rom, t.b.rom)
                    (palParkOnly || collectionOnly) && pp != null -> openPalPark(pp.gba.rom, pp.ds.rom)
                    else -> load()
                }
            }
            is SaveFileEdits.Result.Failed -> AppToast.show(this, result.reason, long = true)
        }
    }

    /** TRADE: the library's other games whose saves the editor can read. */
    private fun pickPartner() {
        val from = tradeFrom?.rom ?: rom
        Thread {
            // Every game with a save it reads, the ones of another generation too (greyed out, saying why), after the
            // ones that can trade (the user's call: show why a game isn't there rather than leave it out).
            val list = readableGames(except = from, gen5 = true)
                .map { (file, name) -> Triple(file, name, cantTradeReason(from, file)) }
                .sortedBy { it.third != null }
            runOnUiThread {
                if (list.isEmpty()) AppToast.show(this, tr("No other game here has a save the save editor can read"), long = true)
                else partners = list
            }
        }.start()
    }

    /** Why [b] can't trade with [a] (null: it can): trades stay inside a generation, as in the games. */
    private fun cantTradeReason(a: File?, b: File): String? {
        fun gen(f: File) = when {
            SaveFileEdits.isGen5(f) -> 5
            SaveFileEdits.isDsEditable(f) -> 4
            // Red to Crystal trade with each other: Gold, Silver and Crystal's Time Capsule reaches Red, Blue and Yellow.
            SaveFileEdits.gameBoyCart(f) != null -> 2
            SaveFileEdits.n3dsTitle(f) != null -> if (com.pokedaisy.app.n3ds.N3dsSaveTables.layoutFor(SaveFileEdits.n3dsTitle(f)!!)!!.gen7) 7 else 6
            else -> 3
        }
        val ga = a?.let(::gen) ?: return null
        val gb = gen(b)
        // Sun, Moon and the Ultra games' saves are read only.
        if (ga == 7 || gb == 7) return tr("This game's save can only be looked at")
        if (ga == gb) return null
        if (ga == 2 || gb == 2) return tr("Another generation: Game Boy games trade only with each other")
        return when (setOf(ga, gb)) {
            setOf(3, 4) -> tr("Another generation: PAL PARK moves Pokémon from GBA to DS")
            setOf(4, 5) -> tr("Another generation: POKé TRANSFER moves Pokémon on")
            else -> tr("Another generation: these games can't trade")
        }
    }

    private fun startTrade(
        partner: File, pick: com.pokedaisy.app.companion.data.save.MonRef? = null, pickA: com.pokedaisy.app.companion.data.save.MonRef? = null,
    ) {
        val before = page
        val a = tradeFrom ?: (before as? Page.Ready)?.opened ?: return
        page = Page.Loading
        Thread {
            val next = when (val o = open(partner)) {
                is Opened -> {
                    val st = TradeState(a.tradeSide(), o.tradeSide())
                    // From MISSING: the Pokémon to bring already picked on the other side.
                    pick?.let { st.focus(it, firstSide = false) }
                    pickA?.let { st.focus(it, firstSide = true) }
                    Page.Trade(st, a, o)
                }
                else -> null.also { runOnUiThread { AppToast.show(this, o as String, long = true) } }
            }
            runOnUiThread {
                // An unreadable partner: TRADE SAVES asks again, the editor goes back to its game.
                if (next != null) page = next else if (tradeOnly) { page = Page.Picking; pickPartner() } else page = before
            }
            loadIcons(partner)
        }.start()
    }

    @Composable
    private fun Root() {
        val m = rememberGbaTextMetrics()
        when (val p = page) {
            is Page.Ready -> {
                val s = p.state
                BackHandler { if (!saving) s.back { if (!backToCollection()) finish() } }
                PcBoxesScreen(
                    s, gameName, m, onBack = { if (!backToCollection()) finish() }, onSave = { save(p) }, saving = saving,
                    icons = icons[rom.absolutePath], sprites = sprites[rom.absolutePath], onTrade = { pickPartner() },
                    onMissing = { loadMissing(p) }, onGet = { getMissing(p, it) },
                    onAddCard = { if (!saving) runCatching { pickCard.launch(arrayOf("*/*")) } },
                    linkSources = ::linkSources,
                )
            }
            is Page.Trade -> {
                val s = p.state
                BackHandler { if (!saving) s.back(::leaveTrade) }
                TradeScreen(
                    s, m, onBack = { leaveTrade() }, onSave = { saveTrade(p) }, saving = saving,
                    iconsA = icons[p.a.rom.absolutePath], iconsB = icons[p.b.rom.absolutePath],
                )
            }
            is Page.PalPark -> {
                val s = p.state
                BackHandler {
                    when {
                        s.confirmSave -> s.confirmSave = false
                        s.confirmDiscard -> s.confirmDiscard = false
                        s.changed -> s.confirmDiscard = true
                        else -> leavePalPark()
                    }
                }
                com.pokedaisy.app.companion.ui.PalParkScreen(
                    s, m, onBack = { leavePalPark() }, onSave = { savePalPark(p) }, saving = saving,
                    iconsGba = icons[p.gba.rom.absolutePath], iconsDs = icons[p.ds.rom.absolutePath],
                )
            }
            is Page.Collection -> {
                BackHandler { if (!p.state.back()) finish() }
                val withVault = androidx.compose.runtime.remember { FeatureFlags.vault(this) }
                val from = androidx.compose.runtime.remember(p.state.sides, icons.size) {
                    collectionVaultSides.mapNotNull { (rom, side) -> icons[rom.absolutePath]?.let { side to it } }
                }
                com.pokedaisy.app.companion.ui.CollectionScreen(
                    p.state, m, onBack = { finish() }, onVault = if (withVault) ::collectionVault else null, livingDex = withVault,
                    keptIcons = androidx.compose.runtime.remember(from) { if (from.isEmpty()) null else com.pokedaisy.app.companion.ui.vaultIcons(from) },
                    shadows = androidx.compose.runtime.remember(from) { if (from.isEmpty()) null else com.pokedaisy.app.companion.ui.dexIcons(from) },
                    icons = { i -> collectionOpened.getOrNull(i)?.let { icons[it.rom.absolutePath] } },
                    onOpen = { collectionOpen(it) }, onTrade = { collectionTrade(it) }, onPalPark = { collectionPalPark(it) },
                )
            }
            is Page.Transfer -> {
                val s = p.state
                BackHandler {
                    when {
                        s.confirmSave -> s.confirmSave = false
                        s.confirmDiscard -> s.confirmDiscard = false
                        s.changed -> s.confirmDiscard = true
                        else -> leaveTransfer()
                    }
                }
                com.pokedaisy.app.companion.ui.PokeTransferScreen(s, m, onBack = { leaveTransfer() }, onSave = { saveTransfer(p) }, saving = saving,
                    iconsGen4 = icons[p.gen4.rom.absolutePath], iconsGen5 = icons[p.gen5.rom.absolutePath],
                )
            }
            Page.Loading -> MessagePage(tr("Reading the save…"), m, loading = true)
            // Picking: a pick-list over the title, or (while the library's saves are still being read, which takes a while
            // with many games) the rocking ball and a line saying so.
            Page.Picking -> if (listOf(partners, firstPick, editPick, palFromPick, palToPick, transferFromPick, transferToPick).all { it == null })
                MessagePage(tr("Looking at your games' saves…"), m, loading = true)
                else MessagePage("", m)
            is Page.Message -> MessagePage(p.text, m)
        }
        firstPick?.let { list ->
            OptionSelector(
                tk("TRADE FROM"), list.indices.toList(), -1, { list[it].second }, m,
                onPick = { firstPick = null; openTradeFrom(list[it].first) },
                onDismiss = { finish() },
            )
        }
        editPick?.let { list ->
            OptionSelector(
                tk("PICK A GAME"), list.indices.toList(), -1, { list[it].second }, m,
                onPick = { editPick = null; openGame(list[it].first) },
                onDismiss = { finish() },
            )
        }
        palFromPick?.let { list ->
            OptionSelector(
                tk("BRING FROM"), list.indices.toList(), -1, { list[it].second }, m,
                onPick = { palFromPick = null; openPalParkFrom(list[it].first) },
                onDismiss = { finish() },
            )
        }
        palToPick?.let { list ->
            OptionSelector(
                tk("BRING TO"), list.indices.toList(), -1, { list[it].second }, m,
                onPick = { palToPick = null; val from = palFrom; if (from != null) openPalPark(from.rom, list[it].first, palPick) },
                onDismiss = { palToPick = null; palFrom = null; if (collectionOnly) palPick = null else pickPalParkFrom() },
            )
        }
        transferFromPick?.let { list ->
            OptionSelector(
                tk("SEND FROM"), list.indices.toList(), -1, { list[it].second }, m,
                onPick = { transferFromPick = null; transferFrom = list[it].first; pickTransferTo() },
                onDismiss = { finish() },
            )
        }
        transferToPick?.let { list ->
            OptionSelector(
                tk("SEND TO"), list.indices.toList(), -1, { list[it].second }, m,
                onPick = { transferToPick = null; transferFrom?.let { from -> openTransfer(from, list[it].first) } },
                onDismiss = { transferToPick = null; transferFrom = null; pickTransferFrom() },
            )
        }
        // The trade's other game: from TRADE SAVES BACK picks the first one again; in the editor it just closes.
        partners?.let { list ->
            OptionSelector(
                tk("TRADE WITH"), list.indices.toList(), -1, { list[it].second }, m,
                onPick = { if (list[it].third == null) { partners = null; startTrade(list[it].first, pickA = collectionTradePick); collectionTradePick = null } },
                enabled = { list[it].third == null }, subtitle = { list[it].third },
                onDismiss = {
                    partners = null
                    if (collectionOnly) { tradeFrom = null; collectionTradePick = null } else if (tradeOnly) { tradeFrom = null; pickFirst() }
                },
            )
        }
    }

    @Composable
    private fun MessagePage(text: String, m: com.pokedaisy.app.companion.ui.GbaTextMetrics, loading: Boolean = false) {
        BackHandler { finish() }
        Box(Modifier.fillMaxSize()) {
            AppBackdrop()
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                com.pokedaisy.app.companion.ui.ToolHeader(when { tradeOnly -> tk("TRADE SAVES"); palParkOnly -> tk("PAL PARK"); collectionOnly -> tk("COLLECTION"); transferOnly -> tk("POKé TRANSFER"); else -> tk("SAVE EDITOR") }, when { tradeOnly -> "TRADE"; palParkOnly -> "PALPARK"; collectionOnly -> "COLLECTION"; transferOnly -> "TRANSFER"; else -> "EDIT" }, m, trailing = gameName, onBack = { finish() })
                Spacer(Modifier.height(m.u * 4))
                // A pick-list over it (Picking): the title alone.
                if (text.isNotEmpty()) OptionListWindow(m, Modifier.fillMaxWidth()) {
                    androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        // The app's "working on it": the rocking ball, while saves are read.
                        if (loading) com.pokedaisy.app.companion.ui.RockingPokeBall(
                            Modifier.padding(start = m.u * 4).size(m.lineHeight * 1.4f),
                        )
                        GbaText(text, OptionColors.label, OptionColors.labelShadow, m, maxLines = Int.MAX_VALUE, modifier = Modifier.padding(m.u * 4))
                    }
                }
            }
        }
    }

    companion object {
        const val EXTRA_ROM = "rom"
        /** TOOLS > TRADE SAVES: no [EXTRA_ROM], the two games picked first, then the trade alone. */
        const val EXTRA_TRADE = "trade"
        /** TOOLS > SAVE EDITOR: no [EXTRA_ROM], the game picked first. */
        const val EXTRA_PICK = "pick"
        /** TOOLS > PAL PARK: no [EXTRA_ROM], the GBA game and the DS game picked, then Pal Park alone. */
        const val EXTRA_PAL_PARK = "pal_park"
        /** TOOLS > COLLECTION: no [EXTRA_ROM], every save's Pokémon in one list, OPEN / TRADE / PAL PARK from it. */
        const val EXTRA_COLLECTION = "collection"
        /** TOOLS > POKé TRANSFER: no [EXTRA_ROM], the HeartGold / SoulSilver / Platinum game then the Black / White one, then the transfer alone. */
        const val EXTRA_POKE_TRANSFER = "poke_transfer"
    }
}
