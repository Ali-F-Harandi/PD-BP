package com.pokedaisy.app.ios

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pokedaisy.app.SaveEditFiles
import com.pokedaisy.app.companion.data.save.MissingTradeRoute
import com.pokedaisy.app.companion.data.save.MonRef
import com.pokedaisy.app.companion.data.save.SaveLibrary
import com.pokedaisy.app.companion.data.save.TradeSide
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.CompanionBackHandler
import com.pokedaisy.app.companion.ui.GbaText
import com.pokedaisy.app.companion.ui.MissingView
import com.pokedaisy.app.companion.ui.OptionColors
import com.pokedaisy.app.companion.ui.OptionConfirm
import com.pokedaisy.app.companion.ui.OptionListWindow
import com.pokedaisy.app.companion.ui.OptionOverlay
import com.pokedaisy.app.companion.ui.OptionSelector
import com.pokedaisy.app.companion.ui.OptionTitleWindow
import com.pokedaisy.app.companion.ui.PcBoxesScreen
import com.pokedaisy.app.companion.ui.PcBoxesState
import com.pokedaisy.app.companion.ui.SaveEditorText
import com.pokedaisy.app.companion.ui.GIFT_CARD_BYTES
import com.pokedaisy.app.companion.ui.openCard
import com.pokedaisy.app.companion.ui.rememberGbaTextMetrics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.Path.Companion.toPath

@Composable
internal fun IosSaveEditorPicker(paths: List<String>, label: (String) -> String, onPick: (String) -> Unit, onClose: () -> Unit) {
    val m = rememberGbaTextMetrics()
    var choices by remember(paths) { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(paths) {
        choices = withContext(Dispatchers.Default) {
            editableIosGames(paths)
        }
    }
    val games = choices
    if (games.isNullOrEmpty()) {
        val message = if (games == null) tr("LOADING…")
            else tr("SAVE EDITOR needs one of the main Game Boy, GBA or DS games, Red to Black 2 and White 2, saved once in the game.")
        OptionConfirm(tr("SAVE EDITOR"), message, tr("CLOSE"), m, onConfirm = onClose, onDismiss = onClose, cancelLabel = null)
    } else {
        OptionSelector(tr("SAVE EDITOR"), games, games.first(), label, m, onPick = onPick, onDismiss = onClose)
    }
}

/** The start of the file at [path], no longer than a Wonder Card can be; null when it can't be read. */
private fun readCardFile(path: String): ByteArray? = runCatching {
    okio.FileSystem.SYSTEM.read(path.toPath()) { request(GIFT_CARD_BYTES.toLong()); readByteArray(minOf(buffer.size, GIFT_CARD_BYTES.toLong())) }
}.getOrNull()

private class OpenedSave(val source: IosSaveFile.Ready, val state: PcBoxesState)

@Composable
internal fun IosSaveEditor(
    path: String, title: String, paths: List<String>, label: (String) -> String, onClose: () -> Unit, onSaved: () -> Unit,
    onTrade: (IosTradeRequest) -> Unit,
    onPalPark: (IosPalParkRequest) -> Unit = {},
    onPokeTransfer: (IosPokeTransferRequest) -> Unit = {},
    initialPick: MonRef? = null,
    initialExpected: IosMonIdentity? = null,
) = SaveEditorText {
    val m = rememberGbaTextMetrics()
    var generation by remember(path) { mutableIntStateOf(0) }
    var opened by remember(path) { mutableStateOf<OpenedSave?>(null) }
    var openError by remember(path) { mutableStateOf<String?>(null) }
    var notice by remember(path) { mutableStateOf<String?>(null) }
    var saving by remember(path) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(path, generation) {
        when (val result = withContext(Dispatchers.Default) { readIosSave(path, title) }) {
            is IosSaveFile.Ready -> {
                val state = PcBoxesState(result.editor())
                if (generation == 0) applyPreselectedEditorPick(state, initialPick, initialExpected)
                opened = OpenedSave(result, state)
            }
            is IosSaveFile.Failed -> {
                opened = null
                openError = result.message
            }
        }
    }

    val edit = opened
    if (edit == null) {
        Box(Modifier.fillMaxSize()) {
            val message = openError ?: tr("LOADING…")
            OptionConfirm(tr("SAVE EDITOR"), message, tr("CLOSE"), m, onConfirm = onClose, onDismiss = onClose, cancelLabel = null)
        }
    } else {
        val state = edit.state
        var dexSources by remember(state) { mutableStateOf<List<String>>(emptyList()) }
        fun loadMissing() {
            if (saving) return
            val target = if (state.changed) {
                val bytes = runCatching { state.editor.build() }.getOrNull() ?: return
                val reparsed = edit.source.reparse(bytes) ?: return
                TradeSide(title, reparsed, edit.source.gameCode)
            } else edit.source.tradeSide(title)
            val loading = MissingView(null, emptyList())
            state.missing = loading
            val titles = paths.associateWith(label)
            scope.launch {
                val missing = withContext(Dispatchers.Default) {
                    val candidates = iosMissingCandidates(paths, path, edit.source.gen)
                    SaveLibrary.missing(target, candidates, { candidate ->
                        val save = readIosSave(candidate, titles.getValue(candidate)) as? IosSaveFile.Ready
                        if (save == null || save.path == edit.source.path) null else candidate to save
                    }, { (candidate, save) -> save.tradeSide(titles.getValue(candidate)) })
                }
                if (state.missing === loading) {
                    dexSources = missing.sources.map { it.first }
                    state.missing = MissingView(missing.entries, missing.sides)
                }
            }
        }
        fun saveChanges() {
            if (saving) return
            val bytes = runCatching { state.editor.build() }.getOrNull()
            if (bytes == null) {
                notice = tr("Can't write the save")
                return
            }
            saving = true
            scope.launch {
                val result = withContext(NonCancellable + Dispatchers.Default) {
                    runCatching {
                        val states = iosStateFiles(edit.source.stateKey)
                        commitIosSaveEdit(edit.source.path, states, edit.source.bytes, bytes)
                    }.getOrElse { SaveEditFiles.Result.Failed(tr("Can't write the save")) }
                }
                saving = false
                when (result) {
                    is SaveEditFiles.Result.Written -> {
                        opened = null
                        generation++
                        notice = tr("Saved. The previous save is in {0}", result.backup.parent?.name ?: "pokedaisy-backups")
                        onSaved()
                    }
                    is SaveEditFiles.Result.Failed -> notice = result.reason
                }
            }
        }
        CompanionBackHandler { if (!saving) state.back(onClose) }
        PcBoxesScreen(state, title, m, onBack = onClose, saving = saving, icons = edit.source.icons, sprites = edit.source.sprites,
            onTrade = { onTrade(IosTradeRequest(first = path)) },
            onMissing = ::loadMissing,
            onGet = { selected ->
                val identity = IosMonIdentity.of(selected.mon)
                when (val route = MissingTradeRoute.resolve(selected, dexSources, state.changed, supportsTransfers = true)) {
                    MissingTradeRoute.SaveChangesFirst -> {
                        state.missing = null
                        state.notice = tr("Save your changes first, then bring it over")
                    }
                    is MissingTradeRoute.Trade -> onTrade(
                        IosTradeRequest(
                            first = path, second = route.partner,
                            firstPick = route.firstPick, firstExpected = identity.takeIf { route.firstPick != null },
                            secondPick = route.secondPick, secondExpected = identity.takeIf { route.secondPick != null },
                        ),
                    )
                    is MissingTradeRoute.PalPark -> onPalPark(
                        IosPalParkRequest(gba = route.source, ds = path, pick = route.pick, expected = identity),
                    )
                    is MissingTradeRoute.PokeTransfer -> onPokeTransfer(
                        IosPokeTransferRequest(gen4 = route.source, gen5 = path, pick = route.pick, expected = identity),
                    )
                    null -> Unit
                }
            },
            onSave = ::saveChanges,
            // MEMORY LINK: the library's Black / White games with a save.
            linkSources = {
                scanIosSaveCandidates(paths, allowed = setOf(IosSaveGen.GEN5)).map { it.path }.filter(::isIosBlackWhite).map { p ->
                    com.pokedaisy.app.companion.ui.LinkSource(label(p)) {
                        when (val save = readIosSave(p, label(p))) {
                            is IosSaveFile.Ready -> (save.editor() as com.pokedaisy.app.companion.data.save.Gen5SaveEditor).file
                            is IosSaveFile.Failed -> throw com.pokedaisy.app.companion.data.save.SaveEditRefused(save.message)
                        }
                    }
                }
            },
            onAddCard = {
                val from = platform.UIKit.UIApplication.sharedApplication.keyWindow?.rootViewController
                if (!saving && from != null) com.pokedaisy.app.game.RomPicker.pickData(from) { picked ->
                    // Null is also a cancelled pick: nothing to say then.
                    if (picked != null) state.openCard(readCardFile(picked))
                }
            },
        )
    }
    IosSaveWriteStatus(tr("SAVE EDITOR"), saving, notice, clearNotice = { notice = null })
}

@Composable
internal fun IosSaveWriteStatus(title: String, saving: Boolean, notice: String?, clearNotice: () -> Unit) {
    val m = rememberGbaTextMetrics()
    if (saving) {
        OptionOverlay({}, Modifier.widthIn(max = 480.dp)) {
            Column {
                OptionTitleWindow(title, m)
                OptionListWindow(m, Modifier.fillMaxWidth()) {
                    GbaText(tr("SAVING…"), OptionColors.label, OptionColors.labelShadow, m, Modifier.padding(16.dp))
                }
            }
        }
    } else if (notice != null) {
        OptionConfirm(title, notice, tr("OK"), m, onConfirm = clearNotice, onDismiss = clearNotice, cancelLabel = null)
    }
}
