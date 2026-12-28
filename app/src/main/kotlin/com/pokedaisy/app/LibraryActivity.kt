package com.pokedaisy.app

import com.pokedaisy.app.companion.ui.BackgroundTasks
import com.pokedaisy.app.companion.ui.LibraryMenuItem as RomMenuItem

import com.pokedaisy.app.companion.SaveImportFlow
import okio.Path.Companion.toOkioPath
import okio.source
import com.pokedaisy.app.companion.data.LibraryView
import com.pokedaisy.app.companion.data.RomCategory
import com.pokedaisy.app.companion.ui.produceKeyedState
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.Key
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.DpSize
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image as CoverImage
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.SideEffect
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import com.pokedaisy.app.companion.ui.LibraryBackup
import com.pokedaisy.app.companion.ui.LibraryBackupActions
import com.pokedaisy.app.companion.ui.LibraryBackupsDialog
import com.pokedaisy.app.companion.ui.LibraryLoadSaveDialog
import com.pokedaisy.app.companion.ui.LibraryIcons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Star
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.KeyCapture
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.LOGO_PALETTE
import com.pokedaisy.app.companion.ui.LOGO_ROWS
import com.pokedaisy.app.companion.ui.PixelArt
import com.pokedaisy.app.companion.ui.AppBackdrop
import com.pokedaisy.app.companion.ui.BackdropText
import com.pokedaisy.app.companion.ui.GbaText
import com.pokedaisy.app.companion.ui.GbaTextMetrics
import com.pokedaisy.app.companion.ui.OptionBadge
import com.pokedaisy.app.companion.ui.OptionButton
import com.pokedaisy.app.companion.ui.OptionColors
import com.pokedaisy.app.companion.ui.OptionConfirm
import com.pokedaisy.app.companion.ui.OptionLine
import com.pokedaisy.app.companion.ui.OptionListWindow
import com.pokedaisy.app.companion.ui.OptionOverlay
import com.pokedaisy.app.companion.ui.OptionSelector
import com.pokedaisy.app.companion.ui.LibraryRenameDialog
import com.pokedaisy.app.companion.ui.OptionTitleWindow
import com.pokedaisy.app.companion.ui.drawLayeredFrame
import com.pokedaisy.app.companion.ui.rememberGbaTextMetrics
import com.pokedaisy.app.companion.ui.theme.AppTheme
import com.pokedaisy.app.companion.ui.theme.gbaFocusRing
import com.pokedaisy.app.companion.ui.theme.windowOn
import java.io.File
import com.pokedaisy.app.companion.ui.PixelRoundedShape

/** Square ratio matching SteamGridDB's icons (not its portrait "grid" box
 * art — those looked wrong stretched/cropped into a list row, and icons are
 * both simpler to fetch and a better fit for a compact list/grid of ROMs
 * anyway) — every cover, fetched or manually picked, is normalized to this. */
private const val ICON_ASPECT = 1f

/** The BLOCKED tag ([com.pokedaisy.app.companion.data.BlockedGames]): black, white text, in both looks. */
internal val BLOCKED_BADGE = com.pokedaisy.app.companion.ui.LibraryBadgeColors.blocked
internal val BLOCKED_BADGE_SHADOW = com.pokedaisy.app.companion.ui.LibraryBadgeColors.blockedShadow

/**
 * Launcher screen: pick a ROM to play, or import one. ROMs live in
 * `Android/data/<pkg>/files/roms/`; a save + savestates folder is keyed per ROM
 * by CRC32, so importing/removing ROMs never disturbs progress.
 */
class LibraryActivity : ComponentActivity() {

    private lateinit var prefs: Prefs
    private val libraryPreferences by lazy { com.pokedaisy.app.companion.LibraryPreferences(prefs, RomAdded.forContext(this)) }
    private lateinit var romsDir: File
    private lateinit var coversDir: File
    private val library = com.pokedaisy.app.companion.LibraryCoordinator({ libraryPreferences },
        settings = { page ->
            if (page == "HELP") startActivity(Intent(this, SettingsActivity::class.java)
                .putExtra(SettingsActivity.EXTRA_SCREEN, SettingsActivity.SCREEN_HELP))
            else launchSettings(cloud = page == "CLOUD")
        }, changed = { change ->
            // A LIBRARY VIEW picked: the launcher gives way to an immersive one, and comes back for LIST / GRID.
            if (change == com.pokedaisy.app.companion.LibraryCoordinator.Change.GRID) syncLauncher()
            if (change == com.pokedaisy.app.companion.LibraryCoordinator.Change.VIEW ||
                change == com.pokedaisy.app.companion.LibraryCoordinator.Change.SORT ||
                change == com.pokedaisy.app.companion.LibraryCoordinator.Change.QUERY && launcherOn) refreshLauncherGames()
            // A new order: the D-pad is on its first game. A new view goes to the games by itself (GamesFocus).
            if (change == com.pokedaisy.app.companion.LibraryCoordinator.Change.SORT) libraryFocus.toGames(top = true)
        })

    private val importRom = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { startImport(it, play = false) }
    }

    /** PATCH A ROM: a .bps / .xdelta applied to a ROM the library has (internal for ui-preview). */
    private val patcherDelegate = lazy {
        AndroidRomPatches(this) { out ->
            generateAutoCoverAsync(out)
            identifyGames()
            bump()
        }
    }
    internal val patcher by patcherDelegate

    /** TOOLS > RANDOMIZE: a shuffled new game made from one of the player's own carts (internal for ui-preview). */
    private val randomizerDelegate = lazy {
        AndroidRomRandomize.flow(this, { prefs }) { out ->
            generateAutoCoverAsync(out)
            identifyGames()
            bump()
        }
    }
    internal val randomizer by randomizerDelegate

    /** SETTINGS opened as the rail's / bar's tab: its own GAMES / TOOLS come back here as the place to show. */
    private val settingsTab = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        when (r.data?.getStringExtra(SettingsActivity.EXTRA_SECTION)) {
            com.pokedaisy.app.companion.ui.LibrarySection.TOOLS.name -> { toolsOpen = true; launcher.toolCursor = 0 }
            com.pokedaisy.app.companion.ui.LibrarySection.GAMES.name -> { toolsOpen = false; libraryFocus.toGames() }
        }
    }

    /** The library's window first has the focus: the D-pad starts on the games, not on the header (the user's call, 2026-12-17). */
    private var opened = false
    /** [dispatchKeyEvent] is at work: it places the focus itself as it leaves touch mode. */
    private var inKeyDispatch = false

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && !opened) {
            opened = true
            // With buttons there, out of touch mode at once: the game's focus ring shows, and the first press moves on
            // from it. Android keeps the press that leaves touch mode to itself, focusing whatever comes first (the rail).
            if (Controllers.anyConnected()) leaveTouchMode(this)
            libraryFocus.toGames()
            // Left by such a press later on (the app came back untouched): onto the games, after Android's pick.
            onTouchModeLeft(this, wanted = { !inKeyDispatch && !libraryFocus.inside }) {
                if (setup == null && !libraryDialogOpen && !launcherOn) libraryFocus.land()
            }
        }
    }

    private val pickPatch = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { patcher.start(it) }
    }

    /** TEXTURE PACK (a 3DS game's menu): the game it's open for, and what its window shows. */
    private var texturePackRom: File? = null
    internal var texturePack by mutableStateOf<com.pokedaisy.app.companion.ui.TexturePackView?>(null)

    /** Azahar's user folder ([com.pokedaisy.app.n3ds.N3dsSaves.root]). */
    private fun n3dsRoot() = com.pokedaisy.app.n3ds.N3dsSaves.root(this)

    private fun showTexturePack(rom: File, working: Float? = null, error: String? = null) {
        texturePackRom = rom
        val label = romLabel(rom)
        Thread({
            val titleId = com.pokedaisy.app.n3ds.N3dsCart.header(rom)?.titleId
            val info = titleId?.let { com.pokedaisy.app.n3ds.N3dsTexturePack.installed(n3dsRoot(), it) }
            val view = com.pokedaisy.app.companion.ui.TexturePackView(label, info?.textures, info?.bytes ?: 0, info?.author.orEmpty(), info?.version.orEmpty(), working, error)
            runOnUiThread { if (texturePackRom == rom) texturePack = view }
        }, "pokedaisy-texture-pack").start()
    }

    /** A core to download before its games run ([NativePacks]): the pack, what runs once it's here, and the window. */
    private var packAsk: Pair<NativePacks.Pack, () -> Unit>? = null
    internal var packView by mutableStateOf<com.pokedaisy.app.companion.ui.PackDownloadView?>(null)

    private fun packText(pack: NativePacks.Pack): String {
        val size = com.pokedaisy.app.companion.ui.RomPatchFlow.sizeText(pack.gzipSize)
        return if (pack.id == NativePacks.N3DS) tr("3DS games need one more part of the app, a {0} download. It's downloaded once for this version of the app and kept.", size)
        else if (pack.id == NativePacks.N3DS_RF) tr("3DS CORE is on AZAHAR RF, which needs its own part of the app, a {0} download. It's downloaded once for this version of the app and kept.", size)
        else tr("PC games need their core, a {0} download. It's downloaded once and kept.", size)
    }

    /** Asks to download [pack] under [title]; [then] runs once it's here. */
    private fun askPack(pack: NativePacks.Pack, title: String, then: () -> Unit) {
        packAsk = pack to then
        packView = com.pokedaisy.app.companion.ui.PackDownloadView(title, packText(pack))
    }

    private fun downloadPack() {
        val (pack, then) = packAsk ?: return
        val title = packView?.title.orEmpty()
        packView = com.pokedaisy.app.companion.ui.PackDownloadView(title, packText(pack), working = 0f)
        Thread({
            val error = try {
                var last = -1
                NativePacks.download(this, pack) { p ->
                    val percent = (p * 100).toInt()
                    if (percent != last) {
                        last = percent
                        runOnUiThread { if (packAsk?.first === pack) packView = com.pokedaisy.app.companion.ui.PackDownloadView(title, packText(pack), working = p) }
                    }
                }
                null
            } catch (e: NativePacks.Failed) { e.reason }
            runOnUiThread {
                if (packAsk?.first !== pack) return@runOnUiThread
                if (error == null) {
                    packAsk = null
                    packView = null
                    then()
                } else {
                    packView = com.pokedaisy.app.companion.ui.PackDownloadView(title, packText(pack), error = tr(error))
                }
            }
        }, "pokedaisy-pack").start()
    }

    /** WII KEYS: the Wii disc waiting for the player's keys.bin ([com.pokedaisy.app.wii.WiiKeys]), and why the last pick
     * was refused. */
    internal var wiiKeysFor by mutableStateOf<File?>(null)
    internal var wiiKeysError by mutableStateOf<String?>(null)

    private val pickWiiKeys = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val rom = wiiKeysFor
        if (uri == null || rom == null || RomIntake.isOwn(this, uri)) return@registerForActivityResult
        Thread({
            val keys = com.pokedaisy.app.wii.WiiKeys
            // At most a little past the real size: anything bigger isn't a keys.bin, and is never read whole.
            val bytes = runCatching {
                checkNotNull(contentResolver.openInputStream(uri)).use { input ->
                    val buf = java.io.ByteArrayOutputStream()
                    val chunk = ByteArray(4096)
                    while (buf.size() <= keys.SIZE) { val n = input.read(chunk); if (n < 0) break; buf.write(chunk, 0, n) }
                    buf.toByteArray()
                }
            }.getOrNull()
            val problem = bytes?.let { runCatching { keys.install(this, it) }.getOrElse { com.pokedaisy.app.wii.WiiKeys.Problem.NOT_KEYS_BIN } }
            runOnUiThread {
                when {
                    bytes == null -> wiiKeysError = tr("Couldn't read that file.")
                    problem == com.pokedaisy.app.wii.WiiKeys.Problem.NOT_KEYS_BIN -> wiiKeysError = tr("That file isn't a keys.bin: BootMii's is exactly 1 KB.")
                    problem == com.pokedaisy.app.wii.WiiKeys.Problem.NOT_RETAIL -> wiiKeysError = tr("These aren't a retail Wii's keys. Pick the keys.bin from your own Wii's BootMii backup.")
                    else -> {
                        wiiKeysFor = null
                        wiiKeysError = null
                        play(rom)
                    }
                }
            }
        }, "pokedaisy-wii-keys").start()
    }

    private val pickTexturePack = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val rom = texturePackRom
        if (uri != null && rom != null && !RomIntake.isOwn(this, uri)) installTexturePack(rom, uri)
    }

    /** The picked zip unpacked for [rom] (read where it is when it has a real path, else from a copy in the cache). */
    private fun installTexturePack(rom: File, uri: Uri) {
        texturePack = texturePack?.let { com.pokedaisy.app.companion.ui.TexturePackView(it.game, it.textures, it.bytes, it.author, it.version, working = 0f) }
        Thread({
            val pack = com.pokedaisy.app.n3ds.N3dsTexturePack
            var copy: File? = null
            val error = try {
                val titleId = checkNotNull(com.pokedaisy.app.n3ds.N3dsCart.header(rom)).titleId
                val zip = RomUris.originalPath(this, uri)?.let(::File)?.takeIf { it.isFile && it.canRead() }
                    ?: File(cacheDir, "texture-pack.zip").also { f ->
                        copy = f
                        checkNotNull(contentResolver.openInputStream(uri)).use { input -> f.outputStream().use { RomIntake.copyCapped(input, it, 4L shl 30) } }
                    }
                var last = -1
                pack.install(zip, n3dsRoot(), titleId) { p ->
                    val percent = (p * 100).toInt()
                    if (percent != last) {
                        last = percent
                        runOnUiThread { texturePack = texturePack?.let { com.pokedaisy.app.companion.ui.TexturePackView(it.game, it.textures, it.bytes, it.author, it.version, working = p) } }
                    }
                }
                null
            } catch (e: com.pokedaisy.app.n3ds.N3dsTexturePack.Refused) {
                when (e.reason) {
                    com.pokedaisy.app.n3ds.N3dsTexturePack.Reason.NOT_A_PACK -> tr("This zip has no textures in it. A pack's pictures are named like tex1_256x128_…_mip0.png.")
                    com.pokedaisy.app.n3ds.N3dsTexturePack.Reason.TOO_BIG -> tr("This pack is too big to add.")
                    com.pokedaisy.app.n3ds.N3dsTexturePack.Reason.DAMAGED -> tr("This pack's zip is damaged. Download it again and try once more.")
                }
            } catch (e: Exception) {
                // What it was goes in the bug report's log: the message below guesses at space.
                com.pokedaisy.app.Diagnostics.note(android.util.Log.WARN, com.pokedaisy.app.Diagnostics.TAG,
                    "texture pack not unpacked: ${e.javaClass.simpleName}: ${e.message?.take(200)}")
                tr("The pack couldn't be unpacked. Check there's free space and try again.")
            } finally {
                copy?.delete()
            }
            runOnUiThread { if (texturePackRom == rom) showTexturePack(rom, error = error) }
        }, "pokedaisy-texture-pack").start()
    }

    /** Picker/read/confirmation ownership is shared; URI reads and the save transaction stay native effects. */
    internal val saveImports = SaveImportFlow<File>(GameSaves.MAX_BYTES)
    private var savePick: SaveImportFlow.Request<File>? = null
    /** RESTORE BACKUP: [rom]'s save backups, the named ones first, then newest first ([GameBackups]). */
    internal class BackupPick(val rom: File, val backups: List<LibraryBackup<File>>, val hasSave: Boolean)
    internal var backupPick by mutableStateOf<BackupPick?>(null)

    /** Taps whose read is still going ([whileWorking]): [com.pokedaisy.app.companion.ui.LoadingWindow] over the library. */
    internal var working by mutableStateOf(0)

    /** [work] off the UI thread ([UiWork]), the library's loader up meanwhile, then [done] back on it. */
    private fun <T> whileWorking(work: () -> T, done: (Result<T>) -> Unit) {
        working++
        UiWork.run(work) { result -> working--; done(result) }
    }
    /** Setup's SETTINGS FILE step: a settings file imported (SettingsFile), then the app starts again. */
    private val pickSettingsFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val s = setup ?: return@registerForActivityResult
        if (uri == null) return@registerForActivityResult
        s.restoreBusy = true
        s.restoreMessage = null
        Thread({
            val r = SettingsFile.import(this, uri)
            runOnUiThread {
                s.restoreBusy = false
                when (r) {
                    is SettingsFile.Imported.Done -> SettingsFile.restart(this)
                    is SettingsFile.Imported.Refused -> s.restoreMessage = r.message
                }
            }
        }, "settings-import").start()
    }

    private val pickSaveFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val pick = savePick
        savePick = null
        if (pick != null) {
            if (uri == null) saveImports.cancel(pick) else readPickedSave(pick, uri)
        }
    }

    /** EXPORT SAVE's save file, while the system's "save as" picker is up. */
    private var exportSaveTarget: File? = null
    private val exportSaveFile = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val save = exportSaveTarget
        exportSaveTarget = null
        when {
            uri == null -> Unit // cancelled
            save != null -> exportSave(save, uri)
            // The picker made the file but the save it was for is gone: don't leave an empty file behind silently.
            else -> {
                deleteExportDocument(uri)
                AppToast.show(this, tr("Can't export the save"), long = true)
            }
        }
    }

    /** The GitHub update check / offer (internal for the ui-preview harness). */
    internal val updates by lazy { AppUpdateFlow(this) }

    /** INFO's modal while non-null (internal for the ui-preview harness). */
    internal var gameInfo by mutableStateOf<GameInfo?>(null)

    /** First-time setup over the library while non-null (internal for the ui-preview harness). */
    internal var setup by mutableStateOf<SetupState?>(null)

    /** The one-time "send crash reports?" ask (CrashReports.shouldAsk) is up. Internal for ui-preview. */
    internal var crashAsk by mutableStateOf(false)
    private val pickRomsFolder = registerForActivityResult(StorageAccess.PickFolder()) { uri ->
        pickedFolder(uri)?.let(::linkRomsFolder)
    }
    private val pickSavesFolder = registerForActivityResult(StorageAccess.PickFolder()) { uri ->
        pickedFolder(uri)?.let(::useSavesFolder)
    }

    /** SAVE FOLDER's game, while its folder picker is up. */
    private var saveFolderTarget: File? = null
    private val pickGameSaveFolder = registerForActivityResult(StorageAccess.PickFolder()) { uri ->
        val rom = saveFolderTarget ?: return@registerForActivityResult
        saveFolderTarget = null
        pickedFolder(uri)?.let { setGameSaveFolder(rom, it) }
    }

    /** A copied ROM the second screen can't read, waiting on the "add anyway?"
     * confirm - still in [importDir], not the library. Internal for the
     * ui-preview harness. */
    internal class PendingImport(val tmp: File, val name: String, val sourcePath: String?, val play: Boolean)
    internal var pendingImport by mutableStateOf<PendingImport?>(null)
    private lateinit var importDir: File

    // "Set Cover" picker — GetContent (not OpenDocument) since any image source
    // (gallery, Files, a saved screenshot of a fan cover) should work, and this
    // is a one-shot read (copied into our own cover file immediately), not a
    // persistent content:// reference that needs OpenDocument's URI permission.
    private var pendingCoverTarget: File? = null
    private val pickCoverImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val rom = pendingCoverTarget
        pendingCoverTarget = null
        // The picked photo decoded, cropped and written off the UI thread (a phone photo is tens of MB of pixels).
        if (uri != null && rom != null) whileWorking({ setManualCover(rom, uri) }) { coverChanged() } else bump()
    }

    private var revision by mutableStateOf(0)

    /** What a library card shows that costs file IO - its name (a size / date check of the ROM), whether it has a save
     * (a look in every saves folder), NEW, a cover - worked out once per game per [revision]. A lazy list or grid
     * composes a card again each time it scrolls back into view, and doing this there on the UI thread made the grid
     * stutter (a quarter of its frames late on the Thor, the ROMs on its SD card). Main thread only. */
    private class CardFacts(
        val label: String, val hasSave: Boolean, val isNew: Boolean, val hasCover: Boolean,
        /** What kind of game it is (GameTitles.category), for the cover when there is no art; until identified, its console ([GameTitles.likelyPlatform]). */
        val category: RomCategory?,
        /** A randomized copy (GameTitles.isRandomized): a die on its cover. */
        val randomized: Boolean,
    )
    private val cardFacts = HashMap<String, CardFacts>()
    /** The [revision] each of [cardFacts] was worked out for; one behind = shown while the new one is worked out. */
    private val cardFactsRevisionOf = HashMap<String, Int>()
    private val cardFactsPending = HashSet<String>()
    /** Bumped as facts land, so the cards showing them draw again. */
    private var cardFactsTick by mutableStateOf(0)
    /** Works the facts out off the UI thread: a look in every saves folder per game on the UI thread froze the library
     * on an SD card (Crashlytics, 1.7.0: SavesLocation in factsFor, ANRs on the RP6 and the Thor). */
    private val cardFactsWorker by lazy { Handler(HandlerThread("pokedaisy-card-facts").apply { start() }.looper) }

    private fun factsFor(rom: File): CardFacts {
        cardFactsTick
        val key = rom.absolutePath
        if (cardFactsRevisionOf[key] != revision && cardFactsPending.add(key)) {
            val rev = revision
            cardFactsWorker.post {
                val facts = runCatching {
                    CardFacts(
                        label = romLabel(rom),
                        hasSave = SavesLocation.saveFor(this, prefs, rom).exists(),
                        isNew = RomAdded.isNew(this, rom),
                        hasCover = coverFile(rom).let { it.isFile && it.length() > 0 },
                        category = GameTitles.category(this, rom) ?: GameTitles.likelyPlatform(rom, readHeader = true),
                        randomized = GameTitles.isRandomized(this, rom),
                    )
                }.getOrNull()
                runOnUiThread {
                    cardFactsPending.remove(key)
                    if (facts != null) cardFacts[key] = facts
                    cardFactsRevisionOf[key] = rev   // a failure too: not asked again until the next revision
                    cardFactsTick++
                }
            }
        }
        // Until the first facts land: the file's name (or the player's RENAME), no tags.
        return cardFacts[key] ?: CardFacts(
            prefs.romDisplayName(rom) ?: GameTitles.tidy(rom.nameWithoutExtension), false, false, false, GameTitles.likelyPlatform(rom), false,
        )
    }

    /** Decoded covers, by path and [revision]: decoded off the UI thread once, not each time a card comes back. */
    private val coverBitmaps = object : android.util.LruCache<String, androidx.compose.ui.graphics.ImageBitmap>(COVER_CACHE_BYTES) {
        override fun sizeOf(key: String, value: androidx.compose.ui.graphics.ImageBitmap) = value.width * value.height * 4
    }

    private fun bump() {
        unsupportedRoms = RomFolder.unsupported(this)
        blockedRoms = RomFolder.blocked(this)
        partialRoms = RomFolder.partial(this)
        kitRoms = RomFolder.kits(this)
        officialKitRoms = RomFolder.officialKits(this)
        revision++
        if (launcherOn) refreshLauncherGames()
    }

    /** ROMs the second screen can't read, per [RomFolder]'s cache: their NOT SUPPORTED tag (internal for ui-preview). */
    internal var unsupportedRoms by mutableStateOf(emptySet<String>())

    /** Games on the blocked list ([com.pokedaisy.app.companion.data.BlockedGames]): a black BLOCKED tag, over NOT SUPPORTED. */
    internal var blockedRoms by mutableStateOf(emptySet<String>())

    /** ROMs read through a PARTIAL best-effort match: their PARTIALLY SUPPORTED tag (internal for ui-preview). */
    internal var partialRoms by mutableStateOf(emptySet<String>())
    internal var kitRoms by mutableStateOf(emptySet<String>())
    internal var officialKitRoms by mutableStateOf(emptySet<String>())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // EXPORT SAVE's save file, if the activity was recreated while its picker was up (the result comes after this).
        savedInstanceState?.getString(STATE_EXPORT_SAVE)?.let { exportSaveTarget = File(it) }
        // Opened on the bottom screen: start over on the top one, so the app uses both (the launcher's media below).
        if (Screens.reopenOnMainDisplay(this)) return
        RomFolder.useBestEffortStore(this)
        BestEffortShare.flush(this)   // a shared best-effort match that couldn't go out last time
        prefs = Prefs(this)
        // R3's sizes, as they were left.
        com.pokedaisy.app.companion.LibrarySizes.load(prefs.librarySizes)
        com.pokedaisy.app.companion.LibrarySizes.save = { prefs.librarySizes = it }
        // No ROM here: AUTO = the device's language.
        com.pokedaisy.app.companion.i18n.L10n.apply(prefs.appLanguage, null)
        // Signs the saved RetroAchievements account in (INFO shows its progress per game).
        com.pokedaisy.app.achievements.RetroAchievements.init(this)
        romsDir = File(AppStorage.root(this), "roms").apply { mkdirs() }
        coversDir = File(AppStorage.root(this), "covers").apply { mkdirs() }
        // Next to roms/ (same volume, so accepting an import is a rename).
        importDir = File(AppStorage.root(this), "import").apply { mkdirs() }

        // If launched via VIEW (open a .gba with the app), import + play it. A 3DS game is played where it is, never copied
        // (gigabytes, past the import's cap): LaunchActivity, as from a frontend. Cocoon's player override sends VIEW here,
        // and its 3DS games opened the library and nothing else (Discord, 2026-12-04).
        if (intent?.action == Intent.ACTION_VIEW && intent.data?.let { is3dsUri(it) } == true) {
            startActivity(
                Intent(intent).setClass(this, LaunchActivity::class.java)
                    .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION),
            )
            finish()
            return
        } else if (intent?.action == Intent.ACTION_VIEW) {
            intent.data?.let { startImport(it, play = true) }
        } else if (LaunchActivity.romUri(intent) != null) {
            // A frontend that only knows the app (its launcher intent) plus a ROM:
            // straight to the game, as if it had started LaunchActivity itself.
            startActivity(
                Intent(intent).setClass(this, LaunchActivity::class.java)
                    .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION),
            )
            finish()
            return
        }

        // The device's marker can change between visits (FeatureFlags): read before setup builds its steps.
        FeatureFlags.applyBatches(this)
        ScreenScraperClient.enabled = FeatureFlags.screenScraper(this)
        FeatureFlags.applyBlocked(this)
        FeatureFlags.applyMysteryDungeon(this)
        FeatureFlags.applySaveEditorHacks(this)
        runCatching { GameKitFiles.load(this) }
        // The second screen (and so SWAP) is the game's media page: ScreenScraper's, off until its flag is on.
        launcher.swapped = prefs.launcherSwapped && ScreenScraperClient.enabled
        if (intent?.action != Intent.ACTION_VIEW && !prefs.setupDone && listRoms().isEmpty()) startSetup()
        // The update's news, once: ScreenScraper, to everyone not signed in (setup has its own step).
        // Only once ScreenScraper is on (FeatureFlags): until then nobody is asked, so it still comes when it ships.
        ssIntro = ScreenScraperClient.enabled && !prefs.screenScraperAsked && prefs.screenScraperAccount == null
        // EXPAND's introduction, once: to everyone not already on it (first-time setup goes first).
        expandIntro = !prefs.expandIntroSeen && prefs.gameAspect != com.pokedaisy.app.companion.GameAspect.WIDE
        // BATTLE STYLE's pick, once: to everyone (first-time setup and EXPAND's introduction go first).
        // With CUSTOMIZE (modernLook) its BATTLE step asks instead: the update's CUSTOMIZE ask, a new install's setup step.
        battleStyleIntro = !prefs.battleStyleAsked && !com.pokedaisy.app.companion.FlaggedFeatures.modernLook
        // CUSTOMIZE's ask, once after the update that brought it (FirstLook; a new install starts on MODERN instead): first-time
        // setup and any update offer go first; the other windows wait for it.
        customizeIntro = com.pokedaisy.app.companion.FirstLook.askDue(prefs)
        // WHAT'S NEW, once after an update to a version with notes. A fresh install has nothing to tell: its version
        // counts as seen, so the next update's notes are the first.
        val updated = runCatching {
            packageManager.getPackageInfo(packageName, 0).let { it.firstInstallTime != it.lastUpdateTime }
        }.getOrDefault(false)
        com.pokedaisy.app.companion.WhatsNew.due(BuildConfig.VERSION_NAME, prefs.whatsNewSeen, updated)?.let { whatsNew = it }
        if (!updated) prefs.whatsNewSeen = BuildConfig.VERSION_NAME

        edgeToEdge()
        setContent {
            AppTheme { EdgePage { com.pokedaisy.app.companion.ui.SnowOver { com.pokedaisy.app.companion.ui.CompactTextOnSmallWindows { com.pokedaisy.app.companion.ui.BackgroundTasksOver {
                // The library's windows (INFO, RENAME, the pick-lists...) register their BACK here, as on the companion.
                androidx.compose.runtime.CompositionLocalProvider(com.pokedaisy.app.companion.ui.LocalCompanionBack provides libraryBack) {
                    val s = setup
                    val place = if (s != null) "first-time setup" else if (toolsOpen) "TOOLS" else "GAMES"
                    androidx.compose.runtime.LaunchedEffect(place) { com.pokedaisy.app.diag.Trail.note { "library: $place" } }
                    // Setup fades into the library it leaves behind, and over it when Settings starts it again.
                    androidx.compose.animation.Crossfade(s, animationSpec = androidx.compose.animation.core.tween(
                        if (com.pokedaisy.app.companion.ReduceMotion.still) 0 else 260), label = "setup") { shown ->
                        when {
                            shown != null -> SetupHost(shown)
                            launcherOn -> LauncherMainWindow()
                            else -> LibraryScreen()
                        }
                    }
                }
            } } } } }
        }

        // Once ever, from the third open on and two days after the install: may we send crash reports?
        if (savedInstanceState == null && setup == null && CrashReports.shouldAsk(this, prefs)) crashAsk = true

        // Every app open looks for a newer GitHub release. Not in debug builds: a
        // release APK can't install over a debug-signed one (Settings > VERSION still checks).
        if (savedInstanceState == null && !BuildConfig.DEBUG) updates.check()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        exportSaveTarget?.let { outState.putString(STATE_EXPORT_SAVE, it.path) }
    }

    override fun onStart() {
        super.onStart()
        syncLauncher()
    }

    override fun onDestroy() {
        saveImports.close()
        if (patcherDelegate.isInitialized()) patcher.flow.close()
        if (randomizerDelegate.isInitialized()) randomizer.close()
        setup?.let { it.flow.close(); it.capture.cancel() }
        super.onDestroy()
    }

    override fun onStop() {
        super.onStop()
        secondScreen.dismiss()
    }

    override fun onPause() {
        super.onPause()
        isResumed = false
        setup?.capture?.cancel()
    }

    override fun onResume() {
        super.onResume()
        isResumed = true
        libraryPreferences.reload()
        // The rail's CLOUD, where the cloud is (the flag, the build's keys).
        com.pokedaisy.app.companion.ui.LibrarySection.cloudShown = com.pokedaisy.app.cloud.Cloud.available(this)
        // Brought back on the bottom screen (its icon tapped there while open): over to the top one again.
        if (Screens.reopenOnMainDisplay(this)) return
        com.pokedaisy.app.companion.ui.OptionColors.inGame = false
        // Back from a game: the library's live screen again, under the picture it held while the game opened.
        launchCover.dropSoon()
        com.pokedaisy.app.companion.i18n.L10n.apply(prefs.appLanguage, null)
        if (FeatureFlags.gameKits(this)) GameKitFiles.takeSuspect(this)?.let { suspectKit = it }
        // OFFICIAL KITS AUTO: our signed kits, now and then; a kit that came or went changes what the library reads.
        OfficialKitSync.syncIfDue(this) { runOnUiThread { rescanRomsFolder(quiet = true) } }
        unsupportedRoms = RomFolder.unsupported(this)
        blockedRoms = RomFolder.blocked(this)
        partialRoms = RomFolder.partial(this)
        kitRoms = RomFolder.kits(this)
        officialKitRoms = RomFolder.officialKits(this)
        // The support window, once its play time has come (back from a game, usually); never on WHAT'S NEW's visit.
        if (!supportAsk && whatsNew == null) {
            supportAsk = com.pokedaisy.app.companion.SupportAsk.due(prefs.playMillis, prefs.supportAskAt, prefs.supportAskSupporter)
        }
        // RAOfflineProxy runs and the player hasn't said whether to use it (a provider call: off the UI thread).
        if (!raProxyAsk) Thread {
            if (com.pokedaisy.app.achievements.RaOfflineProxy.shouldAsk(this)) runOnUiThread { raProxyAsk = true }
        }.apply { name = "pokedaisy-ra-proxy-ask"; isDaemon = true }.start()
        // A limited-time theme's dates have come (and an ended one gives way to the theme worn before it).
        com.pokedaisy.app.companion.ui.theme.loadTheme()
        if (seasonalTheme == null) {
            seasonalTheme = com.pokedaisy.app.companion.ui.theme.seasonalThemeToAnnounce(
                com.pokedaisy.app.companion.ui.theme.ThemeClock.today(), prefs.seasonalThemesShown, prefs.appTheme,
            )
        }
        if (prefs.setupRequested) {
            prefs.setupRequested = false
            startSetup()
            setup?.fromSettings = true
        }
        setup?.let { s ->
            // Bindings changed elsewhere meanwhile (a game's companion): show what's bound now.
            if (s.step == SetupState.Step.BUTTONS) readButtons(s)
            // Back from Android's All files access page: carry on with the folder pick it was for.
            s.hasAccess = StorageAccess.hasAllFilesAccess(this)
            val waiting = s.awaitingAccess
            s.awaitingAccess = null
            if (s.hasAccess) when (waiting) {
                SetupState.Step.ROMS -> pickRomsFolder.launch(null)
                SetupState.Step.SAVES -> pickSavesFolder.launch(null)
                else -> {}
            }
        }
        if (awaitingFolderAccess) {
            awaitingFolderAccess = false
            if (StorageAccess.hasAllFilesAccess(this)) pickRomsFolder.launch(null)
        }
        lookForNewGames()
        identifyGames()
        // CLOUD SYNC (hidden): every game's save brought in step, conflicts tagged (all on the cloud's own thread).
        syncCloud()
        updates.onResume()
        // The manual (Settings > HELP), fetched in the background so it's there offline later.
        if (com.pokedaisy.app.companion.ui.DocsSources.current is StoreDocsSource) DocsStore.prefetch(this)
        bump()   // refresh list / PLAYING marker after returning
        launcher.mediaChanged()   // Settings may have fetched some
        syncLauncher()
    }

    /** The library's order, SORT BY's picker, and the game RENAME / DELETE are open for (both views). */
    private val sort get() = library.sort
    private var pickingSort: Boolean
        get() = library.dialog == com.pokedaisy.app.companion.LibraryCoordinator.Dialog.SORT
        set(on) { if (on) library.openSort() else library.dismiss(com.pokedaisy.app.companion.LibraryCoordinator.Dialog.SORT) }
    /** The grid view (else the list), the classic library's and the launcher's alike (Prefs.libraryViewMode). */
    private val gridView get() = library.grid

    /** The open quick view (the pills over the games, Prefs.libraryView). */
    private val quickView get() = library.view

    /** TOOLS is open in the games' place (the rail's / bar's TOOLS). Internal for ui-preview. */
    internal var toolsOpen: Boolean
        get() = library.section == com.pokedaisy.app.companion.ui.LibrarySection.TOOLS
        set(on) { library.selectSection(if (on) com.pokedaisy.app.companion.ui.LibrarySection.TOOLS else com.pokedaisy.app.companion.ui.LibrarySection.GAMES) }

    /** The library's TOOLS, in the order they're shown. */
    private fun libraryTools(): List<com.pokedaisy.app.companion.ui.LibraryTool> {
        val nf = com.pokedaisy.app.companion.NewFeatures
        return listOf(
            com.pokedaisy.app.companion.ui.LibraryTool("PATCH", "PATCH A ROM", "Turn a .bps, .ips, .ups or .xdelta patch into a game", nf.badge(nf.ROM_PATCH)) {
                pickPatch.launch(arrayOf("*/*"))
            },
            com.pokedaisy.app.companion.ui.LibraryTool("RANDOM", "RANDOMIZE", "A shuffled new game from one of yours", nf.badge(nf.RANDOMIZER)) {
                randomizer.start()
            },
            com.pokedaisy.app.companion.ui.LibraryTool("LINK", "LINK PLAY", "Trade and battle between your games", nf.badge(nf.LINK_PLAY)) {
                startActivity(Intent(this, LinkActivity::class.java))
            },
            com.pokedaisy.app.companion.ui.LibraryTool("EDIT", "SAVE EDITOR", "Change a game's Pokémon, bag and Pokédex", nf.badge(nf.GIFT_CARDS) ?: nf.badge(nf.SAVE_EDITOR_3DS) ?: nf.badge(nf.SAVE_EDITOR_GB) ?: nf.badge(nf.SAVE_EDITOR_DP) ?: nf.badge(nf.SAVE_EDITOR_GEN5) ?: nf.badge(nf.SAVE_MISSING) ?: nf.badge(nf.SAVE_EDITOR_PLUS)) {
                startActivity(Intent(this, SaveEditorActivity::class.java).putExtra(SaveEditorActivity.EXTRA_PICK, true))
            },
            com.pokedaisy.app.companion.ui.LibraryTool("TRADE", "TRADE SAVES", "Move Pokémon between your games' saves", nf.badge(nf.SAVE_EDITOR_3DS) ?: nf.badge(nf.SAVE_EDITOR_GB) ?: nf.badge(nf.SAVE_EDITOR_DP) ?: nf.badge(nf.SAVE_EDITOR_GEN5) ?: nf.badge(nf.TRADE_BACK) ?: nf.badge(nf.SAVE_EDITOR_PLUS)) {
                startActivity(Intent(this, SaveEditorActivity::class.java).putExtra(SaveEditorActivity.EXTRA_TRADE, true))
            },
            com.pokedaisy.app.companion.ui.LibraryTool("PALPARK", "PAL PARK", "Bring GBA Pokémon to Sinnoh and Johto", nf.badge(nf.PAL_PARK)) {
                startActivity(Intent(this, SaveEditorActivity::class.java).putExtra(SaveEditorActivity.EXTRA_PAL_PARK, true))
            },
            com.pokedaisy.app.companion.ui.LibraryTool("TRANSFER", "POKé TRANSFER", "Send DS Pokémon on to Black and White", nf.badge(nf.POKE_TRANSFER)) {
                startActivity(Intent(this, SaveEditorActivity::class.java).putExtra(SaveEditorActivity.EXTRA_POKE_TRANSFER, true))
            },
            com.pokedaisy.app.companion.ui.LibraryTool("COLLECTION", "COLLECTION", "Every Pokémon in all your saves, in one list", nf.badge(nf.SAVE_EDITOR_3DS) ?: nf.badge(nf.SAVE_EDITOR_GB) ?: nf.badge(nf.SAVE_COLLECTION)) {
                startActivity(Intent(this, SaveEditorActivity::class.java).putExtra(SaveEditorActivity.EXTRA_COLLECTION, true))
            },
            com.pokedaisy.app.companion.ui.LibraryTool("VIEW", "LOOK AT A SAVE", "Brilliant Diamond or Shining Pearl, from a file", nf.badge(nf.SAVE_VIEW)) {
                startActivity(Intent(this, SaveViewActivity::class.java))
            },
        ).let { it + vaultTool() + kitTools() }.sortedBy { com.pokedaisy.app.companion.ui.toolPlace(it.id) } + pcGameTools()
    }

    /** THE VAULT (FeatureFlags.vault). */
    private fun vaultTool(): List<com.pokedaisy.app.companion.ui.LibraryTool> {
        if (!FeatureFlags.vault(this)) return emptyList()
        val nf = com.pokedaisy.app.companion.NewFeatures
        return listOf(
            com.pokedaisy.app.companion.ui.LibraryTool("VAULT", "VAULT", "Keep Pokémon outside your games", nf.badge(nf.VAULT)) {
                startActivity(Intent(this, VaultActivity::class.java))
            },
        )
    }

    /** GAME KITS (FeatureFlags.gameKits): the official kits to GET and the player's own, on Settings' GAME KITS page alone. */
    private fun kitTools(): List<com.pokedaisy.app.companion.ui.LibraryTool> {
        if (!FeatureFlags.gameKits(this)) return emptyList()
        val nf = com.pokedaisy.app.companion.NewFeatures
        return listOf(
            com.pokedaisy.app.companion.ui.LibraryTool("KITS", "GAME KITS", "Get official kits for new games and versions", nf.badge(nf.KIT_DOWNLOADS)) {
                openGameKits()
            },
        )
    }

    /** Settings' GAME KITS page alone, to browse (no file picker); [kitId]: that official kit's window opened. */
    internal fun openGameKits(kitId: String? = null) {
        startActivity(
            Intent(this, SettingsActivity::class.java)
                .putExtra(SettingsActivity.EXTRA_SCREEN, SettingsActivity.SCREEN_GAME_KITS)
                .putExtra(SettingsActivity.EXTRA_KIT_BROWSE, true)
                .apply { kitId?.let { putExtra(SettingsActivity.EXTRA_KIT_ID, it) } },
        )
    }

    /** PC fan games (FeatureFlags.pcGames): a card per game in `pc/games` ([PcGames]), NEW for a week like a tool. */
    private fun pcGameTools(): List<com.pokedaisy.app.companion.ui.LibraryTool> {
        if (!FeatureFlags.pcGames(this)) return emptyList()
        return PcGames.list(this).map { game ->
            com.pokedaisy.app.companion.ui.LibraryTool("PC", game.title.uppercase(), "A PC fan game", com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.PC_GAMES)) {
                val start = { holdLookThen { startActivity(Intent(this, PcGameActivity::class.java).putExtra(PcGameActivity.EXTRA_GAME, game.ini.path)) } }
                // No core of the player's own: the hosted one, downloaded once (NativePacks.PC_CORE).
                val core = NativePacks.pack(this, NativePacks.PC_CORE)
                if (!PcGames.hasOwnCore(this) && core != null && !NativePacks.ready(this, core)) askPack(core, tr("PC GAMES"), start)
                else start()
            }
        }
    }

    /** Main thread: host metadata is cached once per game for the common projection. */
    private fun quickViewsOf(library: List<File>): com.pokedaisy.app.companion.LibraryProjection<File> =
        com.pokedaisy.app.companion.LibraryProjection(libraryPreferences, library, { it.absolutePath },
            { GameTitles.platform(this, it) ?: GameTitles.likelyPlatform(it) }, { GameTitles.category(this, it) }, randomized = { GameTitles.isRandomized(this, it) })

    private fun pickQuickView(view: LibraryView) {
        library.selectView(view)
    }

    /** The pills as the library last drew them, and the open one: what L / R step through. */
    private var shownViews: List<LibraryView> = emptyList()
    private var openView = LibraryView.ALL

    /** L / R: the pill before / after the open one, stopping at the ends; the D-pad goes to its first game (the one it
     * was on may not be in this view). */
    private fun stepQuickView(delta: Int) {
        val next = shownViews.getOrNull(shownViews.indexOf(openView) + delta) ?: return
        libraryFocus.park()
        pickQuickView(next)
        libraryFocus.toGames(top = true)
    }

    /** What an empty FAVORITES / RECENT says. */
    private fun emptyViewText(view: LibraryView) = com.pokedaisy.app.companion.ui.libraryEmptyViewText(view)
    /** The open quick view's pill: where D-pad UP from the games' top row lands. */
    private val libraryFocus = com.pokedaisy.app.companion.ui.LibraryFocus()
    private val quickViewFocus get() = libraryFocus.views

    /** The header's SEARCH (GitHub #123): what the games are filtered by, [shownRoms]; [searching] = its window is up. */
    private val searchQuery get() = library.query
    private var searching: Boolean
        get() = library.dialog == com.pokedaisy.app.companion.LibraryCoordinator.Dialog.SEARCH
        set(on) { if (on) library.openSearch() else library.dismiss(com.pokedaisy.app.companion.LibraryCoordinator.Dialog.SEARCH) }

    private fun search(query: String) = library.search(query)

    private var renaming by mutableStateOf<File?>(null)
    private var deleting by mutableStateOf<File?>(null)
    /** RESET COVER asks first: the cover the player picked is gone after it. */
    private var resettingCover by mutableStateOf<File?>(null)

    @Composable
    private fun LibraryScreen() {
        @Suppress("UNUSED_EXPRESSION") revision
        val m = rememberGbaTextMetrics()
        val small = rememberGbaTextMetrics(textScale = 1f)
        val library = remember(revision, sort, unsupportedRoms, searchQuery) { libraryPreferences.ordered(shownRoms(), sort) { it.absolutePath } }
        // Each game's console (a hack's is its base game's), once per revision: the quick views filter on it.
        val views = remember(revision, library, libraryPreferences.viewOrder) { quickViewsOf(library) }
        val view = views.open(quickView)
        val roms = views.games(view)
        androidx.compose.runtime.SideEffect { shownViews = views.shown; openView = view }

        val density = androidx.compose.ui.platform.LocalDensity.current
        val tools = remember(revision) { libraryTools() }
        val toolsNew = tools.any { it.newBadge != null }
        val section = this.library.section
        BackHandler(enabled = toolsOpen || searchQuery.isNotEmpty()) { this.library.back() }
        val presentation = com.pokedaisy.app.companion.ui.LibraryPresentation(roms, gridView, section,
            views.shown, view, views.counts, library.isNotEmpty(), searchQuery,
            tr("No ROMs yet. Tap + to add a ROM file (a .gba, .zip or .7z) or your ROMs folders, or drop files into {0}",
                "Android/data/$packageName/files/roms/"), tools, this.library.layout)
        val actions = this.library.actions(add = { addMenu = true }, refresh = ::refreshLibrary)
        com.pokedaisy.app.companion.ui.LibraryScreen(presentation, actions, m, small, key = { it.absolutePath },
            modifier = Modifier.onSizeChanged { screenSize = with(density) { DpSize(it.width.toDp(), it.height.toDp()) } },
            focus = libraryFocus, overlays = { LibraryDialogs(m, small); GameLoadingCover(m) },
            showcase = remember(m) { showcase(m) }) { rom, up ->
            if (gridView) RomTile(rom, m, small, onRename = { renaming = rom }, onDelete = { deleting = rom }, upTo = up)
            else {
                // R3's list size ([LibrarySizes]): the row's text worked out at its size.
                val (rm, rs) = com.pokedaisy.app.companion.ui.libraryRowMetrics(m, small)
                RomRow(rom, rm, rs, onRename = { renaming = rom }, onDelete = { deleting = rom }, upTo = up)
            }
        }
    }

    /**
     * While a game is got ready to start ([preparing]: a big DS cart's checksum, an archive unpacked - White 2 took ~6 s):
     * the library dimmed, the app's rocking Poké Ball and the game's name over it, and every tap swallowed (keys too, in
     * [dispatchKeyEvent]). It replaced a toast that let the library go on being used meanwhile (the user's call, 2026-11-03).
     */
    @Composable
    private fun GameLoadingCover(m: GbaTextMetrics) {
        val rom = preparing ?: return
        val art by produceKeyedState(LoadingArt.kept(rom)?.asImageBitmap(), rom) {
            if (value == null) value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { LoadingArt.read(this@LibraryActivity, rom)?.asImageBitmap() }
        }
        com.pokedaisy.app.companion.ui.GameLoadingCover(romLabel(rom), m, art = art)
    }

    /** The header's +: one ROM file, a ROMs folder (several can be linked), or the folders linked so far. */
    private enum class AddChoice(val label: String) {
        FILE(tk("ADD A ROM FILE")), FOLDER(tk("ADD A ROMS FOLDER")), MANAGE(tk("MANAGE ROMS FOLDERS")), PATCH(tk("PATCH A ROM")),
        /** Game kits (FeatureFlags.gameKits): GAME KITS' page, adding one. */
        KIT(tk("ADD A GAME KIT")),
    }

    /** The + menu is up (internal for ui-preview). */
    internal var addMenu by mutableStateOf(false)

    private fun pickAdd(choice: AddChoice) {
        addMenu = false
        when (choice) {
            AddChoice.FILE -> importRom.launch(arrayOf("*/*"))
            AddChoice.FOLDER -> chooseRomsFolder()
            AddChoice.MANAGE -> startActivity(
                Intent(this, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_SCREEN, SettingsActivity.SCREEN_ROMS_FOLDERS),
            )
            AddChoice.PATCH -> pickPatch.launch(arrayOf("*/*"))
            AddChoice.KIT -> startActivity(
                Intent(this, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_SCREEN, SettingsActivity.SCREEN_GAME_KITS),
            )
        }
    }

    /** ADD A ROMS FOLDER: folders are opened by raw path, so All files access comes first (onResume picks up from there). */
    private fun chooseRomsFolder() {
        if (!StorageAccess.hasAllFilesAccess(this)) {
            awaitingFolderAccess = true
            StorageAccess.requestAllFilesAccess(this)
            return
        }
        pickRomsFolder.launch(null)
    }

    /** ADD A ROMS FOLDER is waiting on Android's All files access page. */
    private var awaitingFolderAccess = false

    /** Every window that opens over the library (the classic view or the launcher's main screen). */
    /** [LibraryDialogs]' pop-ups ([com.pokedaisy.app.companion.ui.OptionOverlay]), for the D-pad. */
    private val libraryOverlays = com.pokedaisy.app.companion.ui.OverlayStack()

    @Composable
    private fun LibraryDialogs(m: GbaTextMetrics, small: GbaTextMetrics) {
        // The windows' D-pad: the focus moves in on open, stays in, and goes back to what opened it.
        androidx.compose.runtime.CompositionLocalProvider(com.pokedaisy.app.companion.ui.LocalOverlayStack provides libraryOverlays) {
        Box(Modifier.fillMaxSize()) {
            kitBlockNotice?.let { (rom, b) ->
                OptionConfirm(
                    title = tr(b.title),
                    message = tr(b.reason) + "\n\n" + tr("You're playing it with a game kit someone else made, not with PokeDaisy's own support."),
                    confirmLabel = tk("PLAY WITH THE KIT"),
                    m = m,
                    onDismiss = { kitBlockNotice = null },
                    onConfirm = {
                        kitBlockNotice = null
                        prefs.gameKitsBlockSeen = prefs.gameKitsBlockSeen + rom.absolutePath
                        play(rom)
                    },
                )
            }
            encryptedDs?.let { rom ->
                OptionConfirm(
                    title = tk("ENCRYPTED DS ROM"),
                    message = tr("This DS ROM is still encrypted, so it would stop on a white screen. Use a decrypted copy of the game: the usual DS ROM tools decrypt one, and every ROM hack comes decrypted already."),
                    confirmLabel = tk("PLAY ANYWAY"),
                    m = m,
                    onDismiss = { encryptedDs = null },
                    onConfirm = {
                        encryptedDs = null
                        play(rom)
                    },
                )
            }
            cutShortDs?.let { rom ->
                OptionConfirm(
                    title = tk("INCOMPLETE DS ROM"),
                    message = tr("This DS ROM is smaller than the game inside it: part of the game is missing, so it would stop on a black screen. Use a complete copy of the game."),
                    confirmLabel = tk("PLAY ANYWAY"),
                    m = m,
                    onDismiss = { cutShortDs = null },
                    onConfirm = {
                        cutShortDs = null
                        play(rom)
                    },
                )
            }
            encrypted3ds?.let {
                OptionConfirm(
                    title = tk("ENCRYPTED 3DS GAME"),
                    message = tr("This 3DS game is still encrypted, and PokeDaisy can't play an encrypted copy. Use a decrypted copy of the game (.3ds or .cci)."),
                    confirmLabel = tk("OK"),
                    m = m,
                    onDismiss = { encrypted3ds = null },
                    onConfirm = { encrypted3ds = null },
                    cancelLabel = null,
                )
            }
            suspectKit?.let { id ->
                OptionConfirm(
                    title = tk("A GAME KIT STOPPED ITS GAME"),
                    message = tr("The game didn't keep running with the kit {0} last time. Turn the kit off? Its game then reads without it.", id),
                    confirmLabel = tk("TURN IT OFF"),
                    cancelLabel = tk("KEEP IT"),
                    m = m,
                    onDismiss = { suspectKit = null },
                    onConfirm = {
                        suspectKit = null
                        kotlin.concurrent.thread(name = "pokedaisy-kit-off") {
                            GameKitFiles.setOff(this@LibraryActivity, id, true)
                            runOnUiThread { rescanRomsFolder() }
                        }
                    },
                )
            }
            if (addMenu) {
                OptionSelector(
                    tr("ADD GAMES"), AddChoice.entries.filter { it != AddChoice.KIT || FeatureFlags.gameKits(this@LibraryActivity) },
                    AddChoice.FILE, { tr(it.label) }, m,
                    onPick = ::pickAdd,
                    onDismiss = { addMenu = false },
                    badge = {
                        when (it) {
                            AddChoice.PATCH -> com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.ROM_PATCH)
                            AddChoice.KIT -> com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.GAME_KITS)
                            else -> null
                        }
                    },
                )
            }
            saveToolsFor?.let { (rom, tools) ->
                OptionSelector(
                    tr("SAVE TOOLS"), tools, tools.first(), { tr(it.label) }, m,
                    onPick = { saveToolsFor = null; openSaveTool(rom, it) },
                    onDismiss = { saveToolsFor = null },
                )
            }
            gbaSlotFor?.let { (rom, games) ->
                val none = tr("NONE")
                OptionSelector(
                    tr("GBA SLOT"), listOf<File?>(null) + games,
                    prefs.romGbaSlot(rom.name)?.let { at -> games.find { it.absolutePath == at } }, { it?.let(::romLabel) ?: none }, m,
                    onPick = { game ->
                        gbaSlotFor = null
                        prefs.setRomGbaSlot(rom.name, game?.absolutePath)
                        bump()
                    },
                    onDismiss = { gbaSlotFor = null },
                    note = com.pokedaisy.app.companion.ui.gbaSlotNote(games.isEmpty()),
                    subtitle = { it?.let { game -> com.pokedaisy.app.companion.ui.gbaSlotFile(romLabel(game), game.name, games.map(::romLabel)) } },
                )
            }
            com.pokedaisy.app.companion.ui.LibraryNavigationDialogs(library, m, small)

            renaming?.let { rom ->
                LibraryRenameDialog(
                    current = romLabel(rom),
                    m = m, small = small,
                    onDismiss = { renaming = null },
                    onConfirm = { name ->
                        libraryPreferences.rename(rom.name, name, GameTitles.defaultLabel(this@LibraryActivity, rom))
                        renaming = null
                        bump()
                    },
                )
            }

            coverPickerFor?.let { rom ->
                CoverPicker(
                    rom = rom,
                    displayName = romLabel(rom),
                    source = coverSourceOverride ?: LibraryCoverSource(
                        prefs.steamGridDbApiKey, prefs.raWebApiKey,
                        GameMedia.root(this@LibraryActivity).takeIf { ScreenScraperClient.enabled },
                    )
                        .takeIf { prefs.steamGridDbApiKey != null || prefs.raWebApiKey != null || prefs.screenScraperAccount != null },
                    saving = coverSaving,
                    error = coverError,
                    m = m, small = small,
                    onPick = { icon -> saveSteamGridCover(rom, icon) },
                    onDismiss = { if (!coverSaving) coverPickerFor = null },
                )
            }

            pendingImport?.let { p ->
                OptionConfirm(
                    title = tr("NOT SUPPORTED"),
                    message = tr(
                        "{0} isn't supported by the second screen: the game plays, but the companion can't show its party, map, items or battles. Add it anyway?",
                        p.name.substringBeforeLast('.'),
                    ),
                    confirmLabel = if (p.play) tr("PLAY") else tr("ADD"),
                    m = m,
                    onDismiss = { p.tmp.delete(); pendingImport = null },
                    onConfirm = { pendingImport = null; finishImport(p) },
                )
            }

            gameInfo?.let { info -> GameInfoDialog(
                    info, m, small, onDismiss = { gameInfo = null },
                    onGetKit = { id -> gameInfo = null; openGameKits(id) },
                    onOpenUrl = { url -> runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } },
                    onForgetBestEffort = { sha1 ->
                        gameInfo = null
                        bestEffortChange { com.pokedaisy.app.companion.data.BestEffortStore.forget(sha1) }
                    },
                    onPickGame = { gp, id ->
                        val store = com.pokedaisy.app.companion.data.BestEffortStore
                        gameInfo = null
                        bestEffortChange {
                            when (id) {
                                GAME_AUTO -> store.forget(gp.sha1)
                                GAME_NONE -> store.decline(gp.sha1)
                                // Its ROM-side parts are checked when the game next runs (the companion's sampler).
                                else -> com.pokedaisy.app.companion.data.BestEffort.candidate(id)?.let { c ->
                                    store.save(gp.sha1, com.pokedaisy.app.companion.data.BestEffort.Match(c, full = false, off = emptySet(), score = 0), com.pokedaisy.app.companion.data.BestEffortStore.Source.PICKED, verified = false)
                                }
                            }
                        }
                    },
                ) }

            com.pokedaisy.app.companion.ui.PatchWindow(
                patcher.flow, m, small,
                onPlay = { play(it.toFile()) },
                onAskSupport = { rom -> Thread({ val url = RomSupportRequest.url(rom.toFile()); runOnUiThread { openUrl(url) } }, "pokedaisy-support-url").start() },
            )

            com.pokedaisy.app.companion.ui.RandomizeWindow(randomizer, m, small, onPlay = { play(File(it)) })

            texturePack?.let { view ->
                com.pokedaisy.app.companion.ui.TexturePackWindow(
                    view, m, small,
                    onAdd = { pickTexturePack.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                    onRemove = {
                        texturePackRom?.let { rom ->
                            Thread({
                                com.pokedaisy.app.n3ds.N3dsCart.header(rom)?.let { com.pokedaisy.app.n3ds.N3dsTexturePack.remove(n3dsRoot(), it.titleId) }
                                runOnUiThread { showTexturePack(rom) }
                            }, "pokedaisy-texture-pack").start()
                        }
                    },
                    onClose = { texturePack = null; texturePackRom = null },
                )
            }

            packView?.let { view ->
                com.pokedaisy.app.companion.ui.PackDownloadWindow(
                    view, m, small,
                    onDownload = ::downloadPack,
                    onClose = { packAsk = null; packView = null },
                )
            }

            wiiKeysFor?.let { rom ->
                com.pokedaisy.app.companion.ui.WiiKeysWindow(
                    romLabel(rom), wiiKeysError, m, small,
                    onAdd = { pickWiiKeys.launch(arrayOf("application/octet-stream", "*/*")) },
                    onClose = { wiiKeysFor = null; wiiKeysError = null },
                )
            }

            UpdateDialog(updates, m, small)

            // After any update offer, before the other one-time windows: this update's news.
            whatsNew?.takeIf { whatsNewShown }?.let { notes ->
                // Shown = seen, whatever the answer: only once per version.
                LaunchedEffect(notes) { prefs.whatsNewSeen = notes.version }
                com.pokedaisy.app.companion.ui.WhatsNewWindow(
                    notes, m, small,
                    onReleasePage = { openUrl("${AppUpdater.RELEASES_PAGE}v${notes.version}/") },
                    onClose = { whatsNew = null },
                )
            }

            // After any update offer, never over setup (this screen isn't composed then).
            if (crashAsk && !customizeIntroShown && updates.release == null && !whatsNewShown && !supportShown) {
                // Shown = asked, whatever the answer (or none, if the app goes away): only once.
                LaunchedEffect(Unit) { prefs.crashReportsAsked = true }
                OptionConfirm(
                    title = tr("CRASH REPORTS?"),
                    message = tr(
                        "When PokeDaisy crashes, it can send a report so the bug gets fixed sooner: the device model, Android version and where the app crashed. Never your ROMs, saves or anything personal. You can change this any time in Settings.",
                    ),
                    confirmLabel = tr("SEND REPORTS"),
                    cancelLabel = tk("NO THANKS"),
                    m = m,
                    onDismiss = { crashAsk = false },
                    onConfirm = { crashAsk = false; CrashReports.setEnabled(prefs, true) },
                )
            }

            // The support window, alone: never with an update offer, WHAT'S NEW or setup. REMIND ME LATER (or BACK, a tap
            // outside) and a site ask again at the next point of play, NO THANKS at the one after; I ALREADY SUPPORT ends it.
            if (supportShown) {
                val ask = com.pokedaisy.app.companion.SupportAsk
                com.pokedaisy.app.companion.ui.SupportWindow(
                    m, small,
                    onSite = { site -> prefs.supportAskAt = ask.remindAt(prefs.playMillis); supportAsk = false; openUrl(site.url) },
                    onLater = { prefs.supportAskAt = ask.remindAt(prefs.playMillis); supportAsk = false },
                    onNoThanks = { prefs.supportAskAt = ask.noThanksAt(prefs.playMillis); supportAsk = false },
                    onSupporter = { prefs.supportAskSupporter = true; supportAsk = false },
                )
            }

            // A limited-time theme's dates have come: once per window, alone like the support window, after it.
            if (seasonalShown) seasonalTheme?.let { theme ->
                val window = theme.windowOn()
                if (window == null) { seasonalTheme = null; return@let }
                // Shown = told, whatever the answer: once per window.
                LaunchedEffect(theme.id) {
                    prefs.seasonalThemesShown = prefs.seasonalThemesShown + com.pokedaisy.app.companion.ui.theme.announceKey(theme, window)
                }
                com.pokedaisy.app.companion.ui.SeasonalThemeWindow(
                    theme, window.endInclusive, m, small,
                    onTry = { com.pokedaisy.app.companion.ui.theme.pickTheme(theme); seasonalTheme = null },
                    onNoThanks = { seasonalTheme = null },
                )
            }

            // After the crash-reports question, one at a time.
            if (expandIntro && !customizeIntroShown && setup == null && !crashAsk && updates.release == null && !whatsNewShown && !supportShown && !seasonalShown) {
                com.pokedaisy.app.companion.ui.ExpandIntro(
                    m, small,
                    onTurnOn = {
                        prefs.gameAspect = com.pokedaisy.app.companion.GameAspect.WIDE
                        prefs.expandIntroSeen = true
                        expandIntro = false
                    },
                    onNotNow = { prefs.expandIntroSeen = true; expandIntro = false },
                )
            }

            // First of the one-time windows: try CUSTOMIZE? LATER asks once more, on the next start.
            if (customizeIntroShown) {
                val later = prefs.customizeAsk == com.pokedaisy.app.companion.FirstLook.ASK_LATER
                com.pokedaisy.app.companion.ui.CustomizeIntro(
                    m, small, canWait = !later,
                    onTry = {
                        prefs.customizeAsk = com.pokedaisy.app.companion.FirstLook.ASK_DONE
                        customizeIntro = false
                        startActivity(Intent(this@LibraryActivity, CustomizeActivity::class.java))
                    },
                    onLater = { prefs.customizeAsk = com.pokedaisy.app.companion.FirstLook.ASK_LATER; customizeIntro = false },
                    onNoThanks = { prefs.customizeAsk = com.pokedaisy.app.companion.FirstLook.ASK_DONE; customizeIntro = false },
                )
            }

            // Last of the one-time windows: RAOfflineProxy runs on this device, use it for achievements? Either answer is
            // kept (Settings > RetroAchievements changes it); BACK is a no.
            if (raProxyAskShown) {
                OptionConfirm(
                    title = tr("USE {0}?", com.pokedaisy.app.companion.RaProxy.LABEL),
                    message = tr(
                        "RAOfflineProxy is running on this device. Through it, the achievements you earn without a connection are kept and sent to RetroAchievements once you're back online. You can change this any time in Settings > RetroAchievements.",
                    ),
                    confirmLabel = tk("USE IT"),
                    cancelLabel = tk("NO THANKS"),
                    m = m,
                    onDismiss = { raProxyAsk = false; com.pokedaisy.app.achievements.RaOfflineProxy.set(this@LibraryActivity, false) },
                    onConfirm = { raProxyAsk = false; com.pokedaisy.app.achievements.RaOfflineProxy.set(this@LibraryActivity, true) },
                )
            }

            // After EXPAND's, one at a time: which battle screen.
            if (battleStyleIntroShown) {
                com.pokedaisy.app.companion.ui.BattleStyleIntro(
                    m, small, com.pokedaisy.app.companion.BattleStyle.of(prefs.battleStyle),
                    onPick = { prefs.battleStyle = it.id; prefs.battleStyleAsked = true; battleStyleIntro = false },
                    onDismiss = { prefs.battleStyleAsked = true; battleStyleIntro = false },
                )
            }

            if (working > 0) com.pokedaisy.app.companion.ui.LoadingWindow()

            backupPick?.let { b ->
                LibraryBackupsDialog(b.backups, b.hasSave, m, small, LibraryBackupActions(
                    restore = { backupPick = null; readBackup(b.rom, it) },
                    keep = { from, name -> changeBackups(b.rom, tr("Backup kept as {0}", name)) { keep(from?.source, name) } },
                    rename = { from, name -> changeBackups(b.rom, null) { rename(from.source, name) } },
                    delete = { from -> changeBackups(b.rom, tr("Backup deleted")) { delete(from.source) } },
                ), onDismiss = { backupPick = null })
            }

            saveImports.pending?.let { p ->
                val name = romLabel(p.target)
                // A 3DS game's save is its `main`, copied to n3ds/backups/ before it's replaced (N3dsSaves.load).
                val n3dsId = remember(p) { n3dsTitleId(p.target) }
                val current = remember(p) {
                    n3dsId?.let { File(com.pokedaisy.app.n3ds.N3dsSaves.saveFolder(this@LibraryActivity, it), "main") }
                        ?: SavesLocation.saveFor(this@LibraryActivity, prefs, p.target)
                }
                val size = p.bytes.size.toLong()
                val what = "${p.fileName} (${AndroidGameInfo.sizeLabel(size)}${GameSaves.kind(size)?.let { " · $it" } ?: ""})"
                LibraryLoadSaveDialog(
                    name, what, current.takeIf { it.isFile }?.let {
                        if (n3dsId != null) "n3ds/backups/${java.lang.Long.toHexString(n3dsId)}/" else GameSaves.backupName(it)
                    }, m,
                    warnAboutGbaSize = n3dsId == null && GameSaves.kind(size) == null, keptInFolder = n3dsId != null, half = p.half,
                    onDismiss = { saveImports.dismiss(p) },
                    onConfirm = { saveImports.confirm(p)?.let(::loadSave) },
                )
            }

            resettingCover?.let { rom ->
                OptionConfirm(
                    title = tr("RESET COVER?"),
                    message = tr("{0}: the cover you picked goes, and the automatic one comes back.", romLabel(rom)),
                    confirmLabel = tr("RESET"),
                    m = m,
                    onDismiss = { resettingCover = null },
                    onConfirm = { resettingCover = null; resetCover(rom) },
                )
            }

            deleting?.let { rom ->
                OptionConfirm(
                    title = tr("DELETE ROM?"),
                    message = tr(
                        "{0}: removes the .{1} file. Saves and save states are kept.",
                        romLabel(rom), rom.extension,
                    ),
                    confirmLabel = tr("DELETE"),
                    m = m,
                    onDismiss = { deleting = null },
                    onConfirm = {
                        val linked = RomFolder.isLinked(prefs, rom)
                        rom.delete()
                        prefs.madeRoms = prefs.madeRoms - rom.absolutePath
                        libraryPreferences.forget(rom.absolutePath)
                        prefs.setRomDisplayName(rom, null)
                        prefs.setRomSourcePath(rom, null)
                        prefs.setRomCoverManual(rom, false)
                        prefs.setRomCoverSource(rom, null)
                        coverFile(rom).delete()
                        GameMedia.forget(GameMedia.root(this@LibraryActivity), rom)
                        deleting = null
                        // A linked folder's list is the scan's: look again so the game leaves it.
                        if (linked) rescanRomsFolder()
                        bump()
                    },
                )
            }

            // The update's news, after the other one-time windows: ScreenScraper's game media.
            if (ssIntroShown) {
                LaunchedEffect(Unit) { prefs.screenScraperAsked = true }
                ScreenScraperIntro(
                    ssLogin, mediaSync, m, small,
                    onSignIn = { ssLogin.signIn(prefs, { r -> runOnUiThread { r() } }) { startMediaSync() } },
                    onSignUp = { openUrl(ScreenScraperClient.SIGN_UP_PAGE) },
                    onClose = { ssIntro = false },
                )
            }
        }
        }
    }

    @Composable
    private fun HeaderIcon(
        icon: ImageVector, label: String, m: GbaTextMetrics, modifier: Modifier = Modifier,
        /** The launcher's cursor is on it (its own, not Compose focus): the focus ring. */
        cursor: Boolean = false,
        onClick: () -> Unit,
    ) {
        com.pokedaisy.app.companion.ui.LibraryHeaderIcon(icon, label, m, modifier, compact = narrowHeader, cursor = cursor, onClick = onClick)
    }

    /** The library is narrower than [NARROW_HEADER] (a phone held upright): its header drops the name, keeps the logo. */
    private val narrowHeader get() = screenSize.width > 0.dp && screenSize.width < NARROW_HEADER

    /** One of the launcher header's buttons: drawn in [LauncherList], pressed by A there ([launcherKey]). */
    private class HeaderButton(val icon: ImageVector, val label: String, val onClick: () -> Unit)

    /** The launcher's header, left to right. */
    private fun launcherHeader(): List<HeaderButton> = listOfNotNull(
        // TOOLS has no games to sort, show, add or refresh: HELP alone.
        HeaderButton(LibraryIcons.Sort, tr("Sort")) { pickingSort = true }.takeIf { !toolsOpen },
        HeaderButton(Icons.Filled.Search, tr("SEARCH")) { searching = true }.takeIf { !toolsOpen },
        HeaderButton(if (gridView) LibraryIcons.ViewList else LibraryIcons.GridView, tr("Toggle view"), library::toggleGrid).takeIf { !toolsOpen },
        HeaderButton(Icons.Filled.Add, tr("Add games")) { addMenu = true }.takeIf { !toolsOpen },
        HeaderButton(Icons.Filled.Refresh, tr("Refresh")) { refreshLibrary() }.takeIf { !toolsOpen },
        HeaderButton(LibraryIcons.HelpOutline, tr("Help"), library::help),
        // SETTINGS is the rail's / bar's (and Y's), as in the classic library.
    )

    /** The launcher's rail runs down the left (a wide screen) rather than along the bottom, as last laid out. */
    private var launcherRailVertical = true
    /** TOOLS' cards, as last laid out. */
    private var launcherTools: List<com.pokedaisy.app.companion.ui.LibraryTool> = emptyList()

    /** The launcher's rail / bar: a place picked (a tap, or A on it). */
    private fun launcherPick(section: com.pokedaisy.app.companion.ui.LibrarySection) {
        launcher.navCursor = -1
        if (section == com.pokedaisy.app.companion.ui.LibrarySection.TOOLS) launcher.toolCursor = 0
        library.selectSection(section)
    }

    /** Onto the rail / bar, on the open place. */
    private fun launcherToRail() {
        launcher.headerCursor = -1
        launcher.viewCursor = false
        launcher.navCursor = if (toolsOpen) 1 else 0
    }

    /** The header's leftmost button (sort). */
    private val headerFirst get() = libraryFocus.header
    /** [headerFirst] is on a button: only [LibraryScreen]'s header has it. The launcher's list draws the same cards
     * under a header of its own, and UP to an unattached requester threw ("FocusRequester is not initialized"). */
    private var headerFirstAttached: Boolean
        get() = libraryFocus.headerAttached
        set(value) { libraryFocus.headerAttached = value }
    private val headerUp: FocusRequester? get() = quickViewFocus.takeIf { quickViewFocusAttached } ?: headerFirst.takeIf { headerFirstAttached }
    /** [quickViewFocus] is on a pill (the classic library with games in it). */
    private var quickViewFocusAttached: Boolean
        get() = libraryFocus.viewsAttached
        set(value) { libraryFocus.viewsAttached = value }

    /** For a card in the games' top row: D-pad UP goes to the open quick view's pill (else the header's leftmost
     * button). A lazy list's top row had nowhere to go - UP did nothing. */
    private val toHeader: () -> FocusRequester? = { headerUp }
    private val noUp: () -> FocusRequester? = { null }

    @Composable
    private fun RomList(
        roms: List<File>,
        m: GbaTextMetrics,
        small: GbaTextMetrics,
        modifier: Modifier = Modifier,
        onRename: (File) -> Unit,
        onDelete: (File) -> Unit,
    ) {
        com.pokedaisy.app.companion.ui.LibraryCollection(roms, grid = false, m, key = { it.absolutePath },
            modifier = modifier, headerUp = { headerUp }) { rom, up ->
            val (rm, rs) = com.pokedaisy.app.companion.ui.libraryRowMetrics(m, small)
            RomRow(rom, rm, rs, onRename = { onRename(rom) }, onDelete = { onDelete(rom) }, upTo = up)
        }
    }

    @Composable
    private fun RomGrid(
        roms: List<File>, m: GbaTextMetrics, small: GbaTextMetrics, modifier: Modifier = Modifier,
        onRename: (File) -> Unit, onDelete: (File) -> Unit,
    ) {
        com.pokedaisy.app.companion.ui.LibraryCollection(roms, grid = true, m, key = { it.absolutePath },
            modifier = modifier, headerUp = { headerUp }) { rom, up ->
            RomTile(rom, m, small, onRename = { onRename(rom) }, onDelete = { onDelete(rom) }, upTo = up)
        }
    }

    /** Shared cover-image box: the auto-captured or manually-set PNG if one
     * exists yet, else a placeholder (cover capture/import is
     * fire-and-forget, so a just-imported ROM briefly has neither). Framed
     * like the save-state screenshots. */
    @Composable
    private fun CoverThumb(rom: File, m: GbaTextMetrics, modifier: Modifier = Modifier) {
        val bitmap = rememberCover(rom)
        com.pokedaisy.app.companion.ui.LibraryCover(bitmap, factsFor(rom).category, m, modifier, randomized = factsFor(rom).randomized)
    }

    /** The immersive views' look at a game: its card, console, cover, ScreenScraper's art where it's been fetched, PLAY and its menu. */
    private fun showcase(m: GbaTextMetrics) = com.pokedaisy.app.companion.ui.LibraryShowcase<File>(
        game = ::libraryGame,
        shape = { GameTitles.platform(this, it) ?: GameTitles.likelyPlatform(it) },
        kind = { factsFor(it).category },
        cover = { rom -> rememberCover(rom) },
        backdrop = { rom -> rememberMedia(rom, GameMedia.Kind.FANART, GameMedia.Kind.SCREENSHOT) },
        logo = { rom -> rememberMedia(rom, GameMedia.Kind.WHEEL) },
        // A hack's is often its base game's on ScreenScraper: our drawing with the hack's own cover there.
        cart = { rom ->
            if (GameTitles.category(this, rom) == com.pokedaisy.app.companion.data.RomCategory.HACK || GameTitles.isRandomized(this, rom))
                com.pokedaisy.app.companion.ui.ShowcaseArt.NONE
            else rememberMedia(rom, GameMedia.Kind.CART, maxSide = 640)
        },
        facts = { rom ->
            val f = launcherFacts(rom)
            listOfNotNull(
                GameTitles.platform(this, rom)?.label,
                f.lastPlayed?.let { tr("Last played {0}", it) },
                tr("Has a save").takeIf { f.hasSave },
            ).let { listOf(it.joinToString("  ·  ")) }
        },
        play = ::play,
        menu = { rom, open, dismiss -> RomOptionsMenu(open, dismiss, rom, m, onRename = { renaming = rom }, onDelete = { deleting = rom }) },
    )

    /** The [revision] each game's newest decoded cover in [coverBitmaps] is keyed by (UI thread only). */
    private val lastCoverKey = HashMap<String, String>()

    /**
     * A game's cover ([CoverThumb]'s, without its box): from [coverBitmaps] at once when it's been decoded before, else
     * decoded off the UI thread once per [revision]. Meanwhile the game's last decoded cover stays up: every [bump] (a
     * cover or cloud sync, the games being named, a long folder scan's saves) changes each key, and the cards showed
     * their placeholder until their covers decoded again, the whole library flashing (PD-AVYWVF, 1.7.1-beta.2: "every
     * 20 seconds or so ... hack with a red background").
     */
    @Composable
    private fun rememberCover(rom: File): androidx.compose.ui.graphics.ImageBitmap? {
        val path = rom.absolutePath
        val key = "$path#$revision"
        val hasCover = factsFor(rom).hasCover
        val shown = if (!hasCover) null else coverBitmaps.get(key) ?: lastCoverKey[path]?.let { coverBitmaps.get(it) }
        val bitmap by produceKeyedState(shown, key, hasCover) {
            if (hasCover && coverBitmaps.get(key) == null) {
                val file = coverFile(rom)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching { BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() }.getOrNull()
                }?.let {
                    coverBitmaps.put(key, it)
                    lastCoverKey[path] = key
                    value = it
                }
            } else if (hasCover) lastCoverKey[path] = key
        }
        return bitmap
    }

    /** The showcase's pictures ([rememberMedia]), apart from the covers so three games' art doesn't push those out. */
    private val mediaBitmaps = object : android.util.LruCache<String, androidx.compose.ui.graphics.ImageBitmap>(COVER_CACHE_BYTES) {
        override fun sizeOf(key: String, value: androidx.compose.ui.graphics.ImageBitmap) = value.width * value.height * 4
    }

    /** The first of [kinds] ScreenScraper fetched for [rom] (GameMedia), about [maxSide] px a side at most. */
    @Composable
    private fun rememberMedia(rom: File, vararg kinds: GameMedia.Kind, maxSide: Int = 1280): com.pokedaisy.app.companion.ui.ShowcaseArt {
        val root = remember { GameMedia.root(this) }
        val file = remember(rom, revision) { kinds.firstNotNullOfOrNull { GameMedia.existing(root, rom, it) } }
        val key = file?.let { "${it.absolutePath}#${it.lastModified()}" }
        val art by produceKeyedState(com.pokedaisy.app.companion.ui.ShowcaseArt(key?.let { mediaBitmaps.get(it) }, loading = true).let {
            if (it.image != null || key == null) com.pokedaisy.app.companion.ui.ShowcaseArt(it.image, loading = false) else it
        }, key) {
            if (value.loading && file != null && key != null) {
                val read = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { decodeMedia(file, maxSide)?.asImageBitmap() }
                read?.let { mediaBitmaps.put(key, it) }
                value = com.pokedaisy.app.companion.ui.ShowcaseArt(read, loading = false)
            }
        }
        return art
    }

    /** The library's margin to the screen's edges (half on a short screen: [com.pokedaisy.app.companion.ui.libraryMargin]). */
    private val SCREEN_MARGIN: androidx.compose.ui.unit.Dp @Composable get() = com.pokedaisy.app.companion.ui.libraryMargin

    private val NARROW_HEADER = 600.dp

    /** The library screen's size, for a game's menu to pick one or two columns. */
    private var screenSize by mutableStateOf(DpSize.Zero)

    /** One entry of a game's menu: the classic view's dropdown and the launcher's B. */
    /** [opens]: it opens a window, a picker or another screen (the launcher's menu comes back when that closes). */
    /** [pixel]: a [com.pokedaisy.app.companion.ui.PixelIcons] bitmap drawn instead of [icon] (the favorite stars). */
    @Composable
    private fun RomOptionsMenu(
        expanded: Boolean,
        onDismiss: () -> Unit,
        rom: File,
        m: GbaTextMetrics,
        onRename: () -> Unit,
        onDelete: () -> Unit,
    ) {
        // Built only while open: every tile in the list draws this menu closed, and the items read files (SAVE TOOLS').
        // Closing keeps the last list, so the popup's closing animation still has its rows.
        val held = remember { arrayOf<List<RomMenuItem>>(emptyList()) }
        LaunchedEffect(expanded, rom) { if (expanded) checkSaveTools(rom) }
        val items = if (expanded) romMenuItems(rom, onRename, onDelete).also { held[0] = it } else held[0]
        com.pokedaisy.app.companion.ui.LibraryGameMenu(expanded, onDismiss, items, m, screenSize)
    }

    /**
     * The save tools each game's save opens in (none: no SAVE TOOLS in its menu), by path, as last worked out by
     * [checkSaveTools]. Never worked out on the UI thread: for a FireRed / Emerald-sized cart it hashes the whole ROM and
     * reads a hack's rules from it, and the library froze doing that for every tile it drew (an ANR on the Thor, 2026-11-30).
     */
    private val menuSaveTools = mutableStateMapOf<String, List<SaveTool>>()
    /** The DS games whose menu has GBA SLOT, by path ([checkSaveTools]). */
    private val menuGbaSlot = mutableStateMapOf<String, Boolean>()

    /** [rom]'s SAVE TOOLS worked out again off the UI thread (its menu just opened: a save may have come or gone), the
     * open menu updated when it changes. */
    private fun checkSaveTools(rom: File) {
        val key = rom.absolutePath
        UiWork.run({ (if (SaveFileEdits.saveOf(this, prefs, rom).isFile) SaveGlances.tools(rom) else emptyList()) to
            GbaSlotGame.offered(rom) }, heavy = true) { result ->
            val (tools, slot) = result.getOrDefault(emptyList<SaveTool>() to false)
            if (menuSaveTools[key] != tools || slot != (key in menuGbaSlot)) {
                menuSaveTools[key] = tools
                if (slot) menuGbaSlot[key] = true else menuGbaSlot.remove(key)
                // The launcher's menu is a list made when it opened: made again, its cursor kept on the same entry.
                val open = launcher.menu
                if (launcherOn && open != null && launcher.current?.absolutePath == key && open.title == romLabel(rom)) {
                    val label = open.items.getOrNull(open.cursor)?.label
                    openLauncherMenu(check = false)
                    launcher.menu?.let { menu -> menu.items.indexOfFirst { it.label == label }.takeIf { it >= 0 }?.let { menu.cursor = it } }
                }
            }
        }
    }

    /** What a game's menu offers, in order (DELETE last). */
    /** CLOUD SYNC's items in a game's menu (only while signed in, with SYNC SAVES on). */
    private fun cloudMenuItems(rom: File): List<RomMenuItem> = buildList {
        val tag = com.pokedaisy.app.cloud.Cloud.tags[rom.absolutePath]
        add(RomMenuItem(tr("CLOUD SAVE"), LibraryIcons.History, opens = true) {
            startActivity(Intent(this@LibraryActivity, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_CLOUD_GAME, rom.absolutePath))
        })
        when (tag) {
            com.pokedaisy.app.cloud.Cloud.Tag.OTHER_COPY ->
                add(RomMenuItem(tr("SYNC THIS COPY"), Icons.Filled.Refresh) { com.pokedaisy.app.cloud.Cloud.useThisCopy(this@LibraryActivity, rom) { syncCloud() } })
            com.pokedaisy.app.cloud.Cloud.Tag.OFF ->
                add(RomMenuItem(tr("SYNC THIS GAME"), Icons.Filled.Refresh) { com.pokedaisy.app.cloud.Cloud.setGameOff(this@LibraryActivity, rom, false) { syncCloud() } })
            else ->
                add(RomMenuItem(tr("DON'T SYNC THIS GAME"), LibraryIcons.VisibilityOff) { com.pokedaisy.app.cloud.Cloud.setGameOff(this@LibraryActivity, rom, true) { bump() } })
        }
    }

    /** Every game's save brought in step with the cloud (the cloud's own thread); the tags redrawn after. */
    private fun syncCloud() {
        if (com.pokedaisy.app.cloud.Cloud.active(this)) {
            com.pokedaisy.app.cloud.Cloud.syncLibrary(this, listRoms()) { bump() }
        }
    }

    private fun romMenuItems(rom: File, onRename: () -> Unit, onDelete: () -> Unit): List<RomMenuItem> {
        return buildList {
            if (rom.absolutePath in prefs.favoriteRoms) {
                add(RomMenuItem(tr("UNFAVORITE"), LibraryIcons.StarBorder, pixel = com.pokedaisy.app.companion.ui.PixelIcons.starOutline) { setFavorite(rom, false) })
            } else {
                add(RomMenuItem(tr("FAVORITE"), Icons.Filled.Star, pixel = com.pokedaisy.app.companion.ui.PixelIcons.star) { setFavorite(rom, true) })
            }
            add(RomMenuItem(tr("INFO"), Icons.Filled.Info, opens = true) { showInfo(rom) })
            add(RomMenuItem(tr("RENAME"), Icons.Filled.Edit, opens = true, onClick = onRename))
            add(RomMenuItem(tr("REPLACE COVER"), Icons.Filled.Search, opens = true) { coverError = null; coverPickerFor = rom })
            add(RomMenuItem(tr("SET COVER"), LibraryIcons.Image, opens = true) { pendingCoverTarget = rom; pickCoverImage.launch("image/*") })
            if (prefs.romCoverManual(rom)) {
                add(RomMenuItem(tr("RESET COVER"), Icons.Filled.Refresh, opens = true) { resettingCover = rom })
            }
            // Two to four GBA games on one link cable (LinkActivity): trades, battles, record mixing between them.
            if (rom.extension.lowercase() !in setOf("gb", "gbc", "nds") && !is3dsRom(rom)) {
                add(RomMenuItem(tr("LINK PLAY"), LibraryIcons.Link, opens = true) {
                    startActivity(Intent(this@LibraryActivity, LinkActivity::class.java).putExtra(LinkActivity.EXTRA_ROM, rom.absolutePath))
                })
            }
            add(RomMenuItem(tr("LOAD SAVE"), LibraryIcons.FileOpen, opens = true) {
                saveImports.begin(rom)?.let { pick -> savePick = pick; pickSaveFile.launch(arrayOf("*/*")) }
            })
            // PKVault (a separate app) edits a copy of the save; LOAD SAVE brings it back.
            add(RomMenuItem(tr("OPEN IN PKVAULT"), LibraryIcons.FileOpen, opens = true) { startOpenInPkVault(rom) })
            add(RomMenuItem(
                tr("EXPORT SAVE"), LibraryIcons.Save, opens = true,
                badge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.EXPORT_SAVE),
            ) { startExportSave(rom) })
            add(RomMenuItem(
                tr("RESTORE BACKUP"), LibraryIcons.History, opens = true,
                badge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.NAMED_BACKUPS),
            ) { showBackups(rom) })
            // CLOUD SYNC (hidden): this game's cloud saves and whether it syncs.
            if (com.pokedaisy.app.cloud.Cloud.active(this@LibraryActivity)) addAll(cloudMenuItems(rom))
            // The save's party and PC boxes, read (and edited) from the file: Gen 3's, Diamond / Pearl / Platinum / HeartGold /
            // SoulSilver's, Black / White's (with their sequels), Red / Blue / Yellow's and Gold / Silver / Crystal's.
            if ((!is3dsRom(rom) && rom.extension.lowercase() !in setOf("gb", "gbc", "nds") || SaveFileEdits.isDsEditable(rom) || SaveFileEdits.isGen5(rom) ||
                    // A Game Boy or 3DS game once [checkSaveTools] knows its cart (read off this thread).
                    menuSaveTools[rom.absolutePath]?.isNotEmpty() == true)) {
                add(RomMenuItem(tr("SAVE EDITOR"), LibraryIcons.Inventory2, opens = true) {
                    startActivity(Intent(this@LibraryActivity, SaveEditorActivity::class.java).putExtra(SaveEditorActivity.EXTRA_ROM, rom.absolutePath))
                })
                // With a save: every tool that opens it (TRADE SAVES, COLLECTION, PAL PARK / POKé TRANSFER) from here.
                // Known only once [checkSaveTools] has looked (the menu's first opening adds it a moment later).
                menuSaveTools[rom.absolutePath]?.takeIf { it.isNotEmpty() }?.let { tools ->
                    add(RomMenuItem(tr("SAVE TOOLS"), LibraryIcons.Inventory2, opens = true) { showSaveTools(rom, tools) })
                }
            }
            // Diamond to SoulSilver: the GBA game in the DS's second slot. Known once [checkSaveTools] has read the header.
            if (rom.absolutePath in menuGbaSlot) add(RomMenuItem(
                tr("GBA SLOT"), LibraryIcons.Link, opens = true,
                badge = com.pokedaisy.app.companion.NewFeatures.badge(com.pokedaisy.app.companion.NewFeatures.GBA_SLOT),
            ) { showGbaSlot(rom) })
            // This game's saves in a folder of its own (another emulator's), or back to the usual search. Not a 3DS game's:
            // its save is Azahar's `main` in PokeDaisy's own folders (N3dsSaves), which LOAD SAVE fills; the folder picked
            // there did nothing while the menu said it would save in it (Discord, 2026-12-04: X Legacy on an RP6).
            if (rom.extension.lowercase() !in com.pokedaisy.app.n3ds.N3dsCart.EXTENSIONS) add(RomMenuItem(tr("SAVE FOLDER"), LibraryIcons.Folder, opens = true) {
                if (!StorageAccess.hasAllFilesAccess(this@LibraryActivity)) {
                    StorageAccess.requestAllFilesAccess(this@LibraryActivity)
                    Toast.makeText(this@LibraryActivity, tr("Grant \"All files access\", then tap the button again"), Toast.LENGTH_LONG).show()
                } else {
                    saveFolderTarget = rom
                    pickGameSaveFolder.launch(null)
                }
            })
            if (prefs.romSaveDir(rom) != null) {
                add(RomMenuItem(tr("DEFAULT SAVE FOLDER"), LibraryIcons.FolderOff) { setGameSaveFolder(rom, null) })
            }
            // A 3DS game's replacement pictures (N3dsTexturePack).
            if (FeatureFlags.n3ds() && rom.extension.lowercase() in com.pokedaisy.app.n3ds.N3dsCart.EXTENSIONS) {
                add(RomMenuItem(tr("TEXTURE PACK"), LibraryIcons.Image, opens = true) { showTexturePack(rom) })
            }
            // The game's cheats, on Settings' CHEATS page (none for a Game Boy game: nothing would run them; a Yellow
            // Legacy player's GameShark code was taken and did nothing, a 1.7.0 report).
            if (rom.extension.lowercase() !in setOf("gb", "gbc")) add(RomMenuItem(tr("CHEATS"), LibraryIcons.Code, opens = true) {
                startActivity(Intent(this@LibraryActivity, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_CHEATS_ROM, rom.absolutePath))
            })
            // A shortcut straight into the game, on Android's home screen (GitHub #182).
            add(RomMenuItem(tr("ADD TO HOME"), Icons.Filled.Home) {
                if (!HomeShortcut.request(this@LibraryActivity, rom, romLabel(rom), coverFile(rom))) {
                    AppToast.show(this@LibraryActivity, tr("Your home screen can't add shortcuts"), long = true)
                }
            })
            add(RomMenuItem(tr("HIDE"), LibraryIcons.VisibilityOff) { hideRom(rom) })
            // Only a file the app holds: any other is the player's own, hidden but never deleted - unless the app made it (RANDOMIZE).
            if (RomFolder.isImported(this@LibraryActivity, prefs, rom) || com.pokedaisy.app.companion.ui.RomRandomizeFlow.madeByTool(
                    prefs.madeRoms, rom.absolutePath, rom.name, GameTitles.isRandomized(this@LibraryActivity, rom))) {
                add(RomMenuItem(tr("DELETE"), Icons.Filled.Delete, danger = true, opens = true, onClick = onDelete))
            }
        }
    }

    /** "⋮" button + its menu, sharing one Box so the popup anchors at the icon. [menu] / [onMenu]: the
     * row's own (a long press on the row opens it too). */
    @Composable
    private fun RomMenuButton(rom: File, m: GbaTextMetrics, menu: Boolean, onMenu: (Boolean) -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
        Box {
            MenuDots(m) { onMenu(true) }
            RomOptionsMenu(menu, onDismiss = { onMenu(false) }, rom = rom, m = m, onRename = onRename, onDelete = onDelete)
        }
    }

    /** The "⋮" button alone (the launcher's opens its own menu). */
    @Composable
    private fun MenuDots(m: GbaTextMetrics, onClick: () -> Unit) {
        com.pokedaisy.app.companion.ui.LibraryMenuDots(m, onClick)
    }

    /** A long press's menu: opens it with a light tick (the device's long-press haptic). */
    @Composable
    private fun longPressMenu(open: () -> Unit): () -> Unit {
        return com.pokedaisy.app.companion.ui.libraryLongPress(open)
    }

    private fun setFavorite(rom: File, on: Boolean) {
        libraryPreferences.setFavorite(rom.absolutePath, on)
        bump()
    }

    /** Labels (lower-cased) two or more of the library's games share, worked out once per [revision]. */
    private var sameNames = emptySet<String>()
    private var sameNamesRevision = -1

    /** What the list shows under a game's name, by Settings > GAME PATHS. */
    private fun pathLine(rom: File, game: com.pokedaisy.app.companion.ui.LibraryGame): String? =
        when (com.pokedaisy.app.companion.LibraryPathMode.of(prefs.libraryPathMode)) {
            com.pokedaisy.app.companion.LibraryPathMode.OFF -> null
            com.pokedaisy.app.companion.LibraryPathMode.FULL -> game.path
            com.pokedaisy.app.companion.LibraryPathMode.MATCHING -> {
                if (sameNamesRevision != revision) {
                    // The names alone: a whole card's facts for every game (its save looked for, its cover...) froze the list.
                    sameNames = listRoms().groupingBy { romLabel(it).lowercase() }.eachCount().filterValues { it > 1 }.keys
                    sameNamesRevision = revision
                }
                if (game.label.lowercase() in sameNames) File(game.path).name else null
            }
        }

    private fun libraryGame(rom: File): com.pokedaisy.app.companion.ui.LibraryGame {
        val facts = factsFor(rom)
        return com.pokedaisy.app.companion.ui.LibraryGame(rom.absolutePath, facts.label,
            prefs.romSourcePath(rom) ?: rom.absolutePath, playing = rom.absolutePath == prefs.lastRomPath,
            isNew = facts.isNew, hasSave = facts.hasSave, favorite = rom.absolutePath in prefs.favoriteRoms,
            support = when (rom.absolutePath) {
                in blockedRoms -> com.pokedaisy.app.companion.ui.LibrarySupport.BLOCKED
                in unsupportedRoms -> com.pokedaisy.app.companion.ui.LibrarySupport.UNSUPPORTED
                in partialRoms -> com.pokedaisy.app.companion.ui.LibrarySupport.PARTIAL
                in officialKitRoms -> com.pokedaisy.app.companion.ui.LibrarySupport.OFFICIAL_KIT
                in kitRoms -> com.pokedaisy.app.companion.ui.LibrarySupport.KIT
                else -> com.pokedaisy.app.companion.ui.LibrarySupport.FULL
            },
            cloud = when (com.pokedaisy.app.cloud.Cloud.tags[rom.absolutePath]) {
                com.pokedaisy.app.cloud.Cloud.Tag.CONFLICT -> com.pokedaisy.app.companion.ui.LibraryCloud.CONFLICT
                com.pokedaisy.app.cloud.Cloud.Tag.WAITING, com.pokedaisy.app.cloud.Cloud.Tag.OTHER_COPY -> com.pokedaisy.app.companion.ui.LibraryCloud.WAITING
                else -> com.pokedaisy.app.companion.ui.LibraryCloud.NONE
            })
    }

    @Composable
    private fun RomRow(
        rom: File, m: GbaTextMetrics, small: GbaTextMetrics, onRename: () -> Unit, onDelete: () -> Unit, upTo: () -> FocusRequester? = noUp,
        launcherCard: LauncherCard? = null, showPath: Boolean = true,
    ) {
        var menu by remember { mutableStateOf(false) }
        val game = libraryGame(rom)
        com.pokedaisy.app.companion.ui.LibraryRomRow(game, m, small,
            selected = game.playing && launcherCard == null, cursor = launcherCard?.cursor == true,
            upTo = upTo, path = if (showPath) pathLine(rom, game) else null, onClick = launcherCard?.onTap ?: { play(rom) },
            onLongClick = longPressMenu { launcherCard?.onMenu?.invoke() ?: run { menu = true } },
            cover = { CoverThumb(rom, m, it) },
            menu = { if (launcherCard != null) MenuDots(m, launcherCard.onMenu)
                else RomMenuButton(rom, m, menu, { menu = it }, onRename, onDelete) })
    }

    @Composable
    private fun RomTile(
        rom: File, m: GbaTextMetrics, small: GbaTextMetrics, onRename: () -> Unit, onDelete: () -> Unit, upTo: () -> FocusRequester? = noUp,
        launcherCard: LauncherCard? = null,
    ) {
        var menu by remember { mutableStateOf(false) }
        val game = libraryGame(rom)
        com.pokedaisy.app.companion.ui.LibraryRomTile(game, m, small,
            selected = game.playing && launcherCard == null, cursor = launcherCard?.cursor == true, upTo = upTo,
            onClick = launcherCard?.onTap ?: { play(rom) },
            onLongClick = longPressMenu { launcherCard?.onMenu?.invoke() ?: run { menu = true } },
            cover = { CoverThumb(rom, m, it) },
            menu = { RomOptionsMenu(menu, onDismiss = { menu = false }, rom = rom, m = m, onRename = onRename, onDelete = onDelete) })
    }

    /** A card in the launcher: its cursor, a tap (the cursor onto it, then play), a long press / ⋮ (the launcher's menu). */
    private class LauncherCard(val cursor: Boolean, val onTap: () -> Unit, val onMenu: () -> Unit)

    /** What the library is filtered by, over the games: a tap opens SEARCH again, CLEAR shows them all. */
    @Composable
    private fun SearchStrip(m: GbaTextMetrics) {
        if (!toolsOpen) com.pokedaisy.app.companion.ui.LibrarySearchStrip(searchQuery, m, { searching = true }, ::search)
    }

    /** Imported ROMs plus the linked folders' supported ones (from their last scan). */
    /** The library, alphabetical. Every ROM it lists for the first time is dated ([RomAdded]): NEW
     * unless setup is running or a newly linked folder's first scan brought it in. Any thread. */
    /** [listRoms] as the library shows it: SUPPORTED ONLY leaves out what the companion can't read. */
    private fun shownRoms(): List<File> = listRoms().let { roms ->
        if (prefs.librarySupportedOnly) roms.filterNot { it.absolutePath in unsupportedRoms } else roms
    }.let { roms ->
        val query = searchQuery
        if (query.isBlank()) roms else roms.filter { matchesSearch(query, listOf(romLabel(it), it.name)) }
    }

    private fun listRoms(): List<File> = RomFolder.libraryRoms(this, prefs).also { roms ->
        RomAdded.record(this, roms, initial = setup != null || linkingFolder)
        libraryPreferences.reload()
    }

    /** A folder was just linked: its first scan's ROMs are the library being set up, not new games. */
    @Volatile private var linkingFolder = false

    private fun coverFile(rom: File): File = File(coversDir, "${rom.name}.png")

    /** A blocked game about to play with a game kit, and its block (the notice); a ROM checked and not blocked. */
    internal var kitBlockNotice by mutableStateOf<Pair<File, com.pokedaisy.app.companion.data.BlockedGame>?>(null)
    private var kitBlockChecked: String? = null
    /** A DS cart whose secure area is still encrypted (RomIdentity.ndsSecureAreaEncrypted): it would start on a white
     * screen, so the library says why first; a ROM checked and fine, or played anyway. */
    internal var encryptedDs by mutableStateOf<File?>(null)
    /** A DS dump cut short (RomIdentity.ndsCutShort): it would stop on a black screen, so the library says why first. */
    internal var cutShortDs by mutableStateOf<File?>(null)
    private var encryptedDsChecked: String? = null
    /** A 3DS cart whose contents are still encrypted (N3dsCart.Header.decrypted): it can't play, the library says why. */
    internal var encrypted3ds by mutableStateOf<File?>(null)
    /** A game kit whose game didn't get going last time (GameKitFiles.takeSuspect): asked whether to turn it off. */
    internal var suspectKit by mutableStateOf<String?>(null)

    /** A launch waiting on [RomCrcs.prepare] (its game): [GameLoadingCover] dims the library over it, and nothing else
     * can be pressed or started meanwhile. Internal for ui-preview. */
    internal var preparing by mutableStateOf<File?>(null)

    private fun play(rom: File) {
        if (preparing != null || saveImports.importing != null) return
        // A blocked game with a kit (docs/plans/game-kits.md): its developer's message once, before it plays with the kit.
        if (rom.absolutePath in kitRoms && rom.absolutePath !in prefs.gameKitsBlockSeen && kitBlockChecked != rom.absolutePath) {
            preparing = rom
            kotlin.concurrent.thread(name = "pokedaisy-kit-block") {
                val b = runCatching { CompanionSupport.listed(rom) }.getOrNull()
                runOnUiThread {
                    preparing = null
                    if (b != null) kitBlockNotice = rom to b else { kitBlockChecked = rom.absolutePath; play(rom) }
                }
            }
            return
        }
        // An encrypted DS dump never starts (no BIOS key here to decrypt it): say so before the white screen.
        if (encryptedDsChecked != rom.absolutePath && (rom.extension.equals("nds", ignoreCase = true) || RomArchive.isArchive(rom))) {
            preparing = rom
            kotlin.concurrent.thread(name = "pokedaisy-ds-secure-area") {
                val encrypted = runCatching { RomIdentity.ndsSecureAreaEncrypted(rom) }.getOrDefault(false)
                val cutShort = !encrypted && runCatching { RomIdentity.ndsCutShort(rom) }.getOrDefault(false)
                runOnUiThread {
                    preparing = null
                    encryptedDsChecked = rom.absolutePath
                    when {
                        encrypted -> encryptedDs = rom
                        cutShort -> cutShortDs = rom
                        else -> play(rom)
                    }
                }
            }
            return
        }
        // A 3DS cart is never read whole before it starts (no CRC: it's gigabytes); the game screen plays it.
        if (FeatureFlags.n3ds() && rom.extension.lowercase() in com.pokedaisy.app.n3ds.N3dsCart.EXTENSIONS) {
            // An encrypted dump can't play (no console keys here): say so rather than a game screen that never starts.
            if (com.pokedaisy.app.n3ds.N3dsCart.header(rom)?.decrypted == false) {
                encrypted3ds = rom
                return
            }
            // A release build downloads the 3DS core on the first 3DS game (NativePacks).
            // AZAHAR RF (3DS CORE) is a download of its own, asked for the first time a game starts on it.
            com.pokedaisy.app.n3ds.N3dsNative.missingPack(this)?.let {
                askPack(it, tr(if (it.id == NativePacks.N3DS_RF) "3DS CORE" else "3DS GAMES")) { launch(rom) }; return
            }
            launch(rom)
            return
        }
        // A Wii disc (FeatureFlags.wii): its own game screen, played in place (never read whole).
        if (FeatureFlags.wii() && rom.extension.lowercase() in com.pokedaisy.app.wii.WiiDisc.EXTENSIONS &&
            com.pokedaisy.app.wii.WiiDisc.isDisc(rom)) {
            // No console keys are built in: the player's own keys.bin first (WiiKeys).
            if (!com.pokedaisy.app.wii.WiiKeys.present(this)) {
                wiiKeysError = null
                wiiKeysFor = rom
                return
            }
            secondScreen.dismiss()
            libraryPreferences.recordPlay(rom.absolutePath)
            val onMain = Screens.mainDisplayLaunch(this)
            val intent = Intent(this, com.pokedaisy.app.wii.WiiGameActivity::class.java)
                .putExtra(com.pokedaisy.app.wii.WiiGameActivity.EXTRA_DISC, rom.absolutePath)
            if (onMain != null) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            holdLookThen { startActivity(intent, onMain) }
            return
        }
        // A ROM whose CRC isn't known (or an archive) is read / unpacked first, off the UI thread: the game's window did
        // it on its own and froze on a 512 MB DS cart.
        if (RomCrcs.needsPrepare(this, rom)) {
            preparing = rom
            kotlin.concurrent.thread(name = "pokedaisy-prepare") {
                RomCrcs.prepare(this, rom)
                runOnUiThread {
                    launch(rom)
                    preparing = null
                }
            }
            return
        }
        launch(rom)
    }

    private fun launch(rom: File) {
        if (!NativeCode.runs) { AppToast.show(this, NativeCode.whyNot(), long = true); return }
        // Its art, ready for the game's own loading screen.
        kotlin.concurrent.thread(name = "pokedaisy-loading-art", isDaemon = true) { LoadingArt.read(this, rom) }
        // The game puts its own window on the second screen.
        secondScreen.dismiss()
        launcher.menu = null
        libraryPreferences.recordPlay(rom.absolutePath)
        // Opened on the bottom screen, the game still goes to the top one (Screens.mainDisplayLaunch).
        val onMain = Screens.mainDisplayLaunch(this)
        val intent = Intent(this, PokeDaisyActivity::class.java).putExtra(EXTRA_ROM, rom.absolutePath)
            .putExtra(EXTRA_LAUNCHED_FROM, CrashReports.LAUNCHED_FROM_LIBRARY)
        if (onMain != null) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        holdLookThen { startActivity(intent, onMain) }
    }

    /** The library's own picture held over it while a game opens ([LaunchCover]); dropped in [onResume]. */
    private val launchCover by lazy { LaunchCover(this) { isResumed } }

    private fun holdLookThen(start: () -> Unit) = launchCover.holdThen(start)

    /** Blocking: fetches+caches [rom]'s cover over the network - its
     * RetroAchievements box art when a Web API key is set, else SteamGridDB's
     * icon for a known game ([CoverArtSync.fetchOne] — shared with
     * SettingsActivity's Cover Art screen). Call only from a background thread
     * — never the UI thread (network I/O), never inside a Compose recomposition
     * (the ROM's SHA1 / MD5 are whole-file reads). */
    private fun generateAutoCoverBlocking(rom: File, ss: CoverArtSync.ScreenScraperPass = CoverArtSync.ScreenScraperPass.of(prefs)): Boolean =
        CoverArtSync.fetchOne(rom, coverFile(rom), prefs, ss = ss, mediaRoot = GameMedia.root(this), label = romLabel(rom)) ==
            CoverArtSync.Status.FETCHED

    /** Fire-and-forget wrapper for a single ROM — used right after import or
     * a manual Reset Cover, both triggered from the UI thread. */
    private fun generateAutoCoverAsync(rom: File) {
        Thread({
            generateAutoCoverBlocking(rom)
            runOnUiThread { launcher.mediaChanged(); bump() }
        }, "pokedaisy-cover-fetch").apply { isDaemon = true; start() }
    }

    /** Backfills a cover for every listed ROM that doesn't have one yet
     * (skips ROMs with a manually-picked cover) — called on Refresh so ROMs
     * imported before an API key was set, or before this feature existed,
     * catch up. Runs entirely off the UI thread: hashing + fetching several
     * ROMs in a row is real work (see generateAutoCoverBlocking's doc). */
    private fun backfillCovers(quiet: Boolean = false) {
        Thread({
            val ss = CoverArtSync.ScreenScraperPass.of(prefs)
            val roms = listRoms()
            val missing = roms.filterNot { rom -> coverFile(rom).let { it.isFile && it.length() > 0 } }.mapTo(HashSet()) { it.absolutePath }
            // Counted over the games with no cover yet, the only ones that take time.
            val task = if (missing.isEmpty() || BackgroundTasks.running(BackgroundTasks.COVERS)) null
                else BackgroundTasks.Task(BackgroundTasks.NEW_COVERS, tr("FETCHING COVERS"), quiet).also { t -> runOnUiThread { BackgroundTasks.show(t) } }
            var any = false
            var fetched = 0
            var done = 0
            var shownAt = System.nanoTime()
            for (rom in roms) {
                val waited = rom.absolutePath in missing
                if (waited && task != null) { val (n, label) = done to romLabel(rom); runOnUiThread { task.progress(n, missing.size, label) } }
                if (runCatching { generateAutoCoverBlocking(rom, ss) }.getOrDefault(false)) {
                    any = true
                    fetched++
                    // They show as they come, not all at the end.
                    if (System.nanoTime() - shownAt > COVERS_SHOWN_NANOS) { shownAt = System.nanoTime(); runOnUiThread { bump() } }
                }
                if (waited) done++
            }
            runOnUiThread {
                task?.let { BackgroundTasks.finish(it, tr("DONE — {0} ROM(S) CHECKED, {1} NEW COVER(S)", missing.size, fetched)) }
                // ScreenScraper media may have landed without a new cover.
                if (prefs.screenScraperAccount != null) launcher.mediaChanged()
                if (any || prefs.screenScraperAccount != null) bump()
            }
        }, "pokedaisy-cover-backfill-scan").apply { isDaemon = true; start() }
    }

    /** REPLACE COVER's window: the ROM it's open for (internal for the ui-preview harness). */
    internal var coverPickerFor by mutableStateOf<File?>(null)
    /** Canned picker data for the ui-preview harness (no network there). */
    internal var coverSourceOverride: CoverSource? = null
    private var coverSaving by mutableStateOf(false)
    /** EXPAND's one-time introduction is up ([com.pokedaisy.app.companion.ui.ExpandIntro]). */
    private var expandIntro by mutableStateOf(false)
    /** This update's WHAT'S NEW, until it's closed (internal for the ui-preview harness). */
    internal var whatsNew by mutableStateOf<com.pokedaisy.app.companion.WhatsNew.Notes?>(null)
    /** The support window is up ([com.pokedaisy.app.companion.SupportAsk]; internal for ui-preview). */
    internal var supportAsk by mutableStateOf(false)
    private var coverError by mutableStateOf<String?>(null)

    /** Downloads the picked icon over [rom]'s cover (only swapped once it has
     * fully arrived) and marks it manual, so Refresh won't touch it and
     * RESET COVER can go back to the automatic pick. */
    private fun saveSteamGridCover(rom: File, icon: SteamGridDbClient.Icon) {
        coverSaving = true
        coverError = null
        Thread({
            // ScreenScraper's tile is a file already here (its path); the others are downloads.
            val ok = if (icon.url.startsWith("/")) {
                runCatching { File(icon.url).copyTo(coverFile(rom), overwrite = true) }.isSuccess
            } else {
                SteamGridDbClient.download(icon.url, coverFile(rom))
            }
            runOnUiThread {
                coverSaving = false
                if (ok) {
                    prefs.setRomCoverManual(rom, true)
                    coverPickerFor = null
                    coverChanged()
                } else {
                    coverError = tr("COULDN'T DOWNLOAD THAT ONE - TRY ANOTHER")
                }
            }
        }, "pokedaisy-cover-pick").apply { isDaemon = true; start() }
    }

    /** INFO: the quick facts at once, then again with the hashes (a whole-ROM read). */
    private fun showInfo(rom: File) {
        // The quick facts read the header and list the saves folder for backups: off the UI thread too.
        whileWorking({ AndroidGameInfo.read(this, prefs, rom, hashes = false) }) { result ->
            gameInfo = result.getOrNull() ?: return@whileWorking
            Thread({
                val full = AndroidGameInfo.read(this, prefs, rom, hashes = true)
                runOnUiThread { if (gameInfo?.title == full.title) gameInfo = full }
            }, "pokedaisy-game-info").apply { isDaemon = true; start() }
        }
    }

    /** Native URI access feeds the common bounded reader and request ownership. */
    private fun readPickedSave(pick: SaveImportFlow.Request<File>, uri: Uri) {
        Thread({
            val bytes = runCatching {
                contentResolver.openInputStream(uri)?.let { GameSaves.readPicked(it.source()) }
            }.getOrNull()
            val name = RomUris.displayName(this, uri) ?: tr("the picked file")
            val read = runCatching { GameSaves.readFor(pick.target, bytes) }.getOrElse { SaveImportFlow.Read(bytes) }
            runOnUiThread { reportSaveRead(saveImports.ready(pick, read, name)) }
        }, "pokedaisy-read-save").apply { isDaemon = true; start() }
    }

    private fun reportSaveRead(problem: SaveImportFlow.Problem?) {
        if (problem == null) return
        val message = when (problem.failure) {
            SaveImportFlow.Failure.UNREADABLE -> tr("Couldn't read {0}", problem.fileName)
            SaveImportFlow.Failure.OTHER_GAME -> tr("That isn't a save of this game")
            SaveImportFlow.Failure.TOO_LARGE -> tr("{0} is too big for a save file. Another emulator's save state can't be loaded: save inside the game there, then pick that save.", problem.fileName)
        }
        AppToast.show(this, message, long = true)
    }

    /** A 3DS game: its save is the app's own `main` (no save file beside the ROM, no GBA link cable, cheats or editor yet). */
    private fun is3dsRom(rom: File) = FeatureFlags.n3ds() && rom.extension.lowercase() in com.pokedaisy.app.n3ds.N3dsCart.EXTENSIONS

    /** Every backup of [rom]'s save: the named ones, the ones each start takes ([SaveBackups]) and LOAD SAVE's. */
    private fun showBackups(rom: File) {
        // Off the UI thread: it lists the whole saves folder (a RetroArch one can hold thousands of files).
        whileWorking({ GameBackups.of(this, prefs, rom).list() }) { result ->
            val found = result.getOrNull()
            // With a save there's always one to name, so the window opens before the first backup too.
            if (found == null || (found.backups.isEmpty() && !found.hasSave)) {
                backupPick = null
                AppToast.show(this, tr("No backups of this game's save yet"), long = true)
            } else {
                backupPick = BackupPick(rom, found.backups, found.hasSave)
            }
        }
    }

    /** A backup named, renamed or deleted, then the list read again: [done] says so. */
    private fun changeBackups(rom: File, done: String?, change: GameBackups.() -> Unit) {
        whileWorking({ GameBackups.of(this, prefs, rom).change() }) { result ->
            val message = if (result.isSuccess) done else tr("That didn't work: the backups are as they were. Is the storage full?")
            message?.let { AppToast.show(this, it, long = result.isFailure) }
            showBackups(rom)
        }
    }

    /** A backup goes through LOAD SAVE's own confirm, so the current save is kept too. */
    private fun readBackup(rom: File, backup: LibraryBackup<File>) {
        val pick = saveImports.begin(rom) ?: return
        Thread({
            val bytes = runCatching { GameSaves.readPicked(backup.source.source()) }.getOrNull()
            runOnUiThread { reportSaveRead(saveImports.ready(pick, bytes, backup.name ?: backup.source.name)) }
        }, "pokedaisy-read-backup").apply { isDaemon = true; start() }
    }

    private fun loadSave(p: SaveImportFlow.Pending<File>) {
        Thread({
            val result = runCatching { GameSaves.load(this, prefs, p.target, p.bytes) }
                .getOrElse { GameSaves.Result.Failed(tr("Can't write the save")) }
            runOnUiThread {
                if (saveImports.finished(p)) {
                    val msg = when (result) {
                        is GameSaves.Result.Loaded -> result.backup?.let { tr("Save loaded - the old one is {0}", it.name) } ?: tr("Save loaded")
                        is GameSaves.Result.Failed -> result.reason
                    }
                    AppToast.show(this, msg, long = true)
                    bump()
                }
            }
        }, "pokedaisy-load-save").apply { isDaemon = true; start() }
    }

    private fun startExportSave(rom: File) {
        if (preparing != null || saveImports.importing != null) return
        Thread({
            // A 3DS game's is Azahar's `main`, not a battery file beside the ROM. Worked out once, off the UI thread.
            val save = GameSaves.exportFile(this, prefs, rom)
            val hasSave = save.isFile && save.length() > 0L
            runOnUiThread {
                if (!hasSave) {
                    AppToast.show(this, tr("This game has no save yet"), long = true)
                } else {
                    exportSaveTarget = save
                    exportSaveFile.launch(save.name)
                }
            }
        }, "pokedaisy-export-save").apply { isDaemon = true; start() }
    }

    /** OPEN IN PKVAULT: PKVault (io.github.alifharandi.pkvault) works inside its own folder, so it gets a copy of the
     *  save in our cache, shared read-only; LOAD SAVE brings an edited copy back. The game's save is never handed out. */
    private fun startOpenInPkVault(rom: File) {
        if (preparing != null || saveImports.importing != null) return
        Thread({
            // A 3DS game's is Azahar's `main`, not a battery file beside the ROM. Worked out once, off the UI thread.
            val save = GameSaves.exportFile(this, prefs, rom)
            val hasSave = save.isFile && save.length() > 0L
            val copy = if (hasSave) File(File(cacheDir, "saves").apply { mkdirs() }, save.name) else null
            if (copy != null) runCatching { save.copyTo(copy, overwrite = true) }.onFailure { return@Thread }
            runOnUiThread {
                if (!hasSave) {
                    AppToast.show(this, tr("This game has no save yet"), long = true)
                    return@runOnUiThread
                }
                // The FileProvider authority is the one AppUpdate and BugReports share; `saves/` is one of its paths.
                val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.updates", copy!!)
                val intent = Intent("io.github.alifharandi.pkvault.OPEN_SAVE")
                    .setDataAndType(uri, "application/octet-stream")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    .setPackage("io.github.alifharandi.pkvault")
                runCatching { startActivity(intent) }
                    .onFailure { AppToast.show(this, tr("PKVault is not installed"), long = true) }
            }
        }, "pokedaisy-open-pkvault").apply { isDaemon = true; start() }
    }

    private fun exportSave(save: File, uri: Uri) {
        Thread({
            val result = runCatching { GameSaves.export(this, save, uri) }
                .getOrElse { GameSaves.ExportResult.Failed(tr("Can't export the save")) }
            // A failed copy leaves the picker's new file empty: take it away again.
            if (result is GameSaves.ExportResult.Failed) deleteExportDocument(uri)
            runOnUiThread {
                val msg = when (result) {
                    is GameSaves.ExportResult.Exported -> tr("Save exported")
                    is GameSaves.ExportResult.Failed -> result.reason
                }
                AppToast.show(this, msg, long = true)
            }
        }, "pokedaisy-export-save").apply { isDaemon = true; start() }
    }

    private fun deleteExportDocument(uri: Uri) {
        runCatching { android.provider.DocumentsContract.deleteDocument(contentResolver, uri) }
    }

    /** Takes [rom] out of the library, keeping the file, its name, cover and saves;
     * Settings > HIDDEN GAMES shows it again. */
    private fun hideRom(rom: File) {
        prefs.hiddenRoms = prefs.hiddenRoms + rom.absolutePath
        AppToast.show(this, tr("Hidden - show it again in Settings > Hidden games"))
        bump()
    }

    /** Blocking: off the UI thread. */
    private fun setManualCover(rom: File, uri: Uri) {
        runCatching {
            val src = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: return
            val cropped = cropToIconAspect(src)
            val out = coverFile(rom)
            out.parentFile?.mkdirs()
            val tmp = File(out.parentFile, "${out.name}.tmp")
            tmp.outputStream().use { cropped.compress(Bitmap.CompressFormat.PNG, 92, it) }
            tmp.renameTo(out)
            prefs.setRomCoverManual(rom, true)
        }
    }

    /** Reverts to the auto cover: clears the manual flag, drops the current
     * file, and immediately re-queues a fetch so a cover is never left
     * simply missing (for a known, fetchable hack; otherwise back to the
     * placeholder icon). */
    private fun resetCover(rom: File) {
        prefs.setRomCoverManual(rom, false)
        coverFile(rom).delete()
        coverChanged()
        generateAutoCoverAsync(rom)
    }

    /** A cover picked or reset: the list and the launcher's media screen, which caches a game's media until told
     * (its box art showed ScreenScraper's after REPLACE COVER, the list the new one). */
    private fun coverChanged() {
        launcher.mediaChanged()
        bump()
    }

    /** Center-crops [src] to [ICON_ASPECT] (never upscales), then caps the
     * long edge at [MAX_COVER_WIDTH] so a manually-picked photo doesn't
     * balloon the covers/ folder. */
    private fun cropToIconAspect(src: Bitmap): Bitmap {
        val srcRatio = src.width.toFloat() / src.height
        val (cw, ch) = if (srcRatio > ICON_ASPECT) {
            (src.height * ICON_ASPECT).toInt().coerceAtLeast(1) to src.height
        } else {
            src.width to (src.width / ICON_ASPECT).toInt().coerceAtLeast(1)
        }
        val x = ((src.width - cw) / 2).coerceAtLeast(0)
        val y = ((src.height - ch) / 2).coerceAtLeast(0)
        val cropped = Bitmap.createBitmap(src, x, y, cw.coerceAtMost(src.width - x), ch.coerceAtMost(src.height - y))
        if (cropped.width <= MAX_COVER_WIDTH) return cropped
        val scale = MAX_COVER_WIDTH.toFloat() / cropped.width
        return Bitmap.createScaledBitmap(cropped, MAX_COVER_WIDTH, (cropped.height * scale).toInt().coerceAtLeast(1), true)
    }

    /**
     * Copies [uri] aside and checks it with [CompanionSupport] (a whole-file
     * hash for big ROMs, so off the UI thread): a supported ROM goes straight
     * into the library, anything else waits on the "not supported" confirm.
     * A `.zip` / `.7z` is unpacked: its ROM joins the library under the
     * archive's name (`Emerald.zip` -> `Emerald.gba`).
     */
    /** A .pdkit opened with the app ([startImport]): GAME KITS' window over it, which reads and deletes the copy. */
    private fun openKit(file: File) {
        if (!FeatureFlags.gameKits(this)) {
            file.delete()
            AppToast.show(this, tr("This version of PokeDaisy can't add game kits"), long = true)
            return
        }
        startActivity(
            Intent(this, SettingsActivity::class.java)
                .putExtra(SettingsActivity.EXTRA_SCREEN, SettingsActivity.SCREEN_GAME_KITS)
                .putExtra(SettingsActivity.EXTRA_KIT_FILE, file.absolutePath),
        )
    }

    /** [uri] names a 3DS cart (`.3ds` / `.cci`), by its path or its display name. */
    private fun is3dsUri(uri: Uri): Boolean = FeatureFlags.n3ds() && runCatching {
        val name = RomUris.originalPath(this, uri) ?: RomUris.displayName(this, uri) ?: uri.lastPathSegment.orEmpty()
        name.substringAfterLast('.', "").lowercase() in com.pokedaisy.app.n3ds.N3dsCart.EXTENSIONS
    }.getOrDefault(false)

    private fun startImport(uri: Uri, play: Boolean) {
        // VIEW is exported: any app can point it anywhere. Never this app's own files (RomIntake).
        if (RomIntake.isOwn(this, uri)) return
        if (!play && is3dsUri(uri)) return add3dsFile(uri)
        Thread({
            val pending = try {
                var tmp = File(importDir, "import-${System.currentTimeMillis()}.gba")
                try {
                    contentResolver.openInputStream(uri)?.use { input -> tmp.outputStream().use { RomIntake.copyCapped(input, it) } }
                } catch (t: Throwable) {
                    tmp.delete()
                    throw t
                }
                var name = RomUris.sanitizeFileName(RomUris.displayName(this, uri) ?: "imported-${System.currentTimeMillis()}.gba")
                // A game kit opened with the app: GAME KITS shows what it is and asks before adding it.
                if (GameKitFiles.looksLikeKit(name, tmp)) {
                    val kit = File(importDir, "kit-${System.currentTimeMillis()}.pdkit")
                    if (!tmp.renameTo(kit)) tmp.delete()
                    runOnUiThread { openKit(kit) }
                    return@Thread
                }
                // A BPS or xdelta patch picked as a ROM file (or opened with the app): PATCH A ROM takes it from here.
                val head = tmp.inputStream().use { s -> ByteArray(4).also { s.read(it) } }
                if (BpsPatch.looksLikeBps(head) || XdeltaPatch.looksLikeXdelta(head) || UpsPatch.looksLikeUps(head) ||
                    head.size >= 4 && head.copyOfRange(0, 4).decodeToString() == "PATC") {
                    tmp.delete()
                    runOnUiThread { patcher.start(uri, name) }
                    return@Thread
                }
                // A 3DS game's patch set (a zip of patches, no ROM in it): PATCH A ROM builds the game from it.
                if (com.pokedaisy.app.n3ds.XyLegacyPatch.looksLikePatch(tmp)) {
                    runOnUiThread { patcher.startLegacy(tmp, name) }
                    return@Thread
                }
                RomArchive.sniff(tmp)?.let { format ->
                    val rom = File(importDir, "${tmp.name}.rom")
                    val entry = RomArchive.extract(tmp, rom, format)
                    tmp.delete()
                    if (entry == null) {
                        runOnUiThread { AppToast.show(this, tr("No GBA ROM in {0}", name), long = true) }
                        return@Thread
                    }
                    val base = name.takeIf { it.substringAfterLast('.', "").lowercase() in RomArchive.EXTENSIONS }
                        ?.substringBeforeLast('.') ?: entry.name.substringAfterLast('/').substringBeforeLast('.')
                    name = RomUris.sanitizeFileName("$base.${entry.extension}")
                    tmp = rom
                }
                if (tmp.length() > 0 && RomIdentity.looksLikeRom(tmp)) {
                    PendingImport(tmp, name, RomUris.originalPath(this, uri), play)
                } else {
                    tmp.delete(); null
                }
            } catch (t: Throwable) {
                null
            } ?: return@Thread
            // Supported, or an expansion hack the app reads by itself: no "add anyway?" for a game the companion will read.
            val supported = CompanionSupport.isSupported(pending.tmp) ||
                runCatching { CompanionSupport.verdict(pending.tmp) }.getOrNull() == CompanionSupport.Verdict.PARTIAL
            runOnUiThread { if (supported) finishImport(pending) else pendingImport = pending }
        }, "pokedaisy-import").apply { isDaemon = true; start() }
    }

    /**
     * ADD A ROM FILE on a 3DS game: it's gigabytes and plays where it is, never copied (the import's copy stopped at its cap
     * and said nothing: Discord / in-app reports, 1.7.0, "my 3ds roms will not open"). Its folder is linked instead, as ADD A
     * ROMS FOLDER does, so the scan lists it in place; a file with no path of its own (a provider's) says how to add it.
     */
    private fun add3dsFile(uri: Uri) {
        Thread({
            val file = runCatching { RomUris.originalPath(this, uri)?.let(::File)?.takeIf { it.isFile && it.canRead() } }.getOrNull()
            val dir = file?.parentFile?.takeIf { it.listFiles() != null }?.absolutePath
            runOnUiThread {
                if (dir != null) linkRomsFolder(dir)
                else AppToast.show(this, tr("A 3DS game plays where it is and is never copied. Add the folder it's in with ADD A ROMS FOLDER."), long = true)
            }
        }, "pokedaisy-import-3ds").apply { isDaemon = true; start() }
    }

    /** Moves an accepted import into the library (replacing a same-named ROM, as before). */
    private fun finishImport(p: PendingImport) {
        val out = File(romsDir, p.name)
        if (!p.tmp.renameTo(out)) {
            runCatching { p.tmp.copyTo(out, overwrite = true) }
            p.tmp.delete()
        }
        if (out.length() > 0) {
            prefs.setRomSourcePath(out, p.sourcePath)
            generateAutoCoverAsync(out)
            identifyGames()
            if (p.play) play(out)
        }
        bump()
    }


    // ---- the dual-screen launcher ---------------------------------------------

    /** Both screens' launcher state (internal for ui-preview). */
    internal val launcher = LauncherState().apply { onPickView = { pickQuickView(it) } }

    /** With a second screen (and Settings > DUAL-SCREEN LAUNCHER on): the launcher, not the classic view. */
    internal var launcherOn by mutableStateOf(false)

    /** The second screen's window: whichever of the list / media the main screen isn't showing. */
    private val secondScreen by lazy { LauncherSecondScreen(this) { LauncherSecondWindow() } }

    /** The main window's coroutine scope - X's animation needs its frame clock. */
    private var launcherScope: kotlinx.coroutines.CoroutineScope? = null

    /** Turns the launcher on or off by the displays and the setting, showing / hiding the second screen. */
    private fun syncLauncher() {
        // Only from the main display: on the second one the "other" screen would be this same one.
        // Not under an immersive LIBRARY VIEW (CARTRIDGES, CAROUSEL, SPOTLIGHT): they show the game's art themselves, and the
        // launcher's list drew them as the grid (the user's report, 2026-11-29: "the new options don't work").
        val want = prefs.dualScreenLauncher && setup == null && Screens.hasSecond(this) && Screens.isOnMainDisplay(this) &&
            !library.layout.immersive
        val was = launcherOn
        // The second screen only shows the game's media, which is ScreenScraper's: without it (its flag off) the list
        // stays on this one alone, and the second screen is left to the system rather than shown empty.
        val media = ScreenScraperClient.enabled
        launcherOn = want && (!media || secondScreen.show())
        if (!launcherOn || !media) secondScreen.dismiss()
        if (launcherOn && !was) refreshLauncherGames()
    }

    /** The launcher's quick views (its pills and their counts), as [refreshLauncherGames] last split the library. */
    private var launcherViews by mutableStateOf<com.pokedaisy.app.companion.LibraryProjection<File>?>(null)

    /** The launcher's games: the open quick view of the library in its order (favorites first), the last played
     * selected at first. */
    private fun refreshLauncherGames() {
        val views = quickViewsOf(libraryPreferences.ordered(shownRoms(), sort) { it.absolutePath })
        launcherViews = views
        launcher.views = views.shown
        val open = views.open(quickView)
        val fresh = open != launcher.view && launcher.games.isNotEmpty()
        launcher.view = open
        launcher.setGames(views.games(quickView), prefer = prefs.lastRomPath, fresh = fresh)
    }

    /** Every window over the main screen (pass keys to them, not the launcher). */
    private val libraryDialogOpen
        get() = searching || library.dialog != null || suspectKit != null || kitBlockNotice != null || addMenu || renaming != null || deleting != null || resettingCover != null || gameInfo != null || coverPickerFor != null ||
            pendingImport != null || patcher.flow.step != null || randomizer.step != null || texturePack != null || wiiKeysFor != null || encryptedDs != null || cutShortDs != null || encrypted3ds != null || packView != null || saveImports.pending != null || saveImports.importing != null || backupPick != null || updates.release != null || crashAsk ||
            (expandIntro && !crashAsk) || customizeIntroShown || battleStyleIntroShown || ssIntroShown || whatsNewShown || supportShown || seasonalShown ||
            raProxyAskShown || saveToolsFor != null || gbaSlotFor != null

    /** BACK for the library's windows (OptionOverlay & co.): the newest open one closes. */
    private val libraryBack = com.pokedaisy.app.companion.ui.CompanionBack()
    /** B / BACK went to a window: its key up is that window's too (or Android's own BACK would follow). */
    private var backTaken = false

    // Setup's GAME BUTTONS: analog L2 / R2 (Retroid's triggers send no keys) as BUTTON_L2 / R2, like the game takes them.
    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        val capture = setup?.capture
        if (capture != null && event.isFromSource(InputDevice.SOURCE_JOYSTICK) && capture.onTriggers(
                maxOf(event.getAxisValue(MotionEvent.AXIS_LTRIGGER), event.getAxisValue(MotionEvent.AXIS_BRAKE)),
                maxOf(event.getAxisValue(MotionEvent.AXIS_RTRIGGER), event.getAxisValue(MotionEvent.AXIS_GAS), event.getAxisValue(MotionEvent.AXIS_THROTTLE)),
            )
        ) return true
        return super.dispatchGenericMotionEvent(event)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        inKeyDispatch = true
        try { return takeKey(event) } finally { inKeyDispatch = false }
    }

    private fun takeKey(event: KeyEvent): Boolean {
        // A game being got ready ([GameLoadingCover]): no key acts until it starts.
        if (preparing != null) return true
        // Setup's GAME BUTTONS row waiting for a button: every key is its, before the launcher, the windows or the focus.
        if (setup?.capture?.onKey(event) == true) return true
        // Setup: L / R a step back / on.
        setup?.let { s ->
            val left = event.keyCode == KeyEvent.KEYCODE_BUTTON_L1
            if (left || event.keyCode == KeyEvent.KEYCODE_BUTTON_R1) {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 && !s.pickingLanguage && !s.restoreBusy)
                    s.flow.shoulder(if (left) -1 else 1)
                return true
            }
        }
        // R3: the library's items a size up / down (LibrarySizes; the launcher shows the immersive views as its grid).
        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_THUMBR && setup == null && !libraryDialogOpen && !toolsOpen) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                com.pokedaisy.app.companion.LibrarySizes.cycle(if (launcherOn) launcherSizeLayout() else libraryPreferences.layout)
            }
            return true
        }
        if (launcherOn && setup == null && !libraryDialogOpen && launcherKey(event)) return true
        // L / R: the quick views, whatever has the focus.
        if ((event.keyCode == KeyEvent.KEYCODE_BUTTON_L1 || event.keyCode == KeyEvent.KEYCODE_BUTTON_R1) &&
            !launcherOn && setup == null && !libraryDialogOpen && !toolsOpen) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) stepQuickView(if (event.keyCode == KeyEvent.KEYCODE_BUTTON_L1) -1 else 1)
            return true
        }
        // B (or BACK) with a window open closes that window, back to what opened it: the launcher's menu comes back
        // ([MenuReturnWatch]) - it used to drop to the games, or leave the library.
        if (setup == null && (event.keyCode == KeyEvent.KEYCODE_BUTTON_B || event.keyCode == KeyEvent.KEYCODE_BACK)) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                if (event.repeatCount == 0 && libraryDialogOpen) backTaken = libraryBack.back()
                if (backTaken) return true
            } else if (event.action == KeyEvent.ACTION_UP && backTaken) {
                backTaken = false
                return true
            }
        }
        // A window opened by a tap (ADD GAMES, SORT BY): this press lands on its current choice, out of touch mode first.
        val dpad = event.keyCode == KeyEvent.KEYCODE_DPAD_UP || event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN ||
            event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT || event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
        if (dpad && event.action == KeyEvent.ACTION_DOWN && (libraryDialogOpen || setup?.pickingLanguage == true)) {
            com.pokedaisy.app.companion.ui.FocusJump.take()?.let { row ->
                leaveTouchMode(this)
                if (runCatching { row.requestFocus() }.isSuccess) return true
            }
        }
        // The thing last tapped (a card, a tool, a header button): focused, and this press moves on from there.
        if (dpad && event.action == KeyEvent.ACTION_DOWN && setup == null) {
            com.pokedaisy.app.companion.ui.FocusJump.takeFrom()?.let { tapped ->
                leaveTouchMode(this)
                runCatching { tapped.requestFocus() }
            } ?: run {
                // Nothing has the focus (the screen was touched): onto the games. An immersive view's one in front is
                // plain to see, so there this press moves on from it.
                if (!libraryDialogOpen && !launcherOn && !libraryFocus.inside && libraryFocus.gamesAttached) {
                    leaveTouchMode(this)
                    if (libraryFocus.land() && !library.layout.immersive) return true
                }
            }
        }
        return try {
            super.dispatchKeyEvent(event)
        } catch (e: IllegalStateException) {
            // Compose's D-pad search followed a focusProperties route to a FocusRequester whose target isn't on screen
            // (the header's, a list that just left) and threw: the press goes nowhere instead of closing the app
            // (Crashlytics, 1.2.0 to 1.7.1-beta.5: Thor, RP6, RG406V; the attached flags above didn't cover every case).
            if (e.message?.contains("FocusRequester is not initialized") != true) throw e
            android.util.Log.w("pokedaisy", "library: a D-pad press had nowhere to go", e)
            true
        }
    }

    /** The view R3 sizes in the launcher: its list, or its grid (which also shows the immersive views). */
    private fun launcherSizeLayout(): com.pokedaisy.app.companion.LibraryLayout =
        libraryPreferences.layout.let { if (it == com.pokedaisy.app.companion.LibraryLayout.LIST) it else com.pokedaisy.app.companion.LibraryLayout.GRID }

    /** The launcher's controls: the D-pad walks the list (the grid's rows and columns, the quick views' pills),
     * A opens the game, B its options, X swaps the screens, Y opens Settings (L / R the quick view before / after, L2 / R2 a page - LEFT / RIGHT too in the
     * list view - SELECT the sort). True = handled. */
    private fun launcherKey(event: KeyEvent): Boolean {
        val down = event.action == KeyEvent.ACTION_DOWN
        val first = down && event.repeatCount == 0
        val code = event.keyCode
        launcher.menu?.let { menu ->
            when (code) {
                KeyEvent.KEYCODE_DPAD_UP -> if (down) menu.move(-1)
                KeyEvent.KEYCODE_DPAD_DOWN -> if (down) menu.move(1)
                KeyEvent.KEYCODE_DPAD_LEFT -> if (down) menu.moveColumn(-1)
                KeyEvent.KEYCODE_DPAD_RIGHT -> if (down) menu.moveColumn(1)
                KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> if (first) {
                    launcher.menu = null
                    menu.items.getOrNull(menu.cursor)?.onClick?.invoke()
                }
                KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> if (first) launcher.menu = null
                else -> return code in LAUNCHER_KEYS
            }
            return true
        }
        val vertical = launcherRailVertical
        // BACK on TOOLS (or the rail) goes back to the games, not out of the app; its key up is taken too.
        if (code == KeyEvent.KEYCODE_BACK && (toolsOpen || launcher.navCursor >= 0)) {
            if (first) {
                launcher.navCursor = -1
                toolsOpen = false
                backTaken = true
            }
            return true
        }
        // On the GAMES / TOOLS / SETTINGS rail (a bar on a tall screen): along it, A opens the place, RIGHT (UP: the bar)
        // or B back to what's open.
        if (launcher.navCursor >= 0) {
            val last = com.pokedaisy.app.companion.ui.LibrarySection.shown.lastIndex
            val back = if (vertical) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_UP
            when {
                code == (if (vertical) KeyEvent.KEYCODE_DPAD_UP else KeyEvent.KEYCODE_DPAD_LEFT) ->
                    if (down) launcher.navCursor = (launcher.navCursor - 1).coerceAtLeast(0)
                code == (if (vertical) KeyEvent.KEYCODE_DPAD_DOWN else KeyEvent.KEYCODE_DPAD_RIGHT) ->
                    if (down) launcher.navCursor = (launcher.navCursor + 1).coerceAtMost(last)
                code == KeyEvent.KEYCODE_BUTTON_A || code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER ->
                    if (first) launcherPick(com.pokedaisy.app.companion.ui.LibrarySection.shown[launcher.navCursor])
                code == back || code == KeyEvent.KEYCODE_BUTTON_B -> if (first) launcher.navCursor = -1
                code == KeyEvent.KEYCODE_BUTTON_Y -> if (first) openSettings()
                code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT || code == KeyEvent.KEYCODE_DPAD_UP ||
                    code == KeyEvent.KEYCODE_DPAD_DOWN -> Unit
                else -> return code in LAUNCHER_KEYS
            }
            return true
        }
        // LEFT off the left edge (the header's first button, the first quick view, the grid's first column, any list row) onto the rail.
        if (vertical && code == KeyEvent.KEYCODE_DPAD_LEFT && !toolsOpen && (
                launcher.headerCursor == 0 ||
                    (launcher.viewCursor && launcher.views.indexOf(launcher.view) <= 0) ||
                    (launcher.headerCursor < 0 && !launcher.viewCursor && (launcher.columns <= 1 || launcher.selected % launcher.columns == 0))
                )
        ) {
            if (first) launcherToRail()
            return true
        }
        // DOWN off the games' last row onto the bar (a tall screen).
        if (!vertical && code == KeyEvent.KEYCODE_DPAD_DOWN && !toolsOpen && launcher.headerCursor < 0 && !launcher.viewCursor &&
            launcher.selected / launcher.columns.coerceAtLeast(1) >= launcher.games.lastIndex.coerceAtLeast(0) / launcher.columns.coerceAtLeast(1)
        ) {
            if (first) launcherToRail()
            return true
        }
        // TOOLS in the games' place: the D-pad walks its cards (UP off the top row to the header, LEFT off the first column /
        // DOWN off the last row to the rail / bar), A opens the tool, B back to the games.
        if (toolsOpen && launcher.headerCursor < 0) {
            val n = launcherTools.size
            val cols = launcher.toolColumns.coerceAtLeast(1)
            val c = launcher.toolCursor.coerceIn(0, (n - 1).coerceAtLeast(0))
            when (code) {
                KeyEvent.KEYCODE_DPAD_UP -> if (down) { if (c - cols < 0) launcher.headerCursor = 0 else launcher.toolCursor = c - cols }
                KeyEvent.KEYCODE_DPAD_DOWN -> if (down) {
                    if (c + cols <= n - 1) launcher.toolCursor = c + cols else if (!vertical) launcherToRail()
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> if (down) { if (c % cols == 0) { if (vertical) launcherToRail() } else launcher.toolCursor = c - 1 }
                KeyEvent.KEYCODE_DPAD_RIGHT -> if (down && c % cols < cols - 1 && c + 1 < n) launcher.toolCursor = c + 1
                KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BUTTON_START ->
                    if (first) launcherTools.getOrNull(c)?.open?.invoke()
                KeyEvent.KEYCODE_BUTTON_B -> if (first) toolsOpen = false
                KeyEvent.KEYCODE_BUTTON_Y -> if (first) openSettings()
                else -> return code in LAUNCHER_KEYS
            }
            return true
        }
        // On the quick views' row: LEFT / RIGHT open the next view (moveColumn), A / B go back down to the games.
        if (launcher.viewCursor) {
            when (code) {
                KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BUTTON_B -> {
                    if (first) launcher.moveRow(1)
                    return true
                }
            }
        }
        // Up in the header: A presses the button, B goes back down to the list (as DOWN does).
        if (launcher.headerCursor >= 0) {
            when (code) {
                KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    if (first) launcherHeader().getOrNull(launcher.headerCursor)?.onClick?.invoke()
                    return true
                }
                KeyEvent.KEYCODE_BUTTON_B -> {
                    if (first) launcher.headerCursor = -1
                    return true
                }
                // Over TOOLS, DOWN goes back to its cards (there are no quick views there).
                KeyEvent.KEYCODE_DPAD_DOWN -> if (toolsOpen) {
                    if (down) launcher.headerCursor = -1
                    return true
                }
            }
        }
        when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> if (down) launcher.moveRow(-1)
            KeyEvent.KEYCODE_DPAD_DOWN -> if (down) launcher.moveRow(1)
            KeyEvent.KEYCODE_DPAD_LEFT -> if (down) launcher.moveColumn(-1)
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (down) launcher.moveColumn(1)
            // L / R step the quick views, as in the classic library; L2 / R2 go a page.
            KeyEvent.KEYCODE_BUTTON_L1 -> if (first) launcher.stepView(-1)
            KeyEvent.KEYCODE_BUTTON_R1 -> if (first) launcher.stepView(1)
            KeyEvent.KEYCODE_BUTTON_L2 -> if (down) launcher.page(-1)
            KeyEvent.KEYCODE_BUTTON_R2 -> if (down) launcher.page(1)
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BUTTON_START ->
                if (first) launcher.current?.let(::play)
            KeyEvent.KEYCODE_BUTTON_B -> if (first) openLauncherMenu()
            KeyEvent.KEYCODE_BUTTON_X -> if (first) swapLauncher()
            KeyEvent.KEYCODE_BUTTON_Y -> if (first) openSettings()
            KeyEvent.KEYCODE_BUTTON_SELECT -> if (first) pickingSort = true
            else -> return false
        }
        return true
    }

    private fun openLauncherMenu(check: Boolean = true) {
        val rom = launcher.current ?: return
        if (check) checkSaveTools(rom)
        launcher.menu = LauncherMenu(
            romLabel(rom),
            romMenuItems(rom, onRename = { renaming = rom }, onDelete = { deleting = rom }).mapIndexed { i, item ->
                LauncherMenu.Item(item.label, item.icon, item.danger, item.opens, item.pixel) {
                    // B / BACK out of what it opens lands back here, on this entry.
                    if (item.opens) {
                        menuReturn = MenuReturn(rom, i)
                        menuReturnArmed = false
                    }
                    item.onClick()
                }
            },
        )
    }

    /** The launcher's menu to bring back (its game and entry) once what an entry opened has closed. */
    private class MenuReturn(val rom: File, val cursor: Int)
    private var menuReturn: MenuReturn? = null
    /** What it opened has shown (a window over the library, or another screen in front of it). */
    private var menuReturnArmed = false
    /** Between onResume and onPause, as Compose state. */
    private var isResumed by mutableStateOf(false)

    /** Watches for [menuReturn]'s window / screen to close, then opens the menu again where it was - unless the game went
     * (DELETE, HIDE). In the main window's composition: it needs the library's dialogs' state. */
    @Composable
    private fun MenuReturnWatch() {
        LaunchedEffect(Unit) {
            androidx.compose.runtime.snapshotFlow { libraryDialogOpen || !isResumed }.collect { busy ->
                val r = menuReturn ?: return@collect
                if (busy) {
                    menuReturnArmed = true
                    return@collect
                }
                if (!menuReturnArmed) return@collect
                menuReturn = null
                menuReturnArmed = false
                if (launcher.games.none { it.absolutePath == r.rom.absolutePath }) return@collect
                if (launcher.current?.absolutePath != r.rom.absolutePath) launcher.select(r.rom)
                openLauncherMenu()
                launcher.menu?.let { it.cursor = r.cursor.coerceIn(0, it.items.lastIndex) }
            }
        }
    }

    /** X: the list and the media trade screens, animated on both. */
    private fun swapLauncher() {
        if (!ScreenScraperClient.enabled) return
        launcherScope?.launch { launcher.swap { prefs.launcherSwapped = it } }
    }

    /** SETTINGS as the library's third tab: the rail / bar stays, no slide between them (SettingsActivity.EXTRA_TAB). */
    private fun openSettings() = library.selectSection(com.pokedaisy.app.companion.ui.LibrarySection.SETTINGS)

    /** [cloud]: the rail's CLOUD, CLOUD SYNC's pages in the same tab (SettingsActivity.SCREEN_CLOUD). */
    private fun launchSettings(cloud: Boolean = false) {
        settingsTab.launch(
            Intent(this, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_TAB, true)
                .apply { if (cloud) putExtra(SettingsActivity.EXTRA_SCREEN, SettingsActivity.SCREEN_CLOUD) }
                .putExtra(SettingsActivity.EXTRA_TOOLS_NEW, libraryTools().any { it.newBadge != null }),
            androidx.core.app.ActivityOptionsCompat.makeCustomAnimation(this, 0, 0),
        )
    }

    /** The launcher on the activity's (main) screen: the list, or the media after a swap, under the library's windows. */
    @Composable
    private fun LauncherMainWindow() {
        val m = rememberGbaTextMetrics()
        val small = rememberGbaTextMetrics(textScale = 1f)
        val scope = rememberCoroutineScope()
        androidx.compose.runtime.SideEffect { launcherScope = scope }
        MenuReturnWatch()
        Box(Modifier.fillMaxSize().background(OptionColors.imageWell)) {
            Box(Modifier.fillMaxSize().launcherSwapMotion(launcher, onMain = true)) {
                if (launcher.swapped) LauncherMedia(m, small) else LauncherList(m, small, onMain = true)
            }
            LibraryDialogs(m, small)
            GameLoadingCover(m)
        }
    }

    /** The second screen's half (the media, or the list after a swap). */
    @Composable
    internal fun LauncherSecondWindow() {
        val m = rememberGbaTextMetrics()
        val small = rememberGbaTextMetrics(textScale = 1f)
        Box(Modifier.fillMaxSize().background(OptionColors.imageWell)) {
            Box(Modifier.fillMaxSize().launcherSwapMotion(launcher, onMain = false)) {
                if (launcher.swapped) LauncherList(m, small, onMain = false) else LauncherMedia(m, small)
            }
        }
    }

    @Composable
    private fun LauncherMedia(m: GbaTextMetrics, small: GbaTextMetrics) {
        LauncherMediaPane(
            launcher, GameMedia.root(this), ::coverFile, ::launcherFacts, m, small,
            video = launcherVideo,
            glanceFor = launcherGlance,
            onTool = ::openSaveTool,
            manualCover = { prefs.romCoverManual(it.name) },
            noGames = launcherViews?.library.isNullOrEmpty() && searchQuery.isBlank(),
            onPlay = ::play,
        )
    }

    /** The launcher's save card for a game (SaveGlances; ui-preview gives its own). */
    internal var launcherGlance: (File) -> SaveGlance? = { SaveGlances.read(this, prefs, it) }

    /** [tool] opened on [rom]'s save (SaveEditorActivity: that game already picked). */
    private fun openSaveTool(rom: File, tool: SaveTool) {
        val intent = Intent(this, SaveEditorActivity::class.java)
        if (tool != SaveTool.COLLECTION) intent.putExtra(SaveEditorActivity.EXTRA_ROM, rom.absolutePath)
        when (tool) {
            SaveTool.EDITOR -> Unit
            SaveTool.TRADE -> intent.putExtra(SaveEditorActivity.EXTRA_TRADE, true)
            SaveTool.COLLECTION -> intent.putExtra(SaveEditorActivity.EXTRA_COLLECTION, true)
            SaveTool.PAL_PARK -> intent.putExtra(SaveEditorActivity.EXTRA_PAL_PARK, true)
            SaveTool.POKE_TRANSFER -> intent.putExtra(SaveEditorActivity.EXTRA_POKE_TRANSFER, true)
        }
        startActivity(intent)
    }

    /** SAVE TOOLS (a game's menu, when it has a save the tools read): its own list of [SaveTool]s, then the tool. */
    private fun showSaveTools(rom: File, tools: List<SaveTool>) {
        if (launcherOn) {
            // The launcher's keys drive its own menus: SAVE TOOLS is one more of them.
            launcher.menu = LauncherMenu(tr("SAVE TOOLS"), tools.map { tool: SaveTool ->
                LauncherMenu.Item(tr(tool.label), LibraryIcons.Inventory2, false, true, null) { openSaveTool(rom, tool) }
            })
        } else {
            saveToolsFor = rom to tools
        }
    }

    /** GBA SLOT's pick-list: the DS game, and the GBA games it would see. */
    internal var gbaSlotFor by mutableStateOf<Pair<File, List<File>>?>(null)

    /** Its games looked for off the UI thread (every GBA game's header, a cart's hash the first time). */
    private fun showGbaSlot(rom: File) {
        UiWork.run({ GbaSlotGame.games(this, prefs, rom).sortedBy { romLabel(it).lowercase() } }, heavy = true) { result ->
            if (!isFinishing) gbaSlotFor = rom to result.getOrDefault(emptyList())
        }
    }

    /** SAVE TOOLS' pick-list in the classic library (the game, its tools). */
    private var saveToolsFor by mutableStateOf<Pair<File, List<SaveTool>>?>(null)

    /** Plays a game's video in the media screen (null in ui-preview: no player there). */
    internal var launcherVideo: (@Composable (File, Modifier) -> Unit)? = { f, mod -> LauncherVideo(f, mod) }

    private fun launcherFacts(rom: File): LauncherFacts {
        val played = prefs.romLastPlayed(rom.absolutePath).takeIf { it > 0 }?.let {
            java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(it))
        }
        // The card's facts, worked out off the UI thread: finding the save looks in every saves folder, which froze the
        // launcher's media screen on an SD card (Crashlytics, 1.7.0: RomIdentity / SavesLocation ANRs on the Thor).
        val card = factsFor(rom)
        return LauncherFacts(
            label = card.label,
            lastPlayed = played,
            hasSave = card.hasSave,
            signedIn = prefs.screenScraperAccount != null,
            category = card.category,
            randomized = card.randomized,
        )
    }

    /** The launcher's game list, the classic library's look: a header (sort, view, import, refresh, help, settings),
     * the quick views' pills, then the open view's games as rows or tiles - the cursor's the white card with the focus ring - and the
     * button legend bottom right. [onMain]: on the main display (the Thor's top screen, the wide one), where a row
     * has room for the file's path. A tap plays it (the cursor moves onto it first, so BACK finds it there). */
    @Composable
    private fun LauncherList(m: GbaTextMetrics, small: GbaTextMetrics, onMain: Boolean) {
        @Suppress("UNUSED_EXPRESSION") revision
        val games = launcher.games
        val grid = gridView || library.layout.immersive
        val views = launcherViews
        val context = with(androidx.compose.ui.platform.LocalDensity.current) { (m.rowHeight / 2).roundToPx() }
        fun card(rom: File) = LauncherCard(
            cursor = launcher.isCursor(rom),
            onTap = { launcher.select(rom); play(rom) },
            onMenu = { launcher.select(rom); openLauncherMenu() },
        )
        val tools = remember(revision) { libraryTools() }
        val toolsNew = tools.any { it.newBadge != null }
        val section = if (toolsOpen) com.pokedaisy.app.companion.ui.LibrarySection.TOOLS else com.pokedaisy.app.companion.ui.LibrarySection.GAMES
        val railCursor = com.pokedaisy.app.companion.ui.LibrarySection.shown.getOrNull(launcher.navCursor)
        SideEffect { launcherTools = tools }
        // The launcher's keys move its own cursors: none of its pieces take Compose focus (one marker at a time).
        androidx.compose.runtime.CompositionLocalProvider(com.pokedaisy.app.companion.ui.LocalKeyDriven provides true) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            AppBackdrop(logos = true)
            // Android's bar along the bottom: the rail / bar run under it, what they hold and the list's end stay clear.
            val below = com.pokedaisy.app.companion.ui.LocalEdgeInsets.current.calculateBottomPadding()
            // GAMES / TOOLS / SETTINGS as in the classic library: down the left of a wide screen, along the bottom of a tall one.
            val wide = maxWidth >= maxHeight
            SideEffect { launcherRailVertical = wide }
            // The bar's height (a tall screen): the legend floats over it, not on it.
            var barHeight by remember { mutableStateOf(0.dp) }
            val density = androidx.compose.ui.platform.LocalDensity.current
            Row(Modifier.fillMaxSize()) {
            if (wide) com.pokedaisy.app.companion.ui.LibraryNav(
                section, vertical = true, m, small, toolsBadge = toolsNew && !toolsOpen, top = SCREEN_MARGIN, cursor = railCursor,
                edge = PaddingValues(bottom = below),
                onPick = ::launcherPick,
            )
            Column(Modifier.weight(1f).fillMaxHeight()) {
                // A short screen's header has room for its buttons alone (the flower stays), as the classic library's narrow one.
                val shortScreen = com.pokedaisy.app.companion.ui.LocalShortScreen.current
                com.pokedaisy.app.companion.ui.LibraryHeaderBar(if (shortScreen) "" else "POKEDAISY", m) {
                    val buttons = launcherHeader()
                    SideEffect { launcher.headerCount = buttons.size }
                    buttons.forEachIndexed { i, b ->
                        HeaderIcon(b.icon, b.label, m, cursor = launcher.headerCursor == i, onClick = b.onClick)
                    }
                }
                val library = views?.library.orEmpty()
                Spacer(Modifier.height(m.u * (if (shortScreen) 3 else if (library.isNotEmpty() || toolsOpen) 8 else 4)))
                SearchStrip(m)
                if (views != null && library.isNotEmpty() && !toolsOpen) {
                    com.pokedaisy.app.companion.ui.QuickViewPills(
                        views.shown, launcher.view, views.counts, m, small,
                        onPick = { launcher.viewCursor = false; pickQuickView(it) },
                        onReorder = if (com.pokedaisy.app.companion.FlaggedFeatures.modernLook) ({ this@LibraryActivity.library.reorderViews(it) }) else null,
                        contentPadding = PaddingValues(horizontal = SCREEN_MARGIN),
                        cursor = launcher.viewCursor,
                    )
                    Spacer(Modifier.height(m.u * if (shortScreen) 3 else 8))
                }
                // Room at the end for the legend, so the last game can scroll clear of it.
                val padding = PaddingValues(start = SCREEN_MARGIN, end = SCREEN_MARGIN, bottom = SCREEN_MARGIN + m.rowHeight * 1.6f + if (wide) below else 0.dp)
                if (toolsOpen) {
                    com.pokedaisy.app.companion.ui.ToolsPage(
                        tools, m, small, contentPadding = padding, modifier = Modifier.weight(1f),
                        cursor = launcher.toolCursor.takeIf { launcher.navCursor < 0 && launcher.headerCursor < 0 } ?: -1,
                        onColumns = { launcher.toolColumns = it },
                    )
                } else if (games.isEmpty()) {
                    OptionListWindow(m, Modifier.fillMaxWidth().padding(horizontal = SCREEN_MARGIN)) {
                        if (library.isNotEmpty() || searchQuery.isNotBlank() || !com.pokedaisy.app.companion.ui.LooksForGames(m, small)) GbaText(
                            if (library.isNotEmpty()) emptyViewText(launcher.view) else if (searchQuery.isNotBlank()) tr("No games match your search.") else tr(
                                "No ROMs yet. Tap + to add a ROM file (a .gba, .zip or .7z) or your ROMs folders, or drop files into {0}",
                                "Android/data/$packageName/files/roms/",
                            ),
                            OptionColors.label, OptionColors.labelShadow, small, maxLines = Int.MAX_VALUE,
                            modifier = Modifier.padding(m.u * 4),
                        )
                    }
                } else if (grid) {
                    val state = rememberLazyGridState(launcher.scrollIndex, launcher.scrollOffset)
                    KeepScroll({ state.firstVisibleItemIndex }, { state.firstVisibleItemScrollOffset })
                    val spacing = m.u * 4
                    BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                        // GridCells.Adaptive's own count, worked out here so the D-pad knows the rows.
                        // As many across as R3 picked ([LibrarySizes]: 5, 6, 7, 4 on the Thor).
                        val columns = com.pokedaisy.app.companion.LibrarySizes.across(maxWidth - SCREEN_MARGIN * 2, com.pokedaisy.app.companion.LibraryLayout.GRID)
                        SideEffect { launcher.columns = columns }
                        // Another quick view starts at its top (the grid would otherwise keep its first game's place).
                        LaunchedEffect(launcher.view) { if (state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > 0) state.scrollToItem(0) }
                        LaunchedEffect(launcher.selected, games, columns) {
                            val target = launcher.selected
                            val info = state.layoutInfo
                            keepInView(
                                target, info.visibleItemsInfo.map { intArrayOf(it.index, it.offset.y, it.size.height) },
                                info.viewportEndOffset - info.afterContentPadding, context,
                                { state.animateScrollBy(it) }, { state.scrollToItem(it) },
                            )
                        }
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(columns),
                            state = state,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = padding,
                            horizontalArrangement = Arrangement.spacedBy(spacing),
                            verticalArrangement = Arrangement.spacedBy(spacing),
                        ) {
                            gridItemsIndexed(games, key = { _, rom -> rom.absolutePath }) { _, rom ->
                                RomTile(rom, m, small, onRename = { renaming = rom }, onDelete = { deleting = rom }, launcherCard = card(rom))
                            }
                        }
                    }
                } else {
                    val state = androidx.compose.foundation.lazy.rememberLazyListState(launcher.scrollIndex, launcher.scrollOffset)
                    KeepScroll({ state.firstVisibleItemIndex }, { state.firstVisibleItemScrollOffset })
                    SideEffect { launcher.columns = 1 }
                    LaunchedEffect(launcher.view) { if (state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > 0) state.scrollToItem(0) }
                    LaunchedEffect(launcher.selected, games) {
                        val target = launcher.selected
                        val info = state.layoutInfo
                        keepInView(
                            target, info.visibleItemsInfo.map { intArrayOf(it.index, it.offset, it.size) },
                            info.viewportEndOffset - info.afterContentPadding, context,
                            { state.animateScrollBy(it) }, { state.scrollToItem(it) },
                        )
                    }
                    LazyColumn(
                        state = state,
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentPadding = padding,
                        // Each game its own card, in both views (the user's call, 2026-11-29: RETRO's one window of rows went).
                        verticalArrangement = Arrangement.spacedBy(m.u * if (shortScreen) 3 else 4),
                    ) {
                        itemsIndexed(games, key = { _, rom -> rom.absolutePath }) { _, rom ->
                            com.pokedaisy.app.companion.ui.LibraryRowScale(com.pokedaisy.app.companion.LibrarySizes.step(com.pokedaisy.app.companion.LibraryLayout.LIST)) {
                                val (rm, rs) = com.pokedaisy.app.companion.ui.libraryRowMetrics(m, small)
                                RomRow(rom, rm, rs, onRename = { renaming = rom }, onDelete = { deleting = rom }, launcherCard = card(rom), showPath = onMain)
                            }
                        }
                    }
                }
                if (!wide) com.pokedaisy.app.companion.ui.LibraryNav(
                    section, vertical = false, m, small, toolsBadge = toolsNew && !toolsOpen, cursor = railCursor,
                    edge = PaddingValues(bottom = below),
                    modifier = Modifier.onSizeChanged { barHeight = with(density) { it.height.toDp() } },
                    onPick = ::launcherPick,
                )
            }
            }
            ButtonLegend(
                if (toolsOpen) listOf(
                    LegendEntry("A", tr("OPEN")) { launcherTools.getOrNull(launcher.toolCursor)?.open?.invoke() },
                    LegendEntry("B", tr("BACK")) { toolsOpen = false },
                    LegendEntry("Y", tr("SETTINGS")) { openSettings() },
                ) else listOfNotNull(
                    LegendEntry("A", tr("OPEN")) { launcher.current?.let(::play) },
                    LegendEntry("B", tr("OPTIONS")) { openLauncherMenu() },
                    // SWAP comes with the second screen's media page (ScreenScraper).
                    LegendEntry("X", tr("SWAP")) { swapLauncher() }.takeIf { ScreenScraperClient.enabled },
                    LegendEntry("Y", tr("SETTINGS")) { openSettings() },
                    // R3: the games' size ([LibrarySizes]), where the shown view has sizes.
                    launcherSizeLayout().takeIf { com.pokedaisy.app.companion.LibrarySizes.cycleOf(it).isNotEmpty() }?.let { layout ->
                        LegendEntry("R3", tr("SIZE")) { com.pokedaisy.app.companion.LibrarySizes.cycle(layout) }
                    },
                ),
                small,
                Modifier.align(Alignment.BottomEnd).padding(start = SCREEN_MARGIN, end = SCREEN_MARGIN, bottom = SCREEN_MARGIN + if (wide) below else barHeight),
            )
            launcher.menu?.let { menu -> LauncherMenuOverlay(menu, m) { launcher.menu = null } }
        }
        }
    }

    /** The list's scroll, kept for when it moves to the other screen (or the view changes) - read as it goes away,
     * never while composing: that made the whole list recompose on every scrolled frame (the grid stuttered). */
    @Composable
    private fun KeepScroll(index: () -> Int, offset: () -> Int) {
        androidx.compose.runtime.DisposableEffect(Unit) {
            onDispose {
                launcher.scrollIndex = index()
                launcher.scrollOffset = offset()
            }
        }
    }

    /**
     * Scrolls lazy item [target] fully into view with some of its neighbours: [items] are the visible ones as
     * (index, offset, size) along the scroll, [viewEnd] where the legend's room starts, [context] the most of what's
     * around it to show too (px). Off screen, it jumps there.
     */
    private suspend fun keepInView(
        target: Int, items: List<IntArray>, viewEnd: Int, context: Int,
        scrollBy: suspend (Float) -> Unit, scrollTo: suspend (Int) -> Unit,
    ) {
        val item = items.firstOrNull { it[0] == target }
        if (item == null) {
            scrollTo(target)
            return
        }
        val top = item[1]
        val bottom = top + item[2]
        // A little of what's past it (half a row at most: a grid's tall tiles scrolled the strip away); the strip at the
        // top goes all the way up, its title with it.
        val margin = if (target == 0) 0 else minOf(item[2] / 2, context)
        when {
            top < margin -> scrollBy((top - margin).toFloat())
            bottom > viewEnd - margin -> scrollBy((bottom - viewEnd + margin).toFloat())
        }
    }

    // ---- ScreenScraper ----------------------------------------------------------

    /** The update's one-time "set up ScreenScraper?" window: wanted (set in onCreate), then shown once nothing else is up. */
    internal var ssIntro by mutableStateOf(false)
    private val ssIntroShown get() = ssIntro && !customizeIntroShown && setup == null && !crashAsk && updates.release == null && !expandIntro && !battleStyleIntro && !whatsNewShown && !supportShown && !seasonalShown
    /** WHAT'S NEW is up: after any update offer, never over setup. */
    private val whatsNewShown get() = whatsNew != null && setup == null && updates.release == null && !customizeIntroShown

    /** CUSTOMIZE's one-time ask ([com.pokedaisy.app.companion.ui.CustomizeIntro]): wanted (set in onCreate), shown first once setup
     * and any update offer are done; every other window waits for it. */
    internal var customizeIntro by mutableStateOf(false)
    private val customizeIntroShown get() = customizeIntro && setup == null && updates.release == null
    /** The support window is up: after any update offer and WHAT'S NEW, never over setup. */
    private val supportShown get() = supportAsk && setup == null && updates.release == null && !whatsNewShown && !customizeIntroShown

    /** BATTLE STYLE's one-time pick ([com.pokedaisy.app.companion.ui.BattleStyleIntro]): wanted (set in onCreate), shown once nothing else is up. */
    internal var battleStyleIntro by mutableStateOf(false)
    private val battleStyleIntroShown get() = battleStyleIntro && !customizeIntroShown && setup == null && !crashAsk && updates.release == null && !expandIntro && !whatsNewShown && !supportShown && !seasonalShown

    /** RAOfflineProxy's one-time "use it?" ([com.pokedaisy.app.achievements.RaOfflineProxy.shouldAsk], asked off the UI thread on
     * resume): its proxy runs and the player hasn't chosen. Internal for ui-preview. */
    internal var raProxyAsk by mutableStateOf(false)
    private val raProxyAskShown get() = raProxyAsk && !customizeIntroShown && setup == null && !crashAsk && updates.release == null && !expandIntro &&
        !battleStyleIntro && !ssIntro && !whatsNewShown && !supportShown && !seasonalShown

    /** A limited-time theme to announce ([com.pokedaisy.app.companion.ui.theme.seasonalThemeToAnnounce]; internal for ui-preview). */
    internal var seasonalTheme by mutableStateOf<com.pokedaisy.app.companion.ui.theme.ThemeSpec?>(null)
    /** Its popup is up: after any update offer, WHAT'S NEW and the support window, never over setup or the crash question. */
    private val seasonalShown get() = seasonalTheme != null && !customizeIntroShown && setup == null && updates.release == null && !whatsNewShown && !supportShown && !crashAsk

    /** The popup's sign-in (internal for ui-preview). */
    internal val ssLogin by lazy { ScreenScraperLogin.of(prefs) }

    /** The library's media pass after a ScreenScraper sign-in (the popup shows its progress). */
    internal val mediaSync = CoverSync.shared

    private fun startMediaSync(sync: CoverSync = mediaSync) {
        sync.start(this, prefs, replace = false) {
            launcher.mediaChanged()
            bump()
        }
    }

    private fun openUrl(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    // ---- first-time setup ---------------------------------------------------

    private fun startSetup() {
        setup?.let { it.flow.close(); it.capture.cancel() }
        setup = SetupState(entered = ::enterStep, exited = { state, reason ->
            if (setup === state) {
                finishSetup()
                // As the library's tab, its rail beside it, as it was.
                if (reason == com.pokedaisy.app.companion.SetupFlow.Exit.BACK && state.fromSettings) openSettings()
            }
        }).apply {
            hasAccess = StorageAccess.hasAllFilesAccess(this@LibraryActivity)
            romsFolders = prefs.romsFolders
            if (romsFolders.isNotEmpty()) found = RomFolder.found(this@LibraryActivity, prefs).map(::romLabel)
            savesDir = prefs.savesDirOverride
            apiKey = prefs.steamGridDbApiKey.orEmpty()
            raKey = prefs.raWebApiKey.orEmpty()
            keySaved = prefs.steamGridDbApiKey != null || prefs.raWebApiKey != null
            ssLogin = ScreenScraperLogin.of(prefs)
            readToMe = prefs.readAloud != com.pokedaisy.app.companion.ReadAloudMode.OFF
            // Android's own high contrast text; a version that won't say counts as off.
            wantsContrast = runCatching { android.provider.Settings.Secure.getInt(contentResolver, "high_text_contrast_enabled", 0) == 1 }.getOrDefault(false)
        }
        secondScreen.dismiss()
        launcherOn = false
    }

    @Composable
    private fun SetupHost(s: SetupState) {
        val (m, small) = com.pokedaisy.app.companion.ui.rememberSetupMetrics()
        val page = s.flow.visit
        BackHandler { if (s.pickingLanguage) s.pickingLanguage = false else s.flow.back(page) }
        var language by androidx.compose.runtime.remember { mutableStateOf(prefs.appLanguage) }
        androidx.compose.runtime.CompositionLocalProvider(com.pokedaisy.app.companion.ui.LocalOverlayStack provides libraryOverlays) { SetupScreen(
            s, m, small,
            onChooseRoms = { chooseFolder(s, SetupState.Step.ROMS) },
            onRemoveRoms = { path -> unlinkRomsFolder(path) },
            onChooseSaves = { chooseFolder(s, SetupState.Step.SAVES) },
            onUseSaves = { path -> useSavesFolder(path) },
            onOpenPage = { url -> runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } },
            onSaveKey = {
                prefs.steamGridDbApiKey = s.apiKey
                prefs.raWebApiKey = s.raKey
                s.keySaved = prefs.steamGridDbApiKey != null || prefs.raWebApiKey != null
                if (s.keySaved) s.covers.start(this, prefs, replace = false)
            },
            onBack = { s.flow.back(page) },
            onScreenScraperSignIn = { s.ssLogin.signIn(prefs, { r -> runOnUiThread { r() } }) { startMediaSync(s.covers) } },
            onScreenScraperSignOut = { s.ssLogin.signOut(prefs) },
            onReadToMe = { on ->
                prefs.readAloud = if (on) com.pokedaisy.app.companion.ReadAloudMode.ALWAYS else com.pokedaisy.app.companion.ReadAloudMode.OFF
                s.readToMe = on
            },
            onCustomize = { startActivity(Intent(this, CustomizeActivity::class.java)) },
            buttonRequest = { btn ->
                val dir = controlsDir
                KeyCapture.Request(
                    btn.title, chord = false,
                    onDone = { keys -> GbaControls.setBinding(dir, btn, keys.first()); readButtons(s) },
                    onClear = if (btn.canClear) ({ GbaControls.clearBinding(dir, btn); readButtons(s) }) else null,
                )
            },
            onNext = { s.flow.next(page) },
            onImportSettings = { pickSettingsFile.launch(arrayOf(SettingsFile.MIME, "text/plain", "application/octet-stream")) },
            language = language,
            onLanguage = { code ->
                language = code
                prefs.appLanguage = code
                com.pokedaisy.app.companion.i18n.L10n.apply(code, null)
            },
        ) }
    }

    private fun enterStep(s: SetupState, step: SetupState.Step) {
        if (setup !== s) return
        s.capture.cancel()
        if (step == SetupState.Step.BUTTONS) readButtons(s)
        if (step == SetupState.Step.SAVES) {
            val page = s.flow.visit
            Thread({
                val found = runCatching { SavesLocation.suggestions(prefs) }.getOrDefault(emptyList())
                runOnUiThread {
                    if (setup === s && s.flow.active && s.flow.visit === page) s.suggestions = found
                }
            }, "pokedaisy-saves-suggest").apply { isDaemon = true; start() }
        }
    }

    /** The GAME BUTTONS step's list: A, B, L, R, START, SELECT (+ the second START / SELECT, turbo) as bound now. */
    private fun readButtons(s: SetupState) {
        s.buttons = GbaControls.rawBindings(controlsDir)
    }

    private fun finishSetup() {
        setup?.capture?.cancel()
        prefs.setupDone = true
        // Setup had its own GAME MEDIA step: no ScreenScraper popup after it (none while ScreenScraper is off).
        if (ScreenScraperClient.enabled) prefs.screenScraperAsked = true
        ssIntro = false
        setup = null
        bump()
        syncLauncher()
    }

    /** Folders are opened by raw path, so All files access comes first: Android's page
     * opens, and onResume carries on with the pick once the player comes back. */
    private fun chooseFolder(s: SetupState, step: SetupState.Step) {
        if (!StorageAccess.hasAllFilesAccess(this)) {
            s.awaitingAccess = step
            StorageAccess.requestAllFilesAccess(this)
            return
        }
        if (step == SetupState.Step.ROMS) pickRomsFolder.launch(null) else pickSavesFolder.launch(null)
    }

    /** The picker's folder as a real path (persisting its grant), or null with a toast. */
    private fun pickedFolder(uri: Uri?): String? {
        if (uri == null) return null
        val path = StorageAccess.treePath(uri)
        if (path == null) {
            AppToast.show(this, tr("Only folders on this device's own storage are supported"), long = true)
            return null
        }
        runCatching {
            contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        return path
    }

    /**
     * SAVE FOLDER: [rom]'s save lives in [path] from now on (null: the saves folders' search again). A
     * folder without a save for it gets a copy of the current one - copied, never moved, so the
     * old file stays where it was.
     */
    private fun setGameSaveFolder(rom: File, path: String?) {
        if (!SaveFileEdits.recover(this)) {
            AppToast.show(this, ClosedSaveEdits.recoveryError(), long = true)
            return
        }
        // A 3DS game's save stays in Azahar's folder: the new folder gets the copy the player can reach (N3dsSaves.copyFor).
        n3dsTitleId(rom)?.let { id ->
            prefs.setRomSaveDir(rom, path)
            val copy = com.pokedaisy.app.n3ds.N3dsSaves.copyFor(this, rom)
            if (copy != null && !copy.exists() && File(com.pokedaisy.app.n3ds.N3dsSaves.saveFolder(this, id), "main").isFile) {
                if (com.pokedaisy.app.n3ds.N3dsSaves.exportTo(com.pokedaisy.app.n3ds.N3dsSaves.root(this), id, copy))
                    AppToast.show(this, tr("Save copied to {0}", copy.parent ?: ""), long = true)
                else AppToast.show(this, tr("Can't write the save to {0}", copy.parent ?: ""), long = true)
            }
            revision++
            return
        }
        val before = SavesLocation.saveFor(this, prefs, rom)
        prefs.setRomSaveDir(rom, path)
        val after = SavesLocation.saveFor(this, prefs, rom)
        if (before.isFile && !after.exists() && before.absolutePath != after.absolutePath) {
            runCatching { before.copyTo(after) }
                .onSuccess { AppToast.show(this, tr("Save copied to {0}", after.parent ?: ""), long = true) }
                .onFailure { AppToast.show(this, tr("Can't write the save to {0}", after.parent ?: ""), long = true) }
        }
        revision++
    }

    /** A picked ROMs folder joins the linked ones (setup's ROMS step, the +'s ADD A ROMS FOLDER) and is scanned. */
    private fun linkRomsFolder(path: String) {
        val folders = prefs.romsFolders
        val s = setup
        RomFolder.coveredBy(folders, path)?.let { already ->
            AppToast.show(this, if (already == File(path).absolutePath) tr("That folder is already linked") else tr("Already linked through {0}", already), long = true)
            return
        }
        prefs.romsFolders = RomFolder.withFolder(folders, path)
        linkingFolder = true
        s?.romsFolders = prefs.romsFolders
        s?.found = null
        // The +: say what it found once the scan is done.
        if (s == null) {
            reportScan = true
            showRefreshToast(tr("Looking for games…"))
        }
        rescanRomsFolder(s)
    }

    /** Setup's REMOVE on a linked folder: its games leave the library, the files stay where they are. */
    private fun unlinkRomsFolder(path: String) {
        prefs.romsFolders = prefs.romsFolders - path
        RomFolder.forgetLater(this, path)
        setup?.let { s ->
            s.romsFolders = prefs.romsFolders
            s.found = RomFolder.found(this, prefs).map(::romLabel)
        }
        bump()
    }

    private fun useSavesFolder(path: String?) {
        prefs.savesDirOverride = path
        setup?.savesDir = path
        bump()
    }

    private var scanningFolder = false
    /** A scan was asked for while one ran: run it once that one is done. */
    private var rescanAgain = false
    /** That next scan is one nobody asked for. */
    private var rescanAgainQuiet = false
    /** The Refresh button is waiting on a scan to say what it found. */
    private var reportScan = false

    /** The header's Refresh: rescans the linked folders and catches up on covers,
     * with a toast now ("Refreshing…") and one when the scan is done saying what
     * the library has. */
    private fun refreshLibrary() {
        bump()
        libraryFocus.toGames()
        backfillCovers()
        if (prefs.romsFolders.isEmpty()) {
            showRefreshToast(tr("Library refreshed: {0}", gamesLabel(listRoms().size)))
            return
        }
        reportScan = true
        showRefreshToast(tr("Refreshing library…"))
        rescanRomsFolder()
    }

    /** The result replaces "Refreshing…" (AppToast shows one message at a time). */
    private fun showRefreshToast(text: String) = AppToast.show(this, text)

    private fun gamesLabel(n: Int) = if (n == 1) tr("1 game") else tr("{0} games", n)

    private fun refreshResult(r: RomFolder.ScanResult): String {
        if (r.unreadable.size == prefs.romsFolders.size) return tr("Couldn't read your ROMs folder - check All files access in SETTINGS > FOLDERS")
        val parts = mutableListOf(gamesLabel(listRoms().size))
        if (r.added.isNotEmpty()) parts += tr("{0} new", r.added.size)
        val skipped = r.files - r.supported
        if (skipped > 0) parts += tr("{0} not supported", skipped)
        if (r.unreadable.isNotEmpty()) parts += tr("{0} folder(s) couldn't be read", r.unreadable.size)
        return tr("Library refreshed: {0}", parts.joinToString(", "))
    }

    /** Looks for new or changed ROMs in the linked folders, off the UI thread; [s]
     * shows the progress (setup's ROMS step). New games get their covers. */
    /**
     * A best-effort match kept, declined or forgotten from INFO ([change]), then the library read again. Off the UI thread:
     * the store's change drops the cached verdicts ([RomFolder.forgetUnsupported]), which waits for a running scan that
     * holds the folder's lock while it hashes ROMs (Crashlytics, 1.7.0: PICK A GAME on a 32 MB hack froze the library).
     */
    private fun bestEffortChange(change: () -> Unit) {
        Thread({
            runCatching(change)
            runOnUiThread { rescanRomsFolder() }
        }, "pokedaisy-best-effort").apply { isDaemon = true; start() }
    }

    /** The library came up: the linked folders again for new games, with nothing on screen about it. LOOK FOR NEW GAMES off:
     * only when the list it has can't stand ([RomFolder.owesScan]). */
    private fun lookForNewGames() {
        if (prefs.findNewGames || prefs.romsFolders.isEmpty()) return rescanRomsFolder(quiet = true)
        Thread({
            if (RomFolder.owesScan(this, prefs)) runOnUiThread { rescanRomsFolder(quiet = true) }
            else {
                RomFolder.checkImported(this)
                runOnUiThread { bump() }
            }
        }, "pokedaisy-rom-check").apply { isDaemon = true; start() }
    }

    /** [quiet]: nobody asked, so no progress window for the scan, the names or the covers of what it finds. */
    private fun rescanRomsFolder(s: SetupState? = null, quiet: Boolean = false) {
        // Setup's own scan always runs (RomFolder.scan queues it behind a running one).
        // Another during a scan (a folder just linked, a Refresh) runs once that one is done: the running one read the
        // folders as it started, so a folder linked meanwhile went unscanned (Discord, 1.7.0: 0 games found on linking).
        if (scanningFolder && s == null) {
            rescanAgainQuiet = quiet && (rescanAgainQuiet || !rescanAgain)
            rescanAgain = true
            return
        }
        if (prefs.romsFolders.isEmpty()) {
            // Nothing linked: just the imported ROMs' NOT SUPPORTED verdicts.
            Thread({
                RomFolder.checkImported(this)
                runOnUiThread { bump() }
            }, "pokedaisy-rom-check").apply { isDaemon = true; start() }
            return
        }
        scanningFolder = true
        s?.scanning = true
        s?.checked = 0
        s?.toCheck = 0
        // Its progress, outside setup (which draws its own; [quiet]: only on an empty library's page): at once over an empty library, else once there's a file to read.
        var task: BackgroundTasks.Task? = null   // main thread only
        fun showScan() {
            if (s == null && task == null) task = BackgroundTasks.start(BackgroundTasks.GAMES, tr("LOOKING FOR GAMES…"), quiet)
        }
        if (s == null && listRoms().isEmpty()) showScan()
        Thread({
            var toldAt = 0L
            var fileToldAt = 0L
            // The library lists what a long scan has checked as it goes, and the scan ends (setup's LOOKING FOR GAMES too)
            // before the new DS carts are hashed for their names (up to 512 MB each, on an SD card minutes): it waited for
            // both, so 3DS games, checked by their header in a moment, showed up that much later (Discord, 1.7.0: "the app
            // was still refreshing", setup stuck for 10 minutes on a Thor Max after linking DS and 3DS folders).
            val result = RomFolder.scan(this, prefs, onSaved = { runOnUiThread { bump() } }, onNew = { runOnUiThread { showScan() } }, onFile = { checked, total, f ->
                val now = System.nanoTime()
                if (checked == 0 || now - fileToldAt > PROGRESS_NANOS) {
                    fileToldAt = now
                    if (s != null) runOnUiThread { s.checked = checked; s.toCheck = total } else runOnUiThread { task?.progress(checked, total, romLabel(f)) }
                }
            }) { checked, total ->
                val now = System.nanoTime()
                if (s != null) runOnUiThread { s.checked = checked; s.toCheck = total }
                else if (checked == total || now - toldAt > PROGRESS_NANOS) { toldAt = now; runOnUiThread { task?.progress(checked, total) } }
            }
            RomFolder.checkImported(this)
            // The linked folders' ROMs are dated now (as the library being set up, not NEW), then named.
            val roms = listRoms()
            if (result.readable) linkingFolder = false
            val found = RomFolder.found(this, prefs).map(::romLabel)
            runOnUiThread {
                scanningFolder = false
                s?.scanning = false
                s?.found = found
                // Shown on while the games are named ([nameGames]), which takes the window over.
                task?.let { BackgroundTasks.finish(it, gamesLabel(listRoms().size)) }
                if (rescanAgain) {
                    val q = rescanAgainQuiet
                    rescanAgain = false
                    rescanAgainQuiet = false
                    rescanRomsFolder(quiet = q)
                    bump()
                    return@runOnUiThread
                }
                if (reportScan) {
                    reportScan = false
                    showRefreshToast(refreshResult(result))
                }
                bump()
            }
            val named = nameGames(roms, quiet)
            val foundNamed = if (named && s != null) RomFolder.found(this, prefs).map(::romLabel) else null
            runOnUiThread {
                if (foundNamed != null && s?.found != null) s.found = foundNamed
                if (named) bump()
                // Covers look games up by their names.
                if (result.added.isNotEmpty()) backfillCovers(quiet)
            }
        }, "pokedaisy-rom-scan").apply { isDaemon = true; start() }
    }

    private fun romLabel(rom: File) = GameTitles.label(this, prefs, rom)

    /** Names the library's games ([GameTitles]: hashes new ROMs) off the UI thread,
     * redrawing once any name changed. The folder scan does the same for what it finds. */
    private fun identifyGames() {
        Thread({
            val roms = listRoms() + RomFolder.hiddenRoms(this, prefs)
            if (nameGames(roms, quiet = true)) runOnUiThread { bump() }
        }, "pokedaisy-game-titles").apply { isDaemon = true; start() }
    }

    /** [GameTitles.identify], its progress in the floating window (new DS carts are read whole: minutes on a slow card). Blocking. */
    private fun nameGames(roms: List<File>, quiet: Boolean): Boolean {
        var task: BackgroundTasks.Task? = null
        val named = GameTitles.identify(this, roms) { done, total, rom ->
            // Setup is up: it never waits for this, nor shows it.
            if (setup != null) return@identify
            val t = task ?: BackgroundTasks.Task(BackgroundTasks.GAMES, tr("NAMING YOUR GAMES…"), quiet).also { t -> task = t; runOnUiThread { BackgroundTasks.show(t) } }
            val label = romLabel(rom)
            runOnUiThread { t.progress(done, total, label) }
        }
        task?.let { t -> runOnUiThread { BackgroundTasks.finish(t, gamesLabel(listRoms().size)) } }
        return named
    }

    companion object {
        /** The options popup's subtle 1u frame. */
        const val EXTRA_ROM = "rom"
        /** Who opened the game, for crash reports ([CrashReports.gameStarted]): the library, or the app that sent it. */
        const val EXTRA_LAUNCHED_FROM = "launchedFrom"
        /** EXPORT SAVE's save file across a recreation while its picker is up. */
        private const val STATE_EXPORT_SAVE = "exportSaveTarget"
        /** Keys the launcher's menu swallows (the launcher's own), so they don't act behind it. */
        private val LAUNCHER_KEYS = setOf(
            KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1,
            KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_SELECT,
        )
        private const val MAX_COVER_WIDTH = 480
        /** New covers show in the library at most this often while they're fetched. */
        private const val COVERS_SHOWN_NANOS = 2_000_000_000L
        /** A scan's count moves at most this often: a file known from before takes no time at all. */
        private const val PROGRESS_NANOS = 60_000_000L
        /** Decoded covers kept ([coverBitmaps]): ~36 at the largest (480 px square). */
        private const val COVER_CACHE_BYTES = 32 * 1024 * 1024
    }
}
