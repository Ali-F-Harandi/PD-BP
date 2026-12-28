@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.pokedaisy.app.ios

import com.pokedaisy.app.romFileStem
import com.pokedaisy.app.companion.ui.LibraryIcons
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.ComposeUIViewController
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import com.pokedaisy.app.companion.SaveImportFlow
import com.pokedaisy.app.companion.data.RomIdentityReader
import com.pokedaisy.app.companion.SharedStatesBrowser
import com.pokedaisy.app.companion.coop.CoopRelay
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.CoopSettingsPages
import com.pokedaisy.app.GameInfo
import com.pokedaisy.app.GameInfoDialog
import com.pokedaisy.app.GameInfoDetails
import com.pokedaisy.app.GameSaves
import com.pokedaisy.app.RomPatchFiles
import com.pokedaisy.app.SettingsBackup
import com.pokedaisy.app.SettingsFileStore
import com.pokedaisy.app.SharedCoverArtSync
import com.pokedaisy.app.SharedSteamGridDbClient
import kotlinx.cinterop.toKString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.pokedaisy.app.companion.gameButtonRequest
import com.pokedaisy.app.companion.SetupFlow
import com.pokedaisy.app.companion.LibraryPreferences
import com.pokedaisy.app.companion.NewFeatures
import com.pokedaisy.app.companion.data.*
import com.pokedaisy.app.companion.data.save.BoxSlot
import com.pokedaisy.app.companion.data.save.MonRef
import com.pokedaisy.app.companion.i18n.L10n
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.*
import com.pokedaisy.app.companion.ui.theme.AppTheme
import com.pokedaisy.app.game.RomPicker
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import platform.Foundation.NSCalendar
import platform.Foundation.NSCalendarUnitDay
import platform.Foundation.NSCalendarUnitMonth
import platform.Foundation.NSCalendarUnitYear
import platform.Foundation.NSDate
import platform.Foundation.NSNumber
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUserDefaults
import platform.Foundation.NSBundle
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import platform.UIKit.UIViewController

internal fun iosRomTitle(path: String) = romFileStem(path.substringAfterLast('/'))

internal fun iosRomCategory(path: String): RomCategory = when (path.substringAfterLast('.').lowercase()) {
    "gb" -> RomCategory.GB
    "gbc" -> RomCategory.GBC
    "nds" -> RomCategory.NDS
    else -> RomCategory.GBA
}

/** Files, persistence and launching for shared library/setup/settings presenters. There is no second native screen. */
internal class IosLibraryHost(
    private val touch: IosTouchControls,
    private val play: (String) -> Unit,
    failed: String?,
) {
    private val defaults = NSUserDefaults.standardUserDefaults
    private val prefs = LibraryPreferences({ defaults.stringForKey("library_preferences") },
        { defaults.setObject(it, "library_preferences") })
    private val appVersion: String =
        NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String ?: ""
    private val coversDir: Path get() = appFilesDir() / "covers"
    private val coverBitmaps = LockedLru<String, ImageBitmap>(64)

    private var paths by mutableStateOf(PokeDaisyHost.games())
    private var savedGames by mutableStateOf<Set<String>>(emptySet())
    private var saveMenuGames by mutableStateOf<Set<String>>(emptySet())
    /** The DS games whose menu has GBA SLOT; its pick-list (the DS game, the GBA games it would see). */
    private var gbaSlotGames by mutableStateOf<Set<String>>(emptySet())
    private var gbaSlotFor by mutableStateOf<Pair<String, List<String>>?>(null)
    private data class RomStamp(val path: String, val size: Long, val mtime: Long)
    /** A kit whose game didn't get going last time ([IosGameKits.takeSuspect]): asked whether to turn it off. */
    private var suspectKit by mutableStateOf<String?>(null)
    private var supportCache: Map<RomStamp, LibrarySupport> = emptyMap()
    private var supportByPath by mutableStateOf<Map<String, LibrarySupport>>(emptyMap())
    private var saveRefresh by mutableIntStateOf(0)
    private var coverRevision by mutableIntStateOf(0)
    private var hiddenRevision by mutableIntStateOf(0)
    private var launchingLabel by mutableStateOf<String?>(null)

    private val library = com.pokedaisy.app.companion.LibraryCoordinator({ prefs })
    private val intros = LibraryIntroState(iosPreferences)
    private val updates = IosUpdates(appVersion)
    private val betaUpdates get() = iosPreferences.betaUpdates(runningBeta = '-' in appVersion)
    private var updateRevision by mutableStateOf(0)
    private val libraryOverlays = OverlayStack()
    private var setup by mutableStateOf<SetupFlow<Int>?>(
        if (!iosPreferences.setupDone && paths.isEmpty()) newSetup() else null)
    private enum class AddChoice(val label: String) { ROM("ADD A ROM FILE"), PATCH("PATCH A ROM"), KIT("ADD A GAME KIT") }
    private var choosingAdd by mutableStateOf(false)
    private var choosingSaveGame by mutableStateOf(false)
    /** EXPORT SAVE's pick-list: the games with a save when the tool opened (null = closed). */
    private var exportChoices by mutableStateOf<List<String>?>(null)
    private var exportingSave by mutableStateOf(false)
    private var restorePath by mutableStateOf<String?>(null)

    private data class LinkRequest(val initial: String? = null)
    private var link by mutableStateOf<LinkRequest?>(null)
    private var choosingEditSave by mutableStateOf(false)
    private var collection by mutableStateOf<CollectionState?>(null)
    private var collectionPick: MonRef? = null
    private var collectionExpected: IosMonIdentity? = null
    private var tradeRequest by mutableStateOf<IosTradeRequest?>(null)
    private var palParkRequest by mutableStateOf<IosPalParkRequest?>(null)
    private var pokeTransferRequest by mutableStateOf<IosPokeTransferRequest?>(null)
    /** THE VAULT, opened on the Pokémon at [at] when it's there. */
    private class VaultRequest(val at: BoxSlot? = null)
    private var vaultRequest by mutableStateOf<VaultRequest?>(null)
    /** LOOK AT A SAVE. */
    private var viewingSave by mutableStateOf(false)
    private var editingSave by mutableStateOf<String?>(null)
    private var infoPath by mutableStateOf<String?>(null)
    private var renaming by mutableStateOf<String?>(null)
    private var deleting by mutableStateOf<String?>(null)
    private var coverPickerFor by mutableStateOf<String?>(null)
    private var coverSaving by mutableStateOf(false)
    private var coverError by mutableStateOf<String?>(null)
    private var notice by mutableStateOf<Pair<String, String>?>(failed?.let { tr("ERROR") to it.substringAfterLast('/') }
        ?: IosGbaSlotGame.takeNotice()?.let { tr("GBA SLOT") to it })

    private enum class SettingsSubPage {
        RA, COOP, COVER_ART, HIDDEN, STATES, STATES_GAME, SETTINGS_FILE, CHEATS, GAME_KITS, MY_LOOK, THEME_EDIT,
    }
    private var settingsSubPage by mutableStateOf<SettingsSubPage?>(null)
    private val myLook = MyLookState()
    private val lookPicker by lazy { IosLookPicker({ host }, myLook) }
    private var customizeWizard by mutableStateOf<CustomizeWizard?>(null)
    private val customizeBack = CompanionBack()
    private val customizeOverlays = OverlayStack()
    private val inventedSnapshot by lazy { InventedCompanion.snapshot() }
    private var cheatsInitialRom by mutableStateOf<String?>(null)
    private val coverSync = SharedCoverSync()
    private var confirmReplaceAllCovers by mutableStateOf(false)
    private var statesGame by mutableStateOf<SharedStatesBrowser.GameStates?>(null)
    private var statesPreview by mutableStateOf<SharedStatesBrowser.StateEntry?>(null)
    private var statesDeleteAll by mutableStateOf<SharedStatesBrowser.GameStates?>(null)
    private var statesTick by mutableIntStateOf(0)
    private var settingsFileBusy by mutableStateOf(false)
    private var settingsFileMessage by mutableStateOf<String?>(null)
    private var pendingSettingsImportPath by mutableStateOf<String?>(null)

    private val saveImports = SaveImportFlow<String>(GameSaves.MAX_BYTES)
    private val gameKits = GameKitsPage(IosGameKits.host(pick = ::pickGameKit, onChanged = ::onGameKitsChanged))
    private val patches = RomPatchFlow(
        find = { patch, patchName, progress ->
            val files = FileSystem.SYSTEM
            val dir = RomPicker.romsDir.toPath()
            val base = RomPatchFiles.findBase(
                PokeDaisyHost.games().map { it.toPath() }, patch.sourceSize, patch.sourceCrc,
                sizeOf = { files.metadata(it).size ?: -1L },
                crcOf = ::romCrc32, onProgress = progress,
            )
            base?.let {
                val name = RomPatchFiles.outputName(patchName, it.name.substringAfterLast('.').lowercase())
                RomPatchFlow.Plan(it, label(it.toString()), dir, name)
            }
        },
        write = { patch, plan, progress ->
            val result = RomPatchFiles.apply(patch, plan.dir, plan.name, { FileSystem.SYSTEM.source(plan.base) }, progress)
            RomPatchFlow.Result(result.path, result.existed, RomPatchFlow.Support.LISTED, label(result.path.toString()))
        },
        onAdded = { result ->
            if (!result.existed) prefs.recordAdded(listOf(result.file.name))
            showImportedGames()
        },
    )
    private var screen by mutableStateOf(DpSize.Zero)
    private var scale by mutableStateOf(1f)
    private lateinit var host: UIViewController
    // SET COVER: Photos or Files, then the crop editor (IosLibraryCovers); written where the library's covers are.
    private val covers = IosLibraryCovers({ host }, { notice = tr("SET COVER") to it }, { coverPathFor(it) }) { rom ->
        iosPreferences.setRomCoverManual(key(rom), true)
        iosPreferences.setRomCoverSource(key(rom), null)
        coverRevision++
    }
    private lateinit var appSettings: IosCompanionSettings
    private enum class CoopPage(val title: String) { HOME("CO-OP"), PAIR("PAIR"), PARTNERS("PARTNERS"), RELAY("RELAY") }
    private var coopPage by mutableStateOf<CoopPage?>(null)
    private var coopRevision by mutableIntStateOf(0)
    private val coopPages by lazy {
        CoopSettingsPages(
            session = { IosCoopHost.session },
            host = IosCoopHost.pairingHost({ paths }, ::label, { host }),
            changed = { coopRevision++ },
        )
    }
    private val back = CompanionBack()
    private val focus = LibraryFocus()

    private fun openUrl(url: String) {
        IosUrls.open(url)
    }

    private fun coverPathFor(romPath: String): Path = coversDir / "${key(romPath)}.png"

    private fun openCustomize() {
        if (customizeWizard != null) return
        InventedCompanion.install()
        customizeWizard = CustomizeWizard(prefs = iosPreferences).also { w ->
            w.addPicture = { companion ->
                val slot = if (companion) com.pokedaisy.app.companion.ui.theme.LookSlot.COMPANION
                else com.pokedaisy.app.companion.ui.theme.LookSlot.APP
                lookPicker.pickPictureForWizard(slot) { picked ->
                    picked.mapCatching { p ->
                        com.pokedaisy.app.companion.ui.theme.CustomLook.setPicture(slot, p.bytes, p.animated)
                    }.onFailure { e ->
                        notice = tk("NOT A PICTURE") to myLook.reason(e)
                    }
                    w.changed()
                }
            }
        }
    }

    private fun closeCustomize() {
        val w = customizeWizard ?: return
        customizeWizard = null
        w.keep()
        InventedCompanion.uninstall()
    }

    fun controller(): UIViewController {
        IosDiagnostics.start(appFilesDir())
        IosBugReportHost.flushQueued(appFilesDir())
        appSettings = IosCompanionSettings(null, null, null,
            onClose = {}, onRestart = {}, onDisableResume = ::disableResume,
            onEditTouch = { touch.editStandalone(settingsStage()) }, readTouchStage = ::settingsStage,
            presentFrom = { host }, onCustomize = ::openCustomize,
            bugReportHost = IosBugReportHost.create(game = null, nds = false, presentFrom = { host }))
        L10n.apply(appSettings.appLanguage, null)

        val previousVersion = defaults.stringForKey("ios_last_app_version")
        val updated = previousVersion != null && previousVersion != appVersion
        if (appVersion.isNotEmpty() && previousVersion != appVersion) {
            defaults.setObject(appVersion, "ios_last_app_version")
        }
        intros.checkStartup(appVersion, updated)
        intros.crashAsk = setup == null && IosCrashReports.askDue(iosPreferences)
        updates.check(betaUpdates)

        host = ComposeUIViewController(configure = {
            configureHost()
            onFocusBehavior = androidx.compose.ui.uikit.OnFocusBehavior.FocusableAboveKeyboard
        }) {
            LaunchedEffect(paths, saveRefresh) {
                val listed = paths
                savedGames = withContext(Dispatchers.Default) {
                    listed.filter { RomPicker.savePathFor(it).toPath().length > 0 }.toSet()
                }
            }
            LaunchedEffect(paths) {
                val listed = paths
                saveMenuGames = withContext(Dispatchers.Default) {
                    listed.filter { iosRomCategory(it) != RomCategory.GBA && isIosSaveMenuEligible(it) }.toSet()
                }
                gbaSlotGames = withContext(Dispatchers.Default) { listed.filter(IosGbaSlotGame::offered).toSet() }
            }
            LaunchedEffect(paths, saveRefresh) {
                val listed = paths
                val prev = supportCache
                val next = withContext(Dispatchers.Default) {
                    listed.associate { path ->
                        val okioPath = path.toPath()
                        val meta = FileSystem.SYSTEM.metadataOrNull(okioPath)
                        val stamp = RomStamp(path, meta?.size ?: -1L, meta?.lastModifiedAtMillis ?: -1L)
                        // A game kit naming this exact ROM reads it, before the app's own support (the Poller's useKit).
                        val status = prev[stamp] ?: runCatching { IosGameKits.forRom(okioPath) }.getOrNull()?.let { kit ->
                            if (kit.official) LibrarySupport.OFFICIAL_KIT else LibrarySupport.KIT
                        } ?: when (RomSupportClassifier.classify(okioPath)) {
                            RomSupportClassifier.Status.FULL -> LibrarySupport.FULL
                            RomSupportClassifier.Status.PARTIAL -> LibrarySupport.PARTIAL
                            RomSupportClassifier.Status.UNSUPPORTED -> LibrarySupport.UNSUPPORTED
                            RomSupportClassifier.Status.BLOCKED -> LibrarySupport.BLOCKED
                        }
                        stamp to status
                    }
                }
                supportCache = next
                supportByPath = next.entries.associate { (stamp, status) -> stamp.path to status }
            }
            DisposableEffect(Unit) { onDispose { closeCustomize(); saveImports.close(); patches.close(); gameKits.close(); setup?.close() } }
            LaunchedEffect(Unit) {
                IosGameKits.takeSuspect()?.let { suspectKit = it }
                IosGameKits.syncIfDue(::onGameKitsChanged)
            }
            val coopInvite by IosCoopHost.invite.collectAsState()
            val availableForInvite = setup == null && customizeWizard == null && link == null && tradeRequest == null &&
                palParkRequest == null && pokeTransferRequest == null && vaultRequest == null && !viewingSave &&
                editingSave == null && collection == null
            LaunchedEffect(coopInvite, availableForInvite) {
                val ticket = coopInvite
                if (ticket != null && availableForInvite) {
                    library.selectSection(LibrarySection.SETTINGS)
                    settingsSubPage = SettingsSubPage.COOP
                    openCoopPair(ticket)
                    IosCoopHost.consumeInvite(ticket)
                }
            }
            val capturing = appSettings.keyCapture.active
            LaunchedEffect(capturing) {
                if (capturing) while (true) {
                    kotlinx.coroutines.delay(16)
                    appSettings.pollKeyCapture()
                }
            }
            DisposableEffect(appSettings) {
                val center = platform.Foundation.NSNotificationCenter.defaultCenter
                val observer = center.addObserverForName(platform.UIKit.UIApplicationWillResignActiveNotification, null, null) {
                    appSettings.keyCapture.cancel()
                }
                onDispose { center.removeObserver(observer); appSettings.keyCapture.cancel() }
            }

            AppTheme { CompactTextOnSmallWindows {
                CompositionLocalProvider(LocalCompanionBack provides back) {
                    val density = androidx.compose.ui.platform.LocalDensity.current.density
                    // The page to the screen's edges (behind the status bar, the home indicator, a sideways phone's notch:
                    // white bands there before), the library inside them. Not the keyboard: as part of the padding it pushed
                    // the whole library up, the bottom bar over what was being typed; Compose moves the focused field above
                    // the keyboard by itself (onFocusBehavior).
                    Box(Modifier.fillMaxSize()) { AppBackdrop() }
                    val safe = WindowInsets.systemBars.union(WindowInsets.displayCutout)
                    // A window's dim reaches the screen's edges too (OptionOverlay), not only the library's.
                    val edge = safe.asPaddingValues()
                    CompositionLocalProvider(LocalScrimBleed provides edge) {
                    Box(Modifier.fillMaxSize().windowInsetsPadding(safe)) {
                        BoxWithConstraints(Modifier.fillMaxSize()) {
                            SideEffect { screen = DpSize(maxWidth, maxHeight); scale = density }
                        }
                    }
                    // The library itself runs its header band and menu bar out to the screen's edges too (LocalEdgeInsets);
                    // everything else keeps inside them.
                    val bleed = link == null && tradeRequest == null && palParkRequest == null &&
                        pokeTransferRequest == null && vaultRequest == null && !viewingSave && editingSave == null && collection == null && setup == null
                    Box(if (bleed) Modifier.fillMaxSize() else Modifier.fillMaxSize().windowInsetsPadding(safe)) {
                        val edit = editingSave
                        val flow = setup
                        val collectionScreen = collection
                        val trade = tradeRequest
                        val palPark = palParkRequest
                        val pokeTransfer = pokeTransferRequest
                        val vault = vaultRequest
                        val linkRequest = link
                        val wizard = customizeWizard
                        if (wizard != null) {
                            val m = rememberGbaTextMetrics()
                            CustomizeHost(
                                wizard, inventedSnapshot, previewElsewhere = false,
                                back = customizeBack, overlays = customizeOverlays,
                                onClose = ::closeCustomize, itemNames = InventedCompanion.itemNames,
                            )
                            lookPicker.Dialogs(m)
                            notice?.let { (title, message) ->
                                OptionConfirm(title, message, tr("OK"), m, onConfirm = { notice = null }, onDismiss = { notice = null }, cancelLabel = null)
                            }
                        } else if (linkRequest != null) {
                            IosLinkPlay(paths.filter { category(it) == RomCategory.GBA }, linkRequest.initial, ::label,
                                onClose = { link = null }, onSaves = ::refreshGames)
                        } else if (trade != null) {
                            IosSaveTrade(paths, trade, ::label, onClose = { tradeRequest = null }, onSaved = ::refreshGames)
                        } else if (palPark != null) {
                            IosPalPark(paths, palPark, ::label, onClose = { palParkRequest = null }, onSaved = ::refreshGames)
                        } else if (pokeTransfer != null) {
                            IosPokeTransfer(paths, pokeTransfer, ::label, onClose = { pokeTransferRequest = null }, onSaved = ::refreshGames)
                        } else if (vault != null) {
                            // From COLLECTION it's over that page, which reads the saves again as it comes back.
                            IosVaultScreen(host, paths, ::label, vault.at, onClose = { vaultRequest = null }, onSaved = ::refreshGames)
                        } else if (viewingSave) {
                            IosSaveView(host, paths, onClose = { viewingSave = false })
                        } else if (edit != null) {
                            IosSaveEditor(edit, label(edit), paths, ::label,
                                onClose = { editingSave = null; collectionPick = null; collectionExpected = null },
                                onSaved = ::refreshGames, onTrade = { tradeRequest = it },
                                onPalPark = { palParkRequest = it }, onPokeTransfer = { pokeTransferRequest = it },
                                initialPick = collectionPick, initialExpected = collectionExpected)
                        } else if (collectionScreen != null) {
                            IosSaveCollection(paths, ::label, collectionScreen,
                                onClose = { collection = null; collectionPick = null; collectionExpected = null },
                                onOpen = { path, at, expected -> collectionPick = at; collectionExpected = expected; editingSave = path },
                                onTrade = { path, at, expected -> tradeRequest = IosTradeRequest(first = path, firstPick = at, firstExpected = expected) },
                                onPalPark = { path, slot, expected -> palParkRequest = IosPalParkRequest(gba = path, pick = slot, expected = expected) },
                                onVault = { vaultRequest = VaultRequest(it) })
                        } else {
                            if (flow == null) CompositionLocalProvider(LocalEdgeInsets provides edge) { Library() } else Setup(flow)
                            Box(if (bleed) Modifier.fillMaxSize().padding(edge) else Modifier.fillMaxSize()) {
                                Dialogs()
                                touch.EditorOverlay()
                            }
                        }
                    }
                    }
                }
            } }
        }
        return host
    }

    private fun settingsStage(): com.pokedaisy.app.companion.TouchStage? {
        if (screen.width.value <= 0 || screen.height.value <= 0) return null
        return gamePanelLayout(screen.width.value * scale, screen.height.value * scale, scale,
            underGame = IosTouchPreferences.underGame, style = IosTouchPreferences.style)
    }

    private fun refreshGames() {
        paths = PokeDaisyHost.games()
        saveRefresh++
        coverRevision++
    }

    private fun key(path: String) = path.substringAfterLast('/')
    private fun label(path: String) = prefs.displayName(key(path), iosRomTitle(path))
    private fun category(path: String): RomCategory = iosRomCategory(path)
    private fun isHidden(path: String): Boolean {
        val hidden = iosPreferences.hiddenRoms
        return key(path) in hidden || path in hidden
    }

    private fun entries(): List<LibraryGame> {
        @Suppress("UNUSED_EXPRESSION") hiddenRevision
        val games = paths.filterNot(::isHidden).map { path ->
            val id = key(path)
            LibraryGame(
                id = path,
                label = label(path),
                path = "roms/$id",
                playing = prefs.last == id,
                isNew = prefs.isNew(id),
                hasSave = path in savedGames,
                favorite = id in prefs.favorites,
                support = supportByPath[path] ?: LibrarySupport.FULL,
            )
        }.sortedBy { it.label.lowercase() }
        return prefs.ordered(games) { key(it.id) }
    }

    @Composable
    private fun rememberCover(romPath: String): ImageBitmap? {
        val rev = coverRevision
        val cacheKey = "$romPath#$rev"
        val bitmap by produceKeyedState(coverBitmaps[cacheKey], cacheKey) {
            if (value == null) {
                val file = coverPathFor(romPath)
                value = withContext(Dispatchers.IO) {
                    if (!file.isFile || file.length <= 0L) null
                    else runCatching { PictureCodec.get().decode(file.readBytes()) }.getOrNull()
                }?.also { coverBitmaps[cacheKey] = it }
            }
        }
        return bitmap
    }

    private fun menuItemsFor(game: LibraryGame, scope: kotlinx.coroutines.CoroutineScope): List<LibraryMenuItem> = listOfNotNull(
        LibraryMenuItem(
            if (game.favorite) "UNFAVORITE" else "FAVORITE",
            if (game.favorite) LibraryIcons.StarBorder else Icons.Filled.Star,
            pixel = if (game.favorite) PixelIcons.starOutline else PixelIcons.star,
        ) { prefs.toggleFavorite(key(game.id)) },
        LibraryMenuItem("INFO", Icons.Filled.Info, opens = true) { infoPath = game.id },
        LibraryMenuItem("RENAME", Icons.Filled.Edit, opens = true) { renaming = game.id },
        LibraryMenuItem("REPLACE COVER", Icons.Filled.Search, opens = true) { coverError = null; coverPickerFor = game.id },
        LibraryMenuItem("SET COVER", LibraryIcons.Image, opens = true) { covers.choose(game.id) },
        if (iosPreferences.romCoverManual(key(game.id))) {
            LibraryMenuItem("RESET COVER", Icons.Filled.Refresh) { resetCover(game.id, scope) }
        } else null,
        if (category(game.id) == RomCategory.GBA) {
            LibraryMenuItem("LINK PLAY", LibraryIcons.Link, opens = true) { link = LinkRequest(game.id) }
        } else null,
        LibraryMenuItem("LOAD SAVE", LibraryIcons.FileOpen, opens = true) { pickSave(game.id, scope) },
        LibraryMenuItem(
            tr("EXPORT SAVE"), LibraryIcons.Save, opens = true,
            badge = NewFeatures.badge(NewFeatures.EXPORT_SAVE),
        ) { exportSave(game.id, scope) },
        LibraryMenuItem(
            "RESTORE BACKUP", LibraryIcons.History, opens = true, badge = NewFeatures.badge(NewFeatures.NAMED_BACKUPS),
        ) { restorePath = game.id },
        if (category(game.id) == RomCategory.GBA || game.id in saveMenuGames) {
            LibraryMenuItem("SAVE EDITOR", LibraryIcons.Inventory2, opens = true) { editingSave = game.id }
        } else null,
        if (game.id in gbaSlotGames) {
            LibraryMenuItem(tr("GBA SLOT"), LibraryIcons.Link, opens = true, badge = NewFeatures.badge(NewFeatures.GBA_SLOT)) {
                val listed = paths
                scope.launch {
                    gbaSlotFor = game.id to withContext(Dispatchers.Default) { IosGbaSlotGame.games(game.id, listed) }.sortedBy { label(it).lowercase() }
                }
            }
        } else null,
        LibraryMenuItem("CHEATS", LibraryIcons.Code, opens = true) {
            cheatsInitialRom = game.id
            settingsSubPage = SettingsSubPage.CHEATS
            library.selectSection(LibrarySection.SETTINGS)
        },
        LibraryMenuItem("HIDE", LibraryIcons.VisibilityOff) { hideRom(game.id) },
        LibraryMenuItem("DELETE", Icons.Filled.Delete, danger = true, opens = true) { deleting = game.id },
    )

    @Composable
    private fun Library() {
        val m = rememberGbaTextMetrics()
        val small = rememberGbaTextMetrics(1f)
        val scope = rememberCoroutineScope()
        val all = entries()
        val games = all.filter { com.pokedaisy.app.companion.matchesLibrarySearch(library.query, listOf(it.label, key(it.id))) }
        val projection = com.pokedaisy.app.companion.LibraryProjection(prefs, games, { key(it.id) },
            { category(it.id) }, available = all)
        val views = projection.shown
        val view = projection.open(library.view)
        val shown = projection.games(view)
        val saveToolsBadge = NewFeatures.badge(NewFeatures.SAVE_EDITOR_GB) ?: NewFeatures.badge(NewFeatures.IOS_DS_SAVE_TOOLS)
        val tools = listOf(
            LibraryTool("PATCH", "PATCH A ROM", "Turn a .bps or .xdelta patch into a game", NewFeatures.badge(NewFeatures.ROM_PATCH), ::pickPatch),
            LibraryTool("load_save", "LOAD SAVE", "The game starts from this save next time, not from where you left off.", null,
                open = { if (paths.isEmpty()) library.selectSection(LibrarySection.GAMES) else choosingSaveGame = true }),
            LibraryTool("export_save", "EXPORT SAVE", "Copy a game's save file somewhere safe", NewFeatures.badge(NewFeatures.EXPORT_SAVE),
                open = {
                    val withSaves = paths.filter { it in savedGames }
                    if (paths.isEmpty()) library.selectSection(LibrarySection.GAMES)
                    else if (withSaves.isEmpty()) notice = tr("EXPORT SAVE") to tr("None of your games have a save yet")
                    else exportChoices = withSaves
                }),
            LibraryTool("EDIT", "SAVE EDITOR", "Change a game's Pokémon, bag and Pokédex",
                saveToolsBadge ?: NewFeatures.badge(NewFeatures.IOS_SAVE_EDITOR), open = { choosingEditSave = true }),
            LibraryTool("TRADE", "TRADE SAVES", "Move Pokémon between your games' saves",
                saveToolsBadge ?: NewFeatures.badge(NewFeatures.IOS_SAVE_TRADE), open = { tradeRequest = IosTradeRequest() }),
            LibraryTool("PALPARK", "PAL PARK", "Bring GBA Pokémon to Sinnoh and Johto",
                NewFeatures.badge(NewFeatures.IOS_PAL_PARK), open = { palParkRequest = IosPalParkRequest() }),
            LibraryTool("TRANSFER", "POKé TRANSFER", "Send DS Pokémon on to Black and White",
                NewFeatures.badge(NewFeatures.IOS_POKE_TRANSFER), open = { pokeTransferRequest = IosPokeTransferRequest() }),
            LibraryTool("LINK", "LINK PLAY", "Play two to four GBA games with a link cable",
                null, open = { link = LinkRequest() }),
            LibraryTool("COLLECTION", "COLLECTION", "Every Pokémon in all your saves, in one list",
                saveToolsBadge ?: NewFeatures.badge(NewFeatures.IOS_SAVE_COLLECTION), open = { collection = CollectionState() }),
            LibraryTool("VIEW", "LOOK AT A SAVE", "Brilliant Diamond or Shining Pearl, from a file", NewFeatures.badge(NewFeatures.SAVE_VIEW), open = { viewingSave = true }),
        ) + if (!IosVault.enabled) emptyList() else listOf(
            LibraryTool("VAULT", "VAULT", "Keep Pokémon outside your games", NewFeatures.badge(NewFeatures.VAULT), open = { vaultRequest = VaultRequest() }),
        )
        val state = LibraryPresentation(shown, library.grid, library.section, views, view,
            projection.counts, games.isNotEmpty(), library.query,
            tr("Add your own GBA, DS or Game Boy ROMs from Files. Copies are kept in PokeDaisy's folder."),
            tools.sortedBy { com.pokedaisy.app.companion.ui.toolPlace(it.id) }, library.layout)
        val actions = library.actions(add = { choosingAdd = true }, refresh = ::refreshGames)
        val showcase = remember(m, scope) {
            LibraryShowcase<LibraryGame>(
                game = { it },
                shape = { category(it.id) },
                cover = { rememberCover(it.id) },
                facts = { g ->
                    listOfNotNull(
                        category(g.id).label,
                        tr("Has a save").takeIf { g.hasSave },
                    ).let { listOf(it.joinToString("  ·  ")) }
                },
                play = { playGame(it.id) },
                menu = { g, open, dismiss -> LibraryGameMenu(open, dismiss, menuItemsFor(g, scope), m, screen) },
            )
        }
        LibraryScreen(state, actions, m, small, key = { it.id }, focus = focus,
            showcase = showcase,
            overlays = {
                launchingLabel?.let { GameLoadingCover(it, m) }
            },
            settings = {
                Box(Modifier.weight(1f).fillMaxWidth().padding(16.dp)) {
                    SettingsContent(m, small, scope)
                }
            }) { game, up ->
            var menu by remember(game.id) { mutableStateOf(false) }
            val openMenu = libraryLongPress { menu = true }
            val coverBmp = rememberCover(game.id)
            val cover: @Composable (Modifier) -> Unit = { LibraryCover(coverBmp, category(game.id), m, it) }
            val items = menuItemsFor(game, scope)
            val onPlay = { playGame(game.id) }
            if (prefs.grid) LibraryRomTile(game, m, small, upTo = up, onClick = onPlay,
                onLongClick = openMenu, cover = cover, menu = { LibraryGameMenu(menu, { menu = false }, items, m, screen) })
            else LibraryRomRow(game, m, small, upTo = up, onClick = onPlay,
                onLongClick = openMenu, cover = cover, menu = {
                    Box { LibraryMenuDots(m) { menu = true }; LibraryGameMenu(menu, { menu = false }, items, m, screen) }
                })
        }
    }

    @Composable
    private fun SettingsContent(m: GbaTextMetrics, small: GbaTextMetrics, scope: kotlinx.coroutines.CoroutineScope) {
        @Suppress("UNUSED_EXPRESSION") hiddenRevision
        when (settingsSubPage) {
            SettingsSubPage.COOP -> CoopSettings(m, small)
            SettingsSubPage.RA -> {
                CompanionBackHandler { settingsSubPage = null }
                Column {
                    OptionTitleWindow(tr("RetroAchievements"), m, onBack = { settingsSubPage = null })
                    Spacer(Modifier.height(m.u * 4))
                    RaAccountScreen(IosAchievements.session, iosPreferences, m, small)
                }
            }
            SettingsSubPage.COVER_ART -> {
                CompanionBackHandler { settingsSubPage = null }
                Column(Modifier.fillMaxSize()) {
                    OptionTitleWindow(tk("COVER ART"), m, onBack = { settingsSubPage = null })
                    Spacer(Modifier.height(m.u * 4))
                    SharedCoverArtSettingsPage(
                        prefs = iosPreferences,
                        sync = coverSync,
                        m = m,
                        small = small,
                        onOpenUrl = ::openUrl,
                        onStartSync = { replace -> startCoverSync(scope, replace) },
                        onRequestReplaceAll = { confirmReplaceAllCovers = true },
                    )
                }
            }
            SettingsSubPage.HIDDEN -> {
                CompanionBackHandler { settingsSubPage = null }
                val hiddenPaths = remember(paths, hiddenRevision) { paths.filter(::isHidden) }
                Column(Modifier.fillMaxSize()) {
                    OptionTitleWindow(tk("HIDDEN GAMES"), m, onBack = { settingsSubPage = null })
                    Spacer(Modifier.height(m.u * 4))
                    HiddenGamesPage(
                        hidden = hiddenPaths,
                        label = ::label,
                        m = m,
                        small = small,
                        onUnhide = { rom ->
                            iosPreferences.hiddenRoms = iosPreferences.hiddenRoms - key(rom) - rom
                            hiddenRevision++
                        },
                        onShowAll = {
                            iosPreferences.hiddenRoms = emptySet()
                            hiddenRevision++
                        },
                    )
                }
            }
            SettingsSubPage.STATES -> {
                CompanionBackHandler { settingsSubPage = null }
                val root = remember { RomPicker.statesDir.toPath() }
                val games by produceState<List<SharedStatesBrowser.GameStates>?>(null, statesTick, paths) {
                    value = withContext(Dispatchers.IO) {
                        val byKey = paths.mapNotNull { p ->
                            runCatching { StateFiles.romKey(p.toPath()) to p }.getOrNull()
                        }.toMap()
                        SharedStatesBrowser.list(root, byKey, ::label)
                    }
                }
                Column(Modifier.fillMaxSize()) {
                    OptionTitleWindow(tk("SAVE STATES"), m, onBack = { settingsSubPage = null })
                    Spacer(Modifier.height(m.u * 4))
                    SharedStatesFolderPage(
                        model = SharedStatesModel("PokeDaisy/states", custom = false, games = games),
                        tick = statesTick,
                        m = m,
                        small = small,
                        onOpenGame = { g -> statesGame = g; settingsSubPage = SettingsSubPage.STATES_GAME },
                    )
                }
            }
            SettingsSubPage.STATES_GAME -> {
                val game = statesGame
                if (game == null) {
                    LaunchedEffect(Unit) { settingsSubPage = SettingsSubPage.STATES }
                } else {
                    CompanionBackHandler { statesGame = null; settingsSubPage = SettingsSubPage.STATES }
                    Column(Modifier.fillMaxSize()) {
                        OptionTitleWindow(game.name ?: game.key.uppercase(), m, onBack = { statesGame = null; settingsSubPage = SettingsSubPage.STATES })
                        Spacer(Modifier.height(m.u * 4))
                        SharedStatesGamePage(
                            game = game,
                            dirDisplay = "PokeDaisy/states/${game.key}",
                            tick = statesTick,
                            m = m,
                            small = small,
                            onOpen = { statesPreview = it },
                            onDeleteAll = { statesDeleteAll = game },
                        )
                    }
                }
            }
            SettingsSubPage.SETTINGS_FILE -> {
                CompanionBackHandler { settingsSubPage = null; settingsFileMessage = null }
                Column(Modifier.fillMaxSize()) {
                    OptionTitleWindow(tk("SETTINGS FILE"), m, onBack = { settingsSubPage = null; settingsFileMessage = null })
                    Spacer(Modifier.height(m.u * 4))
                    SharedSettingsFilePage(
                        m = m,
                        small = small,
                        busy = settingsFileBusy,
                        message = settingsFileMessage,
                        onExport = { exportSettingsFile(scope) },
                        onImport = { pickSettingsImport() },
                    )
                }
            }
            SettingsSubPage.CHEATS -> {
                CompanionBackHandler { settingsSubPage = null }
                Column(Modifier.fillMaxSize()) {
                    OptionTitleWindow(tk("CHEATS"), m, onBack = { settingsSubPage = null })
                    Spacer(Modifier.height(m.u * 4))
                    LibraryCheatsPage(
                        games = paths,
                        initialGame = cheatsInitialRom,
                        label = ::label,
                        filesDir = appFilesDir(),
                        prefs = iosPreferences,
                        m = m,
                        small = small,
                        onPickImportFile = { cb -> RomPicker.pickData(host, cb) },
                    )
                }
            }
            SettingsSubPage.GAME_KITS -> {
                CompanionBackHandler { settingsSubPage = null }
                Column(Modifier.fillMaxSize()) {
                    OptionTitleWindow(tk("GAME KITS"), m, onBack = { settingsSubPage = null })
                    Spacer(Modifier.height(m.u * 4))
                    gameKits.Screen(m, small)
                }
            }
            SettingsSubPage.MY_LOOK -> {
                CompanionBackHandler { settingsSubPage = null }
                Column(Modifier.fillMaxSize()) {
                    OptionTitleWindow(tk("MY LOOK"), m, onBack = { settingsSubPage = null })
                    Spacer(Modifier.height(m.u * 4))
                    MyLookSubPage(myLook, m, small) {
                        myLookRows(myLook, lookPicker) { settingsSubPage = SettingsSubPage.THEME_EDIT }
                    }
                }
                lookPicker.Dialogs(m)
            }
            SettingsSubPage.THEME_EDIT -> {
                CompanionBackHandler { settingsSubPage = SettingsSubPage.MY_LOOK }
                Column(Modifier.fillMaxSize()) {
                    OptionTitleWindow(tk("EDIT THEME"), m, onBack = { settingsSubPage = SettingsSubPage.MY_LOOK })
                    Spacer(Modifier.height(m.u * 4))
                    MyLookSubPage(myLook, m, small) {
                        myLookThemeEditRows(myLook, lookPicker) { settingsSubPage = SettingsSubPage.MY_LOOK }
                    }
                }
                lookPicker.Dialogs(m)
            }
            null -> key(library.settingsPage) {
                val hiddenCount = paths.count(::isHidden)
                val coverConfigured = iosPreferences.steamGridDbApiKey != null || iosPreferences.raWebApiKey != null
                CompanionSettingsScreen(
                    appSettings,
                    application = true,
                    initialPage = library.settingsPage,
                    onOpenUrl = ::openUrl,
                    applicationFooter = { AppAboutFooter(appVersion, m, ::openUrl) },
                    homeExtras = listOfNotNull(
                        SettingRow(tk("VERSION"), if (updates.checking) tk("CHECKING…") else appVersion) {
                            updates.check(betaUpdates) { answered ->
                                notice = tr("VERSION") to
                                    if (answered) tr("PokeDaisy {0} is the newest version", appVersion) else tr("pokedaisy.com doesn't answer.")
                            }
                        },
                        run {
                            val beta = remember(updateRevision) { betaUpdates }
                            SettingRow(tk("BETA UPDATES"), if (beta) tk("ON") else tk("OFF"), subtitle = "Try new versions before everyone else",
                                labelBadge = NewFeatures.badge(NewFeatures.IOS_UPDATES)) {
                                iosPreferences.setBetaUpdates(!beta)
                                if (!beta) updates.check(betas = true)
                                updateRevision++
                            }
                        },
                        SettingRow(tk("MY LOOK"), null, opensPage = true,
                            subtitle = "Your own themes, fonts and backgrounds",
                            labelBadge = NewFeatures.badge(NewFeatures.MY_LOOK)) {
                            settingsSubPage = SettingsSubPage.MY_LOOK
                        }.takeIf { com.pokedaisy.app.companion.FlaggedFeatures.modernLook },
                        SettingRow("RUN SETUP", null, opensPage = true,
                            labelBadge = NewFeatures.badge(NewFeatures.IOS_SETUP_BUTTONS)) { setup?.close(); setup = newSetup(fromSettings = true) },
                        SettingRow("RetroAchievements", null, opensPage = true) { settingsSubPage = SettingsSubPage.RA },
                        SettingRow(tk("CO-OP"), null, opensPage = true,
                            labelBadge = NewFeatures.badge(NewFeatures.IOS_COOP)) {
                            coopPage = CoopPage.HOME
                            settingsSubPage = SettingsSubPage.COOP
                        }.takeIf { IosCoopHost.enabled },
                        SettingRow(tk("COVER ART"), if (coverConfigured) tk("ON") else tk("OFF"), opensPage = true,
                            subtitle = "Box art from RetroAchievements and SteamGridDB") { settingsSubPage = SettingsSubPage.COVER_ART },
                        SettingRow(tk("CHEATS"), null, opensPage = true,
                            subtitle = "GameShark, Action Replay and CodeBreaker codes") {
                            cheatsInitialRom = null
                            settingsSubPage = SettingsSubPage.CHEATS
                        },
                        SettingRow(tk("GAME KITS"), gameKits.value(), opensPage = true,
                            subtitle = "Add support for a game from a file",
                            labelBadge = NewFeatures.badge(NewFeatures.GAME_KITS)) {
                            settingsSubPage = SettingsSubPage.GAME_KITS
                        },
                        SettingRow(tk("HIDDEN GAMES"), hiddenCount.takeIf { it > 0 }?.toString() ?: tk("NONE"), opensPage = true) {
                            settingsSubPage = SettingsSubPage.HIDDEN
                        },
                        SettingRow(tk("SAVE STATES"), null, opensPage = true) { settingsSubPage = SettingsSubPage.STATES },
                        SettingRow(tk("SETTINGS FILE"), null, opensPage = true) {
                            settingsFileMessage = null
                            settingsSubPage = SettingsSubPage.SETTINGS_FILE
                        },
                        // Opt-in crash reports; only in builds that can send them.
                        SettingRow(tk("CRASH REPORTS"), if (IosCrashReports.on) tk("ON") else tk("OFF"),
                            labelBadge = NewFeatures.badge(NewFeatures.IOS_CRASH_REPORTS)) {
                            IosCrashReports.setEnabled(iosPreferences, !IosCrashReports.on)
                        }.takeIf { IosCrashReports.available },
                    ),
                )
            }
        }
    }

    private fun newSetup(fromSettings: Boolean = false): SetupFlow<Int> =
        SetupFlow(
            if (com.pokedaisy.app.companion.FlaggedFeatures.modernLook) listOf(0, 1, 2, 3) else listOf(0, 1, 2),
            fromSettings, entered = { appSettings.keyCapture.cancel() }, exited = { reason ->
            appSettings.keyCapture.cancel()
            if (reason == SetupFlow.Exit.COMPLETE) iosPreferences.setupDone = true
            setup = null
        })

    private fun openCoopPair(ticket: String?) {
        if (coopPage == CoopPage.PAIR) coopPages.leave()
        coopPages.open(ticket)
        coopPage = CoopPage.PAIR
    }

    @Composable
    private fun CoopSettings(m: GbaTextMetrics, small: GbaTextMetrics) {
        val page = coopPage ?: CoopPage.HOME
        fun back() {
            if (page == CoopPage.PAIR && coopPages.picking) {
                coopPages.leave()
                return
            }
            if (page == CoopPage.PAIR) coopPages.leave()
            if (page == CoopPage.HOME) {
                coopPage = null
                settingsSubPage = null
            } else {
                coopPage = CoopPage.HOME
            }
        }
        CompanionBackHandler { back() }
        DisposableEffect(Unit) {
            onDispose {
                coopPages.leave()
                coopPage = null
            }
        }
        Column(Modifier.fillMaxSize()) {
            OptionTitleWindow(tk(page.title), m, onBack = { back() })
            Spacer(Modifier.height(m.u * 4))
            when (page) {
                CoopPage.HOME -> {
                    LaunchedEffect(coopRevision) { coopPages.loadPairs() }
                    val rows = listOf(
                        SettingRow(tk("PAIR"), null, opensPage = true) { openCoopPair(null) },
                        SettingRow(tk("PARTNERS"), coopPages.pairs.size.takeIf { it > 0 }?.toString() ?: tk("NONE"),
                            opensPage = true) { coopPage = CoopPage.PARTNERS },
                        SettingRow(tk("RELAY"), CoopRelay.rowValue(iosPreferences.coopRelayUrl, IosCoopHost.defaultRelay),
                            opensPage = true) { coopPage = CoopPage.RELAY },
                        SettingRow(tk("RELAY ONLY"), tk(if (IosCoopHost.relayOnly) "ON" else "OFF")) {
                            if (IosCoopHost.session.changeRelay { iosPreferences.coopRelayOnly = !iosPreferences.coopRelayOnly }) {
                                coopRevision++
                            }
                        },
                    )
                    OptionListWindow(m, Modifier.fillMaxWidth()) {
                        GroupedRows(rows, m, cursor = -1, onClick = { rows[it].onClick() })
                    }
                }
                CoopPage.PAIR -> coopPages.PairPage(m, small) { coopPage = CoopPage.HOME }
                CoopPage.PARTNERS -> {
                    coopPages.PartnersPage(m, coopRevision)
                    coopPages.UnpairConfirm(m)
                }
                CoopPage.RELAY -> coopPages.RelayPage(m, small)
            }
        }
    }

    @Composable
    private fun Setup(flow: SetupFlow<Int>) {
        val page = flow.visit
        val step = page.step
        var bindingsRevision by remember(flow) { mutableIntStateOf(0) }
        DisposableEffect(flow) { onDispose { appSettings.keyCapture.cancel() } }
        val (m, small) = rememberSetupMetrics()
        SetupFrame(flow.index, flow.steps.size, flow.canGoBack, busy = flow.busy, last = flow.last,
            skipping = step == 0 && paths.isEmpty(), m,
            onBack = { flow.back(page) }, onNext = { flow.next(page) }) { shown ->
            if (shown == 0) SetupRomsPage(SetupRomsModel(if (paths.isEmpty()) emptyList() else listOf("PokeDaisy/roms"),
                paths.map(::label), linked = false), m, small, onChoose = ::addGames)
            else if (shown == 1) SetupSavesPage(SetupSavesModel(null), m, small, onChoose = null, onUse = {})
            else if (shown == 2) {
                val bindings = remember(bindingsRevision) { appSettings.gbaControlBindings() }
                SetupButtonsPage(bindings, appSettings.keyCapture, m, small,
                    request = { appSettings.gameButtonRequest(it) { bindingsRevision++ } },
                    group = appSettings.buttonGroup, usesSecondScreen = appSettings.usesSecondScreen)
            } else {
                SetupLookPage(m, small, onCustomize = ::openCustomize)
            }
        }
    }

    @Composable
    private fun Dialogs() {
        val m = rememberGbaTextMetrics()
        val small = rememberGbaTextMetrics(1f)
        val scope = rememberCoroutineScope()
        CompositionLocalProvider(LocalOverlayStack provides libraryOverlays) {
            Box(Modifier.fillMaxSize()) {
                LibraryNavigationDialogs(library, m, small)
                covers.Dialogs(m, small)
                if (choosingAdd) OptionSelector(tr("ADD GAMES"), AddChoice.entries, AddChoice.ROM, { tr(it.label) }, m,
                    onPick = {
                        choosingAdd = false
                        when (it) {
                            AddChoice.ROM -> addGames()
                            AddChoice.PATCH -> pickPatch()
                            AddChoice.KIT -> {
                                library.selectSection(LibrarySection.SETTINGS)
                                settingsSubPage = SettingsSubPage.GAME_KITS
                                gameKits.add()
                            }
                        }
                    },
                    onDismiss = { choosingAdd = false },
                    badge = {
                        when (it) {
                            AddChoice.PATCH -> NewFeatures.badge(NewFeatures.ROM_PATCH)
                            AddChoice.KIT -> NewFeatures.badge(NewFeatures.GAME_KITS)
                            else -> null
                        }
                    })
                infoPath?.let { game ->
                    var info by remember(game) { mutableStateOf<GameInfo?>(null) }
                    val title = label(game)
                    LaunchedEffect(game) {
                        val recent = prefs.played.entries.sortedByDescending { it.value }.indexOfFirst { it.key == key(game) } + 1
                        info = withContext(Dispatchers.Default) { readIosGameInfo(game, title, recent) }
                    }
                    val current = info
                    if (current == null) {
                        OptionConfirm(tr("INFO"), "…", tr("CLOSE"), m,
                            onConfirm = { infoPath = null }, onDismiss = { infoPath = null }, cancelLabel = null)
                    } else {
                        GameInfoDialog(current, m, small, { infoPath = null }, onOpenUrl = ::openUrl, onGetKit = { id ->
                            infoPath = null
                            library.selectSection(LibrarySection.SETTINGS)
                            settingsSubPage = SettingsSubPage.GAME_KITS
                            gameKits.showOfficial(id)
                        })
                    }
                }
                renaming?.let { game ->
                    LibraryRenameDialog(label(game), m, small, onDismiss = { renaming = null }) { name ->
                        prefs.rename(key(game), name, iosRomTitle(game))
                        renaming = null
                    }
                }
                deleting?.let { romPath ->
                    val ext = romPath.substringAfterLast('.', "")
                    OptionConfirm(
                        title = tr("DELETE ROM?"),
                        message = tr("{0}: removes the .{1} file. Saves and save states are kept.", label(romPath), ext),
                        confirmLabel = tr("DELETE"),
                        m = m,
                        onDismiss = { deleting = null },
                        onConfirm = {
                            val romFile = romPath.toPath()
                            val deleted = runCatching { romFile.delete() }.getOrDefault(false) || !romFile.isFile
                            if (deleted) {
                                val fileName = key(romPath)
                                prefs.forget(fileName)
                                iosPreferences.setRomDisplayName(fileName, null)
                                iosPreferences.setRomCoverManual(fileName, false)
                                iosPreferences.setRomCoverSource(fileName, null)
                                iosPreferences.hiddenRoms = iosPreferences.hiddenRoms - fileName - romPath
                                runCatching { coverPathFor(romPath).delete() }
                            } else {
                                notice = tr("ERROR") to label(romPath)
                            }
                            deleting = null
                            refreshGames()
                        },
                    )
                }
                coverPickerFor?.let { romPath ->
                    val apiKey = iosPreferences.steamGridDbApiKey
                    val raKey = iosPreferences.raWebApiKey
                    val source = remember(apiKey, raKey) {
                        if (apiKey == null && raKey == null) null else PathCoverSource(apiKey, raKey)
                    }
                    SharedCoverPicker(
                        rom = romPath.toPath(),
                        displayName = label(romPath),
                        source = source,
                        saving = coverSaving,
                        error = coverError,
                        m = m,
                        small = small,
                        onPick = { icon -> savePickedCover(romPath, icon, scope) },
                        onDismiss = { if (!coverSaving) coverPickerFor = null },
                    )
                }
                if (confirmReplaceAllCovers) {
                    OptionConfirm(
                        title = tk("REPLACE ALL"),
                        message = tr("Re-fetch covers for every ROM in the library?"),
                        confirmLabel = tk("REPLACE ALL"),
                        m = m,
                        onDismiss = { confirmReplaceAllCovers = false },
                        onConfirm = { confirmReplaceAllCovers = false; startCoverSync(scope, replace = true) },
                    )
                }
                statesGame?.let { g ->
                    statesPreview?.let { s ->
                        SharedStatePreview(
                            game = g,
                            state = s,
                            tick = statesTick,
                            m = m,
                            small = small,
                            onDelete = {
                                SharedStatesBrowser.delete(g, s)
                                statesPreview = null
                                val left = SharedStatesBrowser.statesIn(g.dir)
                                if (left.isEmpty()) {
                                    statesGame = null
                                    settingsSubPage = SettingsSubPage.STATES
                                } else {
                                    statesGame = g.copy(states = left)
                                }
                                statesTick++
                            },
                            onDismiss = { statesPreview = null },
                        )
                    }
                }
                statesDeleteAll?.let { g ->
                    OptionConfirm(
                        title = tk("DELETE ALL STATES?"),
                        message = tr("Every save state of {0} and its picture. The game's save file stays.", g.name ?: g.key.uppercase()),
                        confirmLabel = tk("DELETE"),
                        m = m,
                        onDismiss = { statesDeleteAll = null },
                        onConfirm = {
                            SharedStatesBrowser.deleteGame(g)
                            statesDeleteAll = null
                            statesGame = null
                            settingsSubPage = SettingsSubPage.STATES
                            statesTick++
                        },
                    )
                }
                pendingSettingsImportPath?.let { path ->
                    OptionConfirm(
                        title = tk("IMPORT SETTINGS?"),
                        message = tr("Your settings here are replaced by the file's, then the app starts again."),
                        confirmLabel = tk("IMPORT"),
                        m = m,
                        onDismiss = { pendingSettingsImportPath = null },
                        onConfirm = {
                            pendingSettingsImportPath = null
                            importSettingsFile(path, scope)
                        },
                    )
                }
                PatchWindow(patches, m, small, onPlay = { playGame(it.toString()) }, describePath = ::patchDisplayPath)
                gameKits.Dialogs(m)
                suspectKit?.let { id ->
                    OptionConfirm(
                        title = tk("A GAME KIT STOPPED ITS GAME"),
                        message = tr("The game didn't keep running with the kit {0} last time. Turn the kit off? Its game then reads without it.", id),
                        confirmLabel = tk("TURN IT OFF"), cancelLabel = tk("KEEP IT"), m = m,
                        onDismiss = { suspectKit = null },
                        onConfirm = {
                            suspectKit = null
                            IosGameKits.setOff(id, true)
                            onGameKitsChanged()
                        },
                    )
                }
                if (choosingSaveGame && paths.isNotEmpty()) OptionSelector(tr("LOAD SAVE"), paths, paths.first(), ::label, m,
                    onPick = { choosingSaveGame = false; pickSave(it, scope) }, onDismiss = { choosingSaveGame = false })
                gbaSlotFor?.let { (ds, games) ->
                    val none = tr("NONE")
                    OptionSelector(tr("GBA SLOT"), listOf<String?>(null) + games,
                        iosPreferences.romGbaSlot(key(ds))?.let { name -> games.find { key(it) == name } }, { it?.let(::label) ?: none }, m,
                        onPick = { gbaSlotFor = null; iosPreferences.setRomGbaSlot(key(ds), it?.let(::key)) },
                        onDismiss = { gbaSlotFor = null },
                        note = gbaSlotNote(games.isEmpty()),
                        subtitle = { it?.let { game -> gbaSlotFile(label(game), key(game), games.map(::label)) } })
                }
                exportChoices?.let { games ->
                    OptionSelector(tr("EXPORT SAVE"), games, games.first(), ::label, m,
                        onPick = { exportChoices = null; exportSave(it, scope) },
                        onDismiss = { exportChoices = null })
                }
                restorePath?.let { game ->
                    val save = remember(game) { RomPicker.savePathFor(game).toPath() }
                    var files by remember(game) { mutableStateOf<List<LibraryBackup<Path>>?>(null) }
                    var hasSave by remember(game) { mutableStateOf(false) }
                    suspend fun read() {
                        val found = withContext(Dispatchers.Default) {
                            runCatching { iosNamedAndDatedBackups(save) }.getOrDefault(emptyList()) to (save.length > 0L)
                        }
                        hasSave = found.second
                        files = found.first
                    }
                    var changing by remember(game) { mutableStateOf(false) }
                    // A backup named, renamed or deleted, then the list read again; a second tap meanwhile does nothing.
                    fun change(work: () -> Unit) {
                        if (changing) return
                        changing = true
                        scope.launch {
                            val ok = withContext(NonCancellable + Dispatchers.Default) { runCatching(work).isSuccess }
                            // The list says how it went; only a failure needs words.
                            if (!ok) notice = tr("ERROR") to tr("That didn't work: the backups are as they were. Is the storage full?")
                            read()
                            changing = false
                        }
                    }
                    LaunchedEffect(game) { read() }
                    val backups = files
                    if (backups == null || (backups.isEmpty() && !hasSave)) {
                        OptionConfirm(tr("RESTORE BACKUP"),
                            if (backups == null) "…" else tr("No backups of this game's save yet"),
                            tr("CLOSE"), m, onConfirm = { restorePath = null }, onDismiss = { restorePath = null }, cancelLabel = null)
                    } else {
                        LibraryBackupsDialog(backups, hasSave, m, small, LibraryBackupActions(
                            restore = { backup ->
                                saveImports.begin(game)?.let { pick ->
                                    restorePath = null
                                    scope.launch {
                                        val bytes = withContext(Dispatchers.Default) {
                                            runCatching { GameSaves.readPicked(FileSystem.SYSTEM.source(backup.source)) }.getOrNull()
                                        }
                                        finishSaveRead(pick, SaveImportFlow.Read(bytes), backup.name ?: backup.source.name)
                                    }
                                }
                            },
                            keep = { from, name -> change { iosKeepBackup(save, from?.source, name) } },
                            rename = { from, name -> change { iosRenameBackup(save, from.source, name) } },
                            delete = { from -> change { iosDeleteBackup(save, from.source) } },
                        ), onDismiss = { restorePath = null })
                    }
                }
                if (choosingEditSave) {
                    IosSaveEditorPicker(paths, ::label,
                        onPick = { choosingEditSave = false; editingSave = it },
                        onClose = { choosingEditSave = false })
                }
                LaunchedEffect(saveImports.importing) {
                    val picked = saveImports.importing ?: return@LaunchedEffect
                    val result = withContext(NonCancellable + Dispatchers.Default) {
                        runCatching { PokeDaisyHost.loadSave(picked.target, picked.bytes) }
                            .getOrElse { tr("Can't write the save") }
                    }
                    if (saveImports.finished(picked)) {
                        notice = tr("LOAD SAVE") to (result ?: tr("Save loaded"))
                        refreshGames()
                    }
                }
                saveImports.pending?.let { picked ->
                    val currentExists = remember(picked) { RomPicker.savePathFor(picked.target).toPath().isFile }
                    val backup = "saves/${iosRomTitle(picked.target)}.backup-*.sav".takeIf { currentExists }
                    val size = GameInfoDetails.sizeLabel(picked.bytes.size.toLong())
                    LibraryLoadSaveDialog(label(picked.target), "${picked.fileName} ($size)", backup, m, half = picked.half,
                        onConfirm = { saveImports.confirm(picked) }, onDismiss = { saveImports.dismiss(picked) })
                }
                LibraryIntroModals(
                    state = intros,
                    prefs = iosPreferences,
                    blocked = setup != null || customizeWizard != null || notice != null || updates.offer != null || coverPickerFor != null || deleting != null ||
                        infoPath != null || renaming != null || choosingAdd || choosingSaveGame || exportChoices != null || restorePath != null,
                    m = m,
                    small = small,
                    onOpenUrl = ::openUrl,
                    onCustomize = ::openCustomize,
                    onCrashReports = { IosCrashReports.setEnabled(iosPreferences, true) },
                )
                // Before the one-time windows: it blocks them, so two never open together.
                updates.offer?.takeIf { setup == null && customizeWizard == null && notice == null }?.let { version ->
                    OptionConfirm(
                        tr("UPDATE AVAILABLE"),
                        tr("PokeDaisy {0} is out - you have {1}.", version, appVersion) + "\n" +
                            tr("Update it in AltStore or SideStore, or get the file from its release page."),
                        tr("RELEASE PAGE"), m,
                        onConfirm = { updates.offer = null; openUrl("https://pokedaisy.com/releases/v$version/") },
                        onDismiss = { updates.offer = null },
                        cancelLabel = tr("LATER"),
                    )
                }
                notice?.let { (title, message) ->
                    OptionConfirm(title, message, tr("OK"), m, onConfirm = { notice = null }, onDismiss = { notice = null }, cancelLabel = null)
                }
            }
        }
    }

    private fun hideRom(romPath: String) {
        iosPreferences.hiddenRoms = iosPreferences.hiddenRoms + key(romPath)
        hiddenRevision++
        notice = tr("HIDE") to tr("Hidden - show it again in Settings > Hidden games")
    }

    private fun savePickedCover(romPath: String, icon: SharedSteamGridDbClient.Icon, scope: kotlinx.coroutines.CoroutineScope) {
        if (coverSaving) return
        coverSaving = true
        coverError = null
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                val out = coverPathFor(romPath)
                SharedSteamGridDbClient.download(icon.url, out)
            }
            coverSaving = false
            if (ok) {
                iosPreferences.setRomCoverManual(key(romPath), true)
                iosPreferences.setRomCoverSource(key(romPath), null)
                coverPickerFor = null
                coverRevision++
            } else {
                coverError = tr("Couldn't download that cover")
            }
        }
    }

    private fun resetCover(romPath: String, scope: kotlinx.coroutines.CoroutineScope) {
        val fileName = key(romPath)
        iosPreferences.setRomCoverManual(fileName, false)
        iosPreferences.setRomCoverSource(fileName, null)
        runCatching { coverPathFor(romPath).delete() }
        coverRevision++
        scope.launch {
            val status = withContext(Dispatchers.IO) {
                SharedCoverArtSync.fetchOne(romPath.toPath(), coverPathFor(romPath), iosPreferences, replace = false)
            }
            if (status == SharedCoverArtSync.Status.FETCHED || status == SharedCoverArtSync.Status.REPLACED) {
                coverRevision++
            }
        }
    }

    private fun startCoverSync(scope: kotlinx.coroutines.CoroutineScope, replace: Boolean) {
        coverSync.start(
            scope = scope,
            roms = paths.map { it.toPath() },
            coversDir = coversDir,
            prefs = iosPreferences,
            labelOf = { label(it.toString()) },
            replace = replace,
            onFinished = { coverRevision++ },
        )
    }

    private fun iosAppPrefsMap(): Map<String, Any?> {
        val bundleId = NSBundle.mainBundle.bundleIdentifier ?: return emptyMap()
        val domain = defaults.persistentDomainForName(bundleId) ?: return emptyMap()
        return buildMap {
            for ((k, v) in domain) {
                val key = k as? String ?: continue
                when (v) {
                    is Boolean, is Int, is Long, is Float, is String -> put(key, v)
                    is Double -> put(key, v.toFloat())
                    is NSNumber -> {
                        val objCType = v.objCType?.toKString()
                        when (objCType) {
                            "c", "B" -> put(key, v.boolValue)
                            "f", "d" -> put(key, v.floatValue)
                            "q", "Q" -> put(key, v.longValue)
                            else -> put(key, v.intValue)
                        }
                    }
                }
            }
        }
    }

    private fun suggestedSettingsFileName(): String {
        val cal = NSCalendar.currentCalendar
        val comps = cal.components(NSCalendarUnitYear or NSCalendarUnitMonth or NSCalendarUnitDay, fromDate = NSDate())
        return SettingsBackup.fileName(comps.year.toInt(), comps.month.toInt(), comps.day.toInt())
    }

    private fun exportSettingsFile(scope: kotlinx.coroutines.CoroutineScope) {
        settingsFileMessage = null
        settingsFileBusy = true
        scope.launch {
            val tmpPath = withContext(Dispatchers.IO) {
                runCatching {
                    val text = SettingsFileStore.exportText(
                        allPrefs = iosAppPrefsMap(),
                        controlsDir = RomPicker.bindingsDir.toPath(),
                        filesDir = appFilesDir(),
                        appVersion = appVersion,
                    )
                    val out = (NSTemporaryDirectory().toPath()) / suggestedSettingsFileName()
                    out.writeTextAtomically(text)
                    out.toString()
                }.getOrNull()
            }
            settingsFileBusy = false
            if (tmpPath == null) {
                settingsFileMessage = tr("Can't write the file")
                return@launch
            }
            val presented = RomPicker.exportFile(host, tmpPath) { ok ->
                runCatching { tmpPath.toPath().delete() }
                settingsFileMessage = if (ok) tr("Settings exported") else null
            }
            if (!presented) {
                runCatching { tmpPath.toPath().delete() }
                settingsFileMessage = tr("Can't write the file")
            }
        }
    }

    private fun pickSettingsImport() {
        settingsFileMessage = null
        RomPicker.pickData(host) { picked ->
            if (picked != null) pendingSettingsImportPath = picked
        }
    }

    private fun importSettingsFile(path: String, scope: kotlinx.coroutines.CoroutineScope) {
        settingsFileBusy = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                val p = path.toPath()
                val text = runCatching {
                    if (p.length > SettingsBackup.MAX_BYTES) null else p.readText()
                }.getOrNull() ?: return@withContext SettingsFileStore.Imported.Refused(tr("Can't read that file"))
                val store = DefaultsPreferenceStore(defaults)
                val currentKeys = iosAppPrefsMap().keys
                SettingsFileStore.importText(
                    text = text,
                    currentKeys = currentKeys,
                    controlsDir = RomPicker.bindingsDir.toPath(),
                    filesDir = appFilesDir(),
                    folderExists = { it.toPath().isDirectory },
                    commitPrefs = { edits ->
                        store.write(edits)
                        defaults.synchronize()
                        true
                    },
                )
            }
            settingsFileBusy = false
            when (result) {
                is SettingsFileStore.Imported.Done -> {
                    prefs.reload()
                    L10n.apply(iosPreferences.appLanguage, null)
                    com.pokedaisy.app.companion.ui.theme.loadTheme()
                    hiddenRevision++
                    coverRevision++
                    settingsFileMessage = tr("Imported {0} setting(s) and {1} file(s)", result.settings, result.files)
                }
                is SettingsFileStore.Imported.Refused -> settingsFileMessage = result.message
            }
        }
    }

    private fun addGames() {
        val known = paths.map(::key).toSet()
        PokeDaisyHost.addGames(host) { added ->
            prefs.recordAdded(added.map(::key).filter { it !in known })
            if (added.isNotEmpty()) showImportedGames() else refreshGames()
        }
    }

    private fun showImportedGames() {
        refreshGames()
        library.search("")
        prefs.setView(LibraryView.ALL)
        if (setup == null) library.selectSection(LibrarySection.GAMES)
    }

    private fun playGame(path: String) {
        if (saveImports.importing != null || launchingLabel != null) return
        launchingLabel = label(path)
        prefs.recordPlay(key(path))
        play(path)
    }

    private fun patchDisplayPath(path: Path): String =
        if (path.name == "roms") "PokeDaisy/roms" else "PokeDaisy/roms/${path.name}"

    private fun pickPatch() {
        RomPicker.pickData(host) { picked ->
            if (picked != null) {
                IosRomPatches.start(
                    flow = patches,
                    picked = picked.toPath(),
                    games = PokeDaisyHost::games,
                    outputDir = RomPicker.romsDir.toPath(),
                    labelOf = ::label,
                )
            }
        }
    }

    private fun pickGameKit() {
        RomPicker.pickData(host) { picked ->
            if (picked != null) IosGameKits.importPicked(gameKits, picked.toPath())
        }
    }

    private fun onGameKitsChanged() {
        supportCache = emptyMap()
        gameKits.refresh()
        refreshGames()
    }

    private fun pickSave(rom: String, scope: kotlinx.coroutines.CoroutineScope) {
        val pick = saveImports.begin(rom) ?: return
        RomPicker.pickSave(host) { picked ->
            if (picked == null) saveImports.cancel(pick)
            else {
                // The picker's copy is only there during this call; what the bytes are is worked out off the main thread.
                val bytes = runCatching { GameSaves.readPicked(FileSystem.SYSTEM.source(picked.toPath())) }.getOrNull()
                scope.launch {
                    val read = withContext(Dispatchers.Default) {
                        runCatching { SaveImportFlow.read(RomIdentityReader.forPath(rom.toPath()), bytes, GameSaves.MAX_BYTES) }
                            .getOrElse { SaveImportFlow.Read(bytes) }
                    }
                    finishSaveRead(pick, read, picked.substringAfterLast('/'))
                }
            }
        }
    }

    private fun finishSaveRead(pick: SaveImportFlow.Request<String>, read: SaveImportFlow.Read, name: String) {
        val problem = saveImports.ready(pick, read, name) ?: return
        val message = when (problem.failure) {
            SaveImportFlow.Failure.UNREADABLE -> tr("Couldn't read {0}", name)
            SaveImportFlow.Failure.OTHER_GAME -> tr("That isn't a save of this game")
            SaveImportFlow.Failure.TOO_LARGE -> tr("{0} is too big for a save file. Another emulator's save state can't be loaded: save inside the game there, then pick that save.", problem.fileName)
        }
        notice = tr("LOAD SAVE") to message
    }

    private fun exportSave(rom: String, scope: kotlinx.coroutines.CoroutineScope) {
        if (exportingSave || saveImports.importing != null) return
        exportingSave = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                PokeDaisyHost.stageSaveForExport(rom, NSTemporaryDirectory().toPath())
            }
            exportingSave = false
            fun say(message: String) { notice = tr("EXPORT SAVE") to message }
            when (result) {
                is GameSaves.ExportFileResult.Failed -> say(result.reason)
                is GameSaves.ExportFileResult.Ready -> {
                    // The staged copy goes once the picker is done with it, or at once if it never opened.
                    val discard = { runCatching { result.file.delete() } }
                    val presented = RomPicker.exportFile(host, result.file.toString()) { ok ->
                        discard()
                        if (ok) say(tr("Save exported"))
                    }
                    if (!presented) { discard(); say(tr("Can't export the save")) }
                }
            }
        }
    }

    private fun disableResume(): Boolean = runCatching {
        val directory = RomPicker.statesDir.toPath()
        FileSystem.SYSTEM.list(directory).filter { it.isDirectory }.forEach { StateResume.startFresh(StateFiles(it)) }
        true
    }.getOrElse {
        notice = tr("RESUME GAMES") to tr("Couldn't update resume data. Keep an in-game save too.")
        false
    }
}
