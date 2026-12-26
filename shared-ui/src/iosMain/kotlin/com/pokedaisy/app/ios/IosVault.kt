package com.pokedaisy.app.ios

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.ClosedSaveEdits
import com.pokedaisy.app.SaveEditFiles
import com.pokedaisy.app.SaveTradeJournal
import com.pokedaisy.app.VaultFiles
import com.pokedaisy.app.companion.data.isFile
import com.pokedaisy.app.companion.data.length
import com.pokedaisy.app.companion.data.localNow
import com.pokedaisy.app.companion.data.readBytes
import com.pokedaisy.app.companion.data.save.BoxSlot
import com.pokedaisy.app.companion.data.save.Gen4GameData
import com.pokedaisy.app.companion.data.save.RETAIL
import com.pokedaisy.app.companion.data.save.VaultBook
import com.pokedaisy.app.companion.data.save.VaultDesk
import com.pokedaisy.app.companion.data.save.VaultSide
import com.pokedaisy.app.companion.data.writeBytes
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.AppBackdrop
import com.pokedaisy.app.companion.ui.CompanionBackHandler
import com.pokedaisy.app.companion.ui.GbaText
import com.pokedaisy.app.companion.ui.OptionColors
import com.pokedaisy.app.companion.ui.RockingPokeBall
import com.pokedaisy.app.companion.ui.SaveEditorText
import com.pokedaisy.app.companion.ui.ToolHeader
import com.pokedaisy.app.companion.ui.VaultGame
import com.pokedaisy.app.companion.ui.VaultProblem
import com.pokedaisy.app.companion.ui.VaultProblemScreen
import com.pokedaisy.app.companion.ui.VaultScreen
import com.pokedaisy.app.companion.ui.VaultState
import com.pokedaisy.app.companion.ui.dexIcons
import com.pokedaisy.app.companion.ui.rememberGbaTextMetrics
import com.pokedaisy.app.companion.ui.vaultIcons
import com.pokedaisy.app.game.RomPicker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.SYSTEM
import platform.Foundation.NSBundle
import platform.Foundation.NSTemporaryDirectory
import platform.UIKit.UIViewController

/**
 * Where the Vault lives on an iPhone or iPad: a folder of its own beside the saves, which Files shows and a device backup
 * takes along. There's no folder outside the app to move it to, so EXPORT is what outlives an uninstall.
 */
internal object IosVault {
    /** THE VAULT is off until its beta, as Android's `FeatureFlags.vault`: on with the Xcode build setting
     * `POKEDAISY_FEATURE_VAULT=YES`, or a `features/vault` file in the app's files folder. */
    val enabled: Boolean
        get() = (NSBundle.mainBundle.objectForInfoDictionaryKey("PokeDaisyFeatureVault") as? String).equals("YES", ignoreCase = true) ||
            FileSystem.SYSTEM.exists(appFilesDir() / "features" / "vault")

    fun dir(): Path = RomPicker.savesDir.toPath(normalize = true).parent!! / "pokedaisy-vault"
    fun files(dir: Path = dir()) = VaultFiles(dir, ::writeSyncedIos)

    /** The Vault as it is, an interrupted change finished or undone first. Null when that can't be done yet. Off the main thread. */
    fun open(): Pair<VaultFiles, VaultFiles.Opened>? {
        if (!recoverIosSaveTrades()) return null
        val files = files()
        // The folder's path changes with the app's container, so the setting only says there was one.
        val opened = files.open(known = iosPreferences.vaultDir != null)
        if (opened is VaultFiles.Opened.Ready && iosPreferences.vaultDir == null) iosPreferences.vaultDir = MADE
        return files to opened
    }

    /** To look at only: nothing made, mended or copied. */
    fun peek(): VaultBook? = runCatching {
        val file = files().file
        if (!file.isFile || file.length > VaultBook.MAX_BYTES) null else (VaultBook.parse(file.readBytes()) as? VaultBook.Parsed.Ok)?.book
    }.getOrNull()

    private const val MADE = "app"
}

private class IosVaultPage(val files: VaultFiles, val opened: VaultFiles.Opened.Ready, val state: VaultState) {
    /** The games beside this Vault as they were read for it: the bytes a write expects to still find. */
    val inUse = HashMap<String, IosSaveFile.Ready>()
}

private sealed interface IosVaultView {
    data object Loading : IosVaultView
    class Ready(val page: IosVaultPage) : IosVaultView
    class Problem(val why: VaultProblem, val files: VaultFiles) : IosVaultView
    class Message(val text: String) : IosVaultView
}

/** TOOLS > VAULT ([VaultScreen]) over the library at [paths]. [at]: opened with the Pokémon there picked. */
@Composable
internal fun IosVaultScreen(
    host: UIViewController, paths: List<String>, label: (String) -> String, at: BoxSlot?, onClose: () -> Unit, onSaved: () -> Unit,
) = SaveEditorText {
    val m = rememberGbaTextMetrics()
    val scope = rememberCoroutineScope()
    var generation by remember { mutableIntStateOf(0) }
    var view by remember { mutableStateOf<IosVaultView>(IosVaultView.Loading) }
    var before by remember { mutableStateOf<VaultState?>(null) }
    var said by remember { mutableStateOf<String?>(null) }
    // By save file: its ROM (the key the page knows it by), and what was read of it.
    val roms = remember { mutableStateMapOf<String, String>() }
    val icons = remember { mutableStateMapOf<String, com.pokedaisy.app.companion.ui.MonIconLoader>() }
    var gen4 by remember { mutableStateOf<Gen4GameData?>(null) }
    val titles = remember(paths) { paths.associateWith(label) }

    fun side(key: String, save: IosSaveFile.Ready) = VaultSide.of(save.editor(), titles.getValue(roms.getValue(key)), save.gameCode)
    fun learn(save: IosSaveFile.Ready, key: String) {
        save.icons?.let { icons[key] = it }
        // The step from a GBA or Gen 4 game to Black and White is made with a retail Gen 4 cart's data.
        if (gen4 == null && save is IosSaveFile.Ready.Gen4 && save.game.family == RETAIL) gen4 = save.game
    }

    LaunchedEffect(generation) {
        view = IosVaultView.Loading
        val from = before
        val o = withContext(Dispatchers.Default) { runCatching { IosVault.open() }.getOrNull() }
        val next = when (val v = o?.second) {
            null -> IosVaultView.Message(ClosedSaveEdits.recoveryError())
            is VaultFiles.Opened.Ready -> IosVaultView.Ready(IosVaultPage(o.first, v, VaultState(VaultDesk(v.bytes)).also { s ->
                s.place = o.first.file.parent!!.name
                s.goesWithApp = true
                s.hasFolders = false
                s.gen4 = { gen4 }
                s.hideMissing = iosPreferences.hidesSpoilersAnywhere()
                s.games = from?.games
                s.boxVault = from?.boxVault?.coerceAtMost(v.book.boxes.lastIndex) ?: v.book.openingBox(iosPreferences.vaultBox)
                if (generation == 0 && at != null && v.book.stored(at) != null) s.goTo(at)
                s.notice = if (v.restored) tr("The Vault's file was damaged or gone, so this is its newest copy") else said
            }))
            VaultFiles.Opened.Missing -> IosVaultView.Problem(VaultProblem.MISSING, o.first)
            VaultFiles.Opened.Damaged -> IosVaultView.Problem(VaultProblem.DAMAGED, o.first)
            VaultFiles.Opened.Newer -> IosVaultView.Problem(VaultProblem.NEWER, o.first)
            VaultFiles.Opened.NoAccess -> IosVaultView.Problem(VaultProblem.NO_ACCESS, o.first)
        }
        view = next
        val page = (next as? IosVaultView.Ready)?.page ?: return@LaunchedEffect
        val s = page.state
        // The game that was beside it, then every other: where a Pokémon could go, which save has it, and the sprites.
        val candidates = withContext(Dispatchers.Default) {
            scanIosSaveCandidates(paths, allowed = IosSaveGen.entries.toSet())
        }
        for (c in candidates) roms[c.savePath.toString()] = c.path
        s.games = candidates.map { VaultGame(it.savePath.toString(), titles.getValue(it.path)) }
        suspend fun read(key: String): IosSaveFile.Ready? {
            val rom = roms[key] ?: return null
            return withContext(Dispatchers.Default) { readIosSave(rom, titles.getValue(rom)) } as? IosSaveFile.Ready
        }
        from?.gameKey?.let { key ->
            read(key)?.takeIf { s.gameKey == null }?.let { save ->
                learn(save, key)
                page.inUse[key] = save
                s.show(key, side(key, save))
                s.boxGame = from.boxGame
                s.notice = said
            }
        }
        val sides = LinkedHashMap<String, VaultSide>()
        for (c in candidates) {
            ensureActive()
            val key = c.savePath.toString()
            val save = page.inUse[key] ?: read(key) ?: continue
            learn(save, key)
            sides[key] = side(key, save)
        }
        s.savesRead(sides)
    }

    fun openGame(page: IosVaultPage, key: String) {
        val s = page.state
        s.desk.game(key)?.let { s.show(key, it); return }
        if (s.desk.changedGames.size >= VaultDesk.MAX_GAMES) { s.notice = tr("Save first: that's as many games as one save takes"); return }
        val rom = roms[key] ?: return
        s.opening = true
        scope.launch {
            val save = withContext(Dispatchers.Default) { readIosSave(rom, titles.getValue(rom)) }
            s.opening = false
            when (save) {
                is IosSaveFile.Ready -> { learn(save, key); page.inUse[key] = save; s.show(key, side(key, save)) }
                is IosSaveFile.Failed -> s.notice = save.message
            }
        }
    }

    fun save(page: IosVaultPage) {
        val s = page.state
        if (s.saving) return
        s.saving = true
        scope.launch {
            val result = withContext(NonCancellable + Dispatchers.Default) {
                runCatching {
                    commitIosVault(page.files, page.opened, s.desk.book, s.desk.changedGames.map { (key, side) ->
                        val o = page.inUse.getValue(key)
                        SaveTradeJournal.Side(SaveEditFiles.Edit(o.path, o.bytes, side.editor.build()), o.stateKey)
                    })
                }.getOrElse { SaveEditFiles.Result.Failed(tr("Can't write the save")) }
            }
            s.saving = false
            when (result) {
                is SaveEditFiles.Result.Written -> { before = s; said = tr("Saved"); generation++; onSaved() }
                is SaveEditFiles.Result.Failed -> s.notice = result.reason
            }
        }
    }

    fun export(page: IosVaultPage) {
        scope.launch {
            val staged = NSTemporaryDirectory().toPath() / "pokedaisy-${localNow().date}.${VaultFiles.EXTENSION}"
            val ready = withContext(Dispatchers.Default) { runCatching { staged.writeBytes(page.opened.bytes) }.isSuccess }
            val discard = { runCatching { FileSystem.SYSTEM.delete(staged) } }
            val shown = ready && RomPicker.exportFile(host, staged.toString()) { ok ->
                discard()
                if (ok) page.state.notice = tr("The Vault is exported")
            }
            if (!shown) { discard(); page.state.notice = tr("Can't write that file") }
        }
    }

    fun import(page: IosVaultPage) = IosFileImports.pick(host, before = {}, read = { path ->
        // Longer than any Vault: read as no Vault at all.
        if (path.length > VaultBook.MAX_BYTES) ByteArray(0) else path.readBytes()
    }) { bytes -> bytes?.let(page.state::import) }

    when (val v = view) {
        is IosVaultView.Ready -> {
            val s = v.page.state
            DisposableEffect(v.page) { onDispose { iosPreferences.vaultBox = s.boxVault } }
            CompanionBackHandler { if (!s.saving) s.back(onClose) }
            val from = remember(v.page, s.saves, s.gameKey, icons.size) {
                (s.saves.orEmpty() + listOfNotNull(s.gameKey?.let { k -> s.game?.let { k to it } })).mapNotNull { (key, side) -> icons[key]?.let { side to it } }
            }
            VaultScreen(
                s, m, onBack = onClose, onSave = { save(v.page) }, onGame = { openGame(v.page, it) },
                gameIcons = s.gameKey?.let { icons[it] },
                icons = remember(from) { if (from.isEmpty()) null else vaultIcons(from) },
                onExport = { export(v.page) }, onImport = { import(v.page) },
                shadows = remember(from) { if (from.isEmpty()) null else dexIcons(from) },
            )
        }
        is IosVaultView.Problem -> {
            CompanionBackHandler { onClose() }
            VaultProblemScreen(
                v.why, v.files.file.parent!!.name, m, onBack = onClose, onRetry = { generation++ }, onFolder = null, onAccess = null,
                onStartOver = {
                    scope.launch(Dispatchers.Default) {
                        runCatching { v.files.startOver() }
                        withContext(Dispatchers.Main) { generation++ }
                    }
                },
            )
        }
        is IosVaultView.Message, IosVaultView.Loading -> {
            CompanionBackHandler { onClose() }
            Box(Modifier.fillMaxSize()) {
                AppBackdrop()
                Column(Modifier.fillMaxSize().padding(16.dp)) {
                    ToolHeader(tk("VAULT"), "VAULT", m, onBack = onClose)
                    Spacer(Modifier.height(m.u * 4))
                    if (v is IosVaultView.Message) GbaText(v.text, OptionColors.onBackdrop, OptionColors.onBackdropShadow, m, maxLines = Int.MAX_VALUE)
                    else RockingPokeBall(Modifier.size(m.lineHeight * 1.6f))
                }
            }
        }
    }
}
