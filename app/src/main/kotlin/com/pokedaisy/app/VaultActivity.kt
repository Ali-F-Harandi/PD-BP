package com.pokedaisy.app

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.companion.data.NdsArt
import com.pokedaisy.app.companion.data.localNow
import com.pokedaisy.app.companion.data.save.BoxSlot
import com.pokedaisy.app.companion.data.save.Gen4GameData
import com.pokedaisy.app.companion.data.save.VaultBook
import com.pokedaisy.app.companion.data.save.VaultDesk
import com.pokedaisy.app.companion.data.save.VaultSide
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.AppBackdrop
import com.pokedaisy.app.companion.ui.BackgroundTasksOver
import com.pokedaisy.app.companion.ui.FocusJump
import com.pokedaisy.app.companion.ui.FocusStarts
import com.pokedaisy.app.companion.ui.LocalFocusStarts
import com.pokedaisy.app.companion.ui.LocalOverlayStack
import com.pokedaisy.app.companion.ui.MonIconLoader
import com.pokedaisy.app.companion.ui.OptionColors
import com.pokedaisy.app.companion.ui.OverlayStack
import com.pokedaisy.app.companion.ui.RockingPokeBall
import com.pokedaisy.app.companion.ui.SaveEditorText
import com.pokedaisy.app.companion.ui.SnowOver
import com.pokedaisy.app.companion.ui.ToolHeader
import com.pokedaisy.app.companion.ui.VaultGame
import com.pokedaisy.app.companion.ui.VaultIcons
import com.pokedaisy.app.companion.ui.VaultProblem
import com.pokedaisy.app.companion.ui.VaultProblemScreen
import com.pokedaisy.app.companion.ui.VaultScreen
import com.pokedaisy.app.companion.ui.VaultState
import com.pokedaisy.app.companion.ui.rememberGbaTextMetrics
import com.pokedaisy.app.companion.ui.theme.AppTheme
import com.pokedaisy.app.companion.ui.vaultIcons
import java.io.File
import java.util.concurrent.Executors
import okio.Path.Companion.toOkioPath

/**
 * TOOLS > VAULT: the player's own boxes outside every game ([VaultFiles]), with a game's save open beside them. The games
 * are closed while it's in front, like the SAVE EDITOR's ([SaveEditorActivity]), and the Vault and every save it changed are
 * written together ([SaveFileEdits.commitVault]). Files are read and written on one thread of its own, in order.
 */
class VaultActivity : ComponentActivity() {
    private sealed class Page {
        data object Loading : Page()
        class Ready(val files: VaultFiles, val opened: VaultFiles.Opened.Ready, val state: VaultState) : Page() {
            /** The games beside this Vault as they were read for it: the bytes a write expects to still find. Kept while the
             * page is up, whatever [VaultActivity.opened] has read since: their changes were made on these. */
            val inUse = java.util.concurrent.ConcurrentHashMap<String, ClosedSaves.Opened>()
        }
        class Problem(val why: VaultProblem, val files: VaultFiles) : Page()
        /** An interrupted save that couldn't be put right. */
        class Message(val text: String) : Page()
    }

    private lateinit var prefs: Prefs
    private val saves by lazy { ClosedSaves(this, prefs) }
    private val work = Executors.newSingleThreadExecutor()
    private var page by mutableStateOf<Page>(Page.Loading)
    /** Each game as last read, by its save file. */
    private val opened = java.util.concurrent.ConcurrentHashMap<String, ClosedSaves.Opened>()
    private val roms = java.util.concurrent.ConcurrentHashMap<String, File>()
    private val icons = mutableStateMapOf<String, MonIconLoader>()
    /** A Gen 4 cart's data, for the step on to Black and White. */
    @Volatile private var gen4: Gen4GameData? = null

    private val overlays = OverlayStack()
    private val starts = FocusStarts()
    private var composeHasFocus = false
    private var backTaken = false

    /** A key is being handed out: it places the cursor itself. */
    private var inKeyDispatch = false

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        inKeyDispatch = true
        try {
            return saveEditorKey(this, event, overlays, starts, composeHasFocus, { backTaken }, { backTaken = it }) ?: super.dispatchKeyEvent(event)
        } finally {
            inKeyDispatch = false
        }
    }

    private val exportTo = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri -> uri?.let(::export) }
    private val importFrom = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(::import) }
    private val pickFolder = registerForActivityResult(StorageAccess.PickFolder()) { uri ->
        if (uri != null) StorageAccess.treePath(uri)?.let { moveTo(File(it)) } ?: toast(tr("Pick a folder on the device's storage or its SD card"))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        com.pokedaisy.app.companion.i18n.L10n.apply(prefs.appLanguage, null)
        FeatureFlags.applySaveEditorHacks(this)
        if (savedInstanceState == null) openAt = intent?.getStringExtra(EXTRA_AT)?.split(':')?.mapNotNull { it.toIntOrNull() }
            ?.takeIf { it.size == 2 }?.let { BoxSlot(it[0], it[1]) }
        edgeToEdge()
        setContent {
            AppTheme { EdgePage(inside = true) { SnowOver { BackgroundTasksOver { SaveEditorText {
                CompositionLocalProvider(LocalOverlayStack provides overlays, LocalFocusStarts provides starts) {
                    Box(Modifier.fillMaxSize().onFocusChanged { composeHasFocus = it.hasFocus }) { Root() }
                }
            } } } } }
        }
        // Android keeps the press that ends touch mode to itself and focuses whatever comes first (the Vault's box arrow): the
        // page's own landing instead, else the thing last tapped, else where it starts.
        onTouchModeLeft(this, wanted = { !inKeyDispatch }) {
            val to = FocusJump.take() ?: FocusJump.takeFrom()
            if (to == null || runCatching { to.requestFocus() }.isFailure) starts.focusNewest()
        }
        load()
    }

    override fun onResume() {
        super.onResume()
        OptionColors.inGame = false
    }

    override fun onStop() {
        (page as? Page.Ready)?.let { prefs.vaultBox = it.state.boxVault }
        super.onStop()
    }

    override fun onDestroy() {
        work.shutdown()
        super.onDestroy()
    }

    /** The place to open on ([EXTRA_AT]), once. */
    @Volatile private var openAt: BoxSlot? = null

    companion object {
        /** "box:slot": the Vault opened with the Pokémon there picked. */
        const val EXTRA_AT = "at"
    }

    private fun toast(text: String) = AppToast.show(this, text, long = true)

    /** [block] on the files' thread, in turn. */
    private fun inTurn(block: () -> Unit) { if (!work.isShutdown) work.execute(block) }

    // ---- Opening ----

    /** The Vault read, then the library's games. [before]: the page it follows, whose places on screen it keeps. */
    private fun load(before: VaultState? = null, notice: String? = null) {
        page = Page.Loading
        val game = before?.gameKey
        inTurn {
            val o = runCatching { VaultStore.open(this, prefs) }.getOrNull()
            val next = when (val v = o?.second) {
                null -> Page.Message(ClosedSaveEdits.recoveryError())
                is VaultFiles.Opened.Ready -> Page.Ready(o.first, v, VaultState(VaultDesk(v.bytes)).also { s ->
                    s.place = o.first.file.parent.toString()
                    s.goesWithApp = VaultStore.goesWithTheApp(this, prefs)
                    s.gen4 = { gen4 }
                    s.hideMissing = prefs.hidesSpoilersAnywhere()
                    s.games = before?.games
                    s.boxVault = before?.boxVault?.coerceAtMost(v.book.boxes.lastIndex) ?: v.book.openingBox(prefs.vaultBox)
                    // From COLLECTION: on the Pokémon picked there.
                    openAt?.let { at -> if (v.book.stored(at) != null) s.goTo(at) }
                    openAt = null
                    s.notice = if (v.restored) tr("The Vault's file was damaged or gone, so this is its newest copy") else notice
                })
                VaultFiles.Opened.Missing -> Page.Problem(VaultProblem.MISSING, o.first)
                VaultFiles.Opened.Damaged -> Page.Problem(VaultProblem.DAMAGED, o.first)
                VaultFiles.Opened.Newer -> Page.Problem(VaultProblem.NEWER, o.first)
                VaultFiles.Opened.NoAccess -> Page.Problem(VaultProblem.NO_ACCESS, o.first)
            }
            runOnUiThread { page = next }
            if (next is Page.Ready) {
                (game?.let { openedNow(it) } as? ClosedSaves.Opened)?.let { o ->
                    val side = side(o)
                    runOnUiThread {
                        next.inUse[game] = o
                        next.state.show(game, side)
                        next.state.boxGame = before.boxGame
                        next.state.notice = notice
                    }
                }
                // Apart from the files' thread: a library of many games takes a while, and SAVE mustn't wait for it. Started once
                // the page is up (these run in turn): it stops when its page isn't the one shown.
                runOnUiThread { Thread { readAll(next) }.start() }
            }
        }
    }

    /** Every game whose save it can open: their names, then the saves (where a Pokémon could go, which one has it) and sprites. */
    private fun readAll(p: Page.Ready) {
        val games = saves.readableGames(gen5 = true).filter { (rom) -> SaveFileEdits.n3dsTitle(rom)?.let { com.pokedaisy.app.n3ds.N3dsSaveTables.layoutFor(it)?.gen7 } != true }.mapNotNull { (rom, title) ->
            // Two ROMs on one save file are one game here: it can only be open once.
            runCatching { SaveFileEdits.saveOf(this, prefs, rom).canonicalPath }.getOrNull()?.let { key -> Triple(key, rom, title) }
        }.distinctBy { it.first }
        for ((key, rom) in games) roms[key] = rom
        runOnUiThread { p.state.games = games.map { VaultGame(it.first, it.third) } }
        cart4(games.map { it.second })
        val sides = LinkedHashMap<String, VaultSide>()
        for ((key) in games) {
            if (page !== p || work.isShutdown) return
            (openedNow(key) as? ClosedSaves.Opened)?.let { sides[key] = side(it) }
        }
        runOnUiThread { p.state.savesRead(sides) }
        for ((key) in games) {
            if (page !== p || work.isShutdown) return
            loadIcons(key)
        }
    }

    private fun side(o: ClosedSaves.Opened) = VaultSide.of(o.editor(), o.name, o.gameCode)

    /** [key]'s save as read before while its file still holds just that, else read again: an [ClosedSaves.Opened], or why
     * there's none. Blocking. */
    private fun openedNow(key: String): Any {
        opened[key]?.let { o -> if (runCatching { File(key).readBytes().contentEquals(o.bytes) }.getOrDefault(false)) return o }
        val rom = roms[key] ?: return tr("Can't read the save {0}", key)
        return runCatching { saves.open(rom) }.getOrElse { tr("Can't read the save {0}", key) }
            .also { if (it is ClosedSaves.Opened) opened[key] = it else opened.remove(key) }
    }

    /** A Gen 4 game's own data, a retail one's first: from any of the library's carts, with a save or not. */
    private fun cart4(withSaves: List<File>) {
        if (gen4 != null) return
        val carts = (withSaves + RomFolder.libraryRoms(this, prefs)).distinct().filter { SaveFileEdits.isDsEditable(it) }
        gen4 = carts.firstNotNullOfOrNull { rom ->
            runCatching { NdsArt.readSaveTables((RomArchive.playable(rom, cacheDir) ?: rom).toOkioPath()) }.getOrNull()
                ?.takeIf { it.family == com.pokedaisy.app.companion.data.save.RETAIL }
        }
    }

    private fun loadIcons(key: String) {
        if (key in icons) return
        val rom = roms[key] ?: return
        val loader = runCatching { saves.icons(rom) }.getOrNull() ?: return
        runOnUiThread { icons[key] = loader }
    }

    /** The game picked: its save read (again), then beside the Vault. */
    private fun openGame(key: String) {
        val p = page as? Page.Ready ?: return
        // Already beside this Vault: as it was left, with its changes.
        p.state.desk.game(key)?.let { p.state.show(key, it); return }
        if (p.state.desk.changedGames.size >= VaultDesk.MAX_GAMES) { toast(tr("Save first: that's as many games as one save takes")); return }
        p.state.opening = true
        // Its own thread: the library's saves may still be being read one by one.
        Thread {
            val o = openedNow(key)
            val side = (o as? ClosedSaves.Opened)?.let { if (gen4 == null && it.gen5 != null) cart4(emptyList()); side(it) }
            runOnUiThread {
                if (page !== p) return@runOnUiThread
                p.state.opening = false
                if (side != null) { p.inUse[key] = o; p.state.show(key, side) } else toast(o as String)
            }
            loadIcons(key)
        }.start()
    }

    // ---- Writing ----

    private fun save(p: Page.Ready) {
        if (p.state.saving) return
        p.state.saving = true
        inTurn {
            val desk = p.state.desk
            val result = runCatching {
                val edits = desk.changedGames.map { (key, side) ->
                    val o = p.inUse.getValue(key)
                    SaveFileEdits.Edit(o.rom, o.bytes, side.editor.build())
                }
                SaveFileEdits.commitVault(this, prefs, p.files, p.opened, desk.book, edits)
            }.getOrElse { SaveFileEdits.Result.Failed(it.message ?: it.toString()) }.let {
                // Its card was taken out since: nothing was written, and "the save changed" would send the player looking there.
                if (it is SaveFileEdits.Result.Failed && !p.files.exists) SaveFileEdits.Result.Failed(
                    tr("Your Vault isn't where it was: {0}. If it's on an SD card, put the card back in. If you moved it, pick its folder.", p.files.file.parent.toString()),
                ) else it
            }
            runOnUiThread {
                p.state.saving = false
                when (result) {
                    is SaveFileEdits.Result.Written -> load(before = p.state, notice = tr("Saved"))
                    is SaveFileEdits.Result.Failed -> toast(result.reason)
                }
            }
        }
    }

    private fun export(to: Uri) {
        val p = page as? Page.Ready ?: return
        inTurn {
            val ok = runCatching { contentResolver.openOutputStream(to, "wt")!!.use { it.write(p.opened.bytes) } }.isSuccess
            runOnUiThread { toast(if (ok) tr("The Vault is exported") else tr("Can't write that file")) }
        }
    }

    private fun import(from: Uri) {
        val p = page as? Page.Ready ?: return
        inTurn {
            val bytes = runCatching {
                contentResolver.openInputStream(from)!!.use { s ->
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(1 shl 16)
                    while (true) {
                        val n = s.read(buf)
                        if (n < 0) break
                        // Longer than any Vault: read as no Vault at all.
                        if (out.size() + n > VaultBook.MAX_BYTES) return@use ByteArray(0)
                        out.write(buf, 0, n)
                    }
                    out.toByteArray()
                }
            }.getOrNull()
            runOnUiThread { if (bytes == null) toast(tr("Can't read that file")) else if (page === p) p.state.import(bytes) }
        }
    }

    // ---- The folder ----

    private fun askFolder() {
        if (!StorageAccess.hasAllFilesAccess(this)) {
            StorageAccess.requestAllFilesAccess(this)
            toast(tr("Grant \"All files access\", then tap the button again"))
        } else pickFolder.launch(null)
    }

    /** The Vault to [folder], in a folder of its own there; or the one already there opened, when this one is empty or won't open. */
    private fun moveTo(folder: File) {
        val p = page
        val here = (p as? Page.Ready)?.files ?: (p as? Page.Problem)?.files ?: return
        page = Page.Loading
        inTurn {
            val dir = if (VaultStore.files(folder).exists) folder else File(folder, VaultStore.FOLDER)
            val there = runCatching { VaultStore.files(dir) }.getOrNull()
            val empty = p is Page.Problem || (p as Page.Ready).opened.book.let { it.size == 0 && it.out.isEmpty() }
            val said = when {
                there == null -> tr("The app can't write in that folder")
                there.file == here.file -> null
                there.exists && empty -> { prefs.vaultDir = dir.absolutePath; null }
                there.exists -> tr("There's another Vault in that folder. EXPORT this one, then IMPORT it there.")
                p is Page.Problem -> tr("There's no Vault in that folder")
                here.moveTo(there) -> { prefs.vaultDir = dir.absolutePath; tr("The Vault is in {0} now", dir.path) }
                else -> tr("The app can't write in that folder")
            }
            runOnUiThread { load(before = (p as? Page.Ready)?.state, notice = said) ; if (said != null && p is Page.Problem) toast(said) }
        }
    }

    private fun startOver(p: Page.Problem) {
        page = Page.Loading
        inTurn {
            // Where it was, else (a card that's out) among the app's own files, where one that's there already is opened.
            val own = VaultStore.files(VaultStore.own(this))
            val at = listOf(p.files, own).firstOrNull { f -> runCatching { if (f === own && f.exists) f.open(known = true) else f.startOver() }.getOrNull() is VaultFiles.Opened.Ready }
            if (at != null) prefs.vaultDir = at.file.parent.toString()
            runOnUiThread { load() }
        }
    }

    // ---- The page ----

    /** The games read so far whose sprites are loaded: what the stored Pokémon ([vaultIcons]) and LIVING DEX's are drawn from. */
    private fun withIcons(p: Page.Ready): List<Pair<VaultSide, MonIconLoader>> {
        val sides = p.state.saves.orEmpty() + listOfNotNull(p.state.gameKey?.let { k -> p.state.game?.let { k to it } })
        return sides.mapNotNull { (key, side) -> icons[key]?.let { side to it } }
    }

    @Composable
    private fun Root() {
        val m = rememberGbaTextMetrics()
        when (val p = page) {
            is Page.Ready -> {
                val s = p.state
                BackHandler { if (!s.saving) s.back(::finish) }
                val from = androidx.compose.runtime.remember(p, s.saves, s.gameKey, icons.size) { withIcons(p) }
                val stored: VaultIcons? = androidx.compose.runtime.remember(from) { if (from.isEmpty()) null else vaultIcons(from) }
                val shadows = androidx.compose.runtime.remember(from) { if (from.isEmpty()) null else com.pokedaisy.app.companion.ui.dexIcons(from) }
                VaultScreen(
                    s, m, onBack = ::finish, onSave = { save(p) }, onGame = ::openGame,
                    gameIcons = s.gameKey?.let { icons[it] }, icons = stored,
                    onExport = { runCatching { exportTo.launch("pokedaisy-${localNow().date}.${VaultFiles.EXTENSION}") } },
                    onImport = { runCatching { importFrom.launch(arrayOf("*/*")) } },
                    onFolder = ::askFolder, shadows = shadows,
                )
            }
            is Page.Problem -> {
                BackHandler { finish() }
                VaultProblemScreen(
                    p.why, p.files.file.parent.toString(), m, onBack = ::finish, onRetry = { load() }, onFolder = ::askFolder,
                    onAccess = if (StorageAccess.hasAllFilesAccess(this)) null else { { StorageAccess.requestAllFilesAccess(this) } },
                    onStartOver = { startOver(p) },
                )
            }
            is Page.Message, Page.Loading -> {
                BackHandler { finish() }
                Box(Modifier.fillMaxSize()) {
                    AppBackdrop()
                    Column(Modifier.fillMaxSize().padding(16.dp)) {
                        ToolHeader(tk("VAULT"), "VAULT", m, onBack = { finish() })
                        Spacer(Modifier.height(m.u * 4))
                        if (p is Page.Message) com.pokedaisy.app.companion.ui.GbaText(
                            p.text, OptionColors.onBackdrop, OptionColors.onBackdropShadow, m, maxLines = Int.MAX_VALUE,
                        ) else RockingPokeBall(Modifier.size(m.lineHeight * 1.6f))
                    }
                }
            }
        }
    }
}
