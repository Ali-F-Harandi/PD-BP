package com.pokedaisy.app.ios

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.pokedaisy.app.SaveEditFiles
import com.pokedaisy.app.SaveTradeJournal
import com.pokedaisy.app.companion.data.save.MonRef
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.CompanionBackHandler
import com.pokedaisy.app.companion.ui.OptionConfirm
import com.pokedaisy.app.companion.ui.OptionSelector
import com.pokedaisy.app.companion.ui.SaveEditorText
import com.pokedaisy.app.companion.ui.TradeScreen
import com.pokedaisy.app.companion.ui.TradeState
import com.pokedaisy.app.companion.ui.rememberGbaTextMetrics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class IosTradeRequest(
    val first: String? = null, val second: String? = null,
    val firstPick: MonRef? = null, val firstExpected: IosMonIdentity? = null,
    val secondPick: MonRef? = null, val secondExpected: IosMonIdentity? = null,
)

private class OpenTrade(val a: IosSaveFile.Ready, val b: IosSaveFile.Ready, val state: TradeState)

@Composable
internal fun IosSaveTrade(
    paths: List<String>, request: IosTradeRequest, title: (String) -> String, onClose: () -> Unit, onSaved: () -> Unit,
) = SaveEditorText {
    val m = rememberGbaTextMetrics()
    val scope = rememberCoroutineScope()
    var candidates by remember(paths) { mutableStateOf<List<IosSaveCandidate>?>(null) }
    var from by remember(request) { mutableStateOf(request.first) }
    var to by remember(request) { mutableStateOf(request.second) }
    var open by remember { mutableStateOf<OpenTrade?>(null) }
    var saving by remember(request) { mutableStateOf(false) }
    var reload by remember(request) { mutableIntStateOf(0) }
    var notice by remember(request) { mutableStateOf<String?>(null) }

    LaunchedEffect(paths) {
        candidates = withContext(Dispatchers.Default) { scanIosSaveCandidates(paths) }
    }

    fun chooseAgain() {
        to = null
        open = null
    }

    val source = from
    val partner = to
    LaunchedEffect(source, partner, reload) {
        if (source == null || partner == null) return@LaunchedEffect
        val aName = title(source)
        val bName = title(partner)
        val (a, b) = withContext(Dispatchers.Default) {
            readIosSave(source, aName) to readIosSave(partner, bName)
        }
        if (a is IosSaveFile.Ready && b is IosSaveFile.Ready && a.path != b.path && a.gen == b.gen) {
            val state = TradeState(a.tradeSide(aName), b.tradeSide(bName))
            if (reload == 0) {
                applyPreselectedTradePicks(
                    state,
                    request.firstPick, request.firstExpected,
                    request.secondPick, request.secondExpected,
                )
            }
            open = OpenTrade(a, b, state)
        } else {
            notice = (a as? IosSaveFile.Failed)?.message ?: (b as? IosSaveFile.Failed)?.message
                ?: if (a is IosSaveFile.Ready && b is IosSaveFile.Ready && a.gen != b.gen)
                    tr("No other game here has a save the save editor can read")
                else tr("Both games use the same save file")
            chooseAgain()
        }
    }

    val trade = open
    if (trade != null) {
        CompanionBackHandler { if (!saving) trade.state.back(onClose) }
        TradeScreen(trade.state, m, onBack = onClose, saving = saving, iconsA = trade.a.icons, iconsB = trade.b.icons, onSave = {
            if (!saving) {
                val edits = runCatching {
                    fun side(source: IosSaveFile.Ready, updated: ByteArray) =
                        SaveTradeJournal.Side(SaveEditFiles.Edit(source.path, source.bytes, updated), source.stateKey)
                    side(trade.a, trade.state.a.editor.build()) to side(trade.b, trade.state.b.editor.build())
                }.getOrNull()
                if (edits == null) {
                    notice = tr("Can't write the save")
                } else {
                    saving = true
                    scope.launch {
                        val result = withContext(NonCancellable + Dispatchers.Default) {
                            runCatching { commitIosSaveTrade(edits.first, edits.second) }
                                .getOrElse { SaveEditFiles.Result.Failed(tr("Can't write the save")) }
                        }
                        saving = false
                        when (result) {
                            is SaveEditFiles.Result.Written -> {
                                notice = tr("Saved. The previous save is in {0}", result.backup.parent?.name ?: "pokedaisy-backups")
                                open = null
                                reload++
                                onSaved()
                            }
                            is SaveEditFiles.Result.Failed -> notice = result.reason
                        }
                    }
                }
            }
        })
    } else {
        val games = candidates
        val choices = when {
            games == null -> emptyList()
            source == null -> if (games.size < 2) emptyList() else games.map { it.path }
            else -> iosTradePartners(games, source).map { it.path }
        }
        if (games == null || partner != null || choices.isEmpty()) {
            val message = when {
                games == null || partner != null -> tr("LOADING…")
                source == null -> tr("TRADE SAVES needs two games with a save it can read, each saved once in the game: FireRed, LeafGreen, Emerald, Ruby and Sapphire trade with each other, Diamond, Pearl, Platinum, HeartGold and SoulSilver with each other, Black, White, Black 2 and White 2 with each other.")
                else -> tr("No other game here has a save the save editor can read")
            }
            val close: () -> Unit = when {
                partner != null -> ({ chooseAgain() })
                source != null && request.first == null -> ({ from = null })
                else -> onClose
            }
            OptionConfirm(tr("TRADE SAVES"), message, tr("CLOSE"), m,
                onConfirm = close, onDismiss = close, cancelLabel = null)
        } else {
            OptionSelector(if (source == null) tr("TRADE FROM") else tr("TRADE WITH"), choices, choices.first(), title, m,
                onPick = { if (source == null) from = it else to = it },
                onDismiss = { if (source == null || request.first != null) onClose() else from = null })
        }
    }
    IosSaveWriteStatus(tr("TRADE SAVES"), saving, notice, clearNotice = { notice = null })
}
