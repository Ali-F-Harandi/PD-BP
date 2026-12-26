package com.pokedaisy.app.ios

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.pokedaisy.app.companion.data.save.BoxSlot
import com.pokedaisy.app.companion.data.save.MonRef
import com.pokedaisy.app.companion.data.save.SaveLibrary
import com.pokedaisy.app.companion.data.save.VaultSide
import com.pokedaisy.app.companion.i18n.tr
import com.pokedaisy.app.companion.ui.CollectionScreen
import com.pokedaisy.app.companion.ui.CollectionState
import com.pokedaisy.app.companion.ui.OptionConfirm
import com.pokedaisy.app.companion.ui.SaveEditorText
import com.pokedaisy.app.companion.ui.dexIcons
import com.pokedaisy.app.companion.ui.rememberGbaTextMetrics
import com.pokedaisy.app.companion.ui.vaultIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private class CollectedGame(val path: String, val label: String, val save: IosSaveFile.Ready)

@Composable
internal fun IosSaveCollection(
    paths: List<String>, label: (String) -> String, state: CollectionState, onClose: () -> Unit,
    onOpen: (String, MonRef, IosMonIdentity) -> Unit,
    onTrade: (String, MonRef, IosMonIdentity) -> Unit,
    onPalPark: (String, BoxSlot, IosMonIdentity) -> Unit = { _, _, _ -> },
    onVault: (BoxSlot) -> Unit = {},
) = SaveEditorText {
    val m = rememberGbaTextMetrics()
    var games by remember(state) { mutableStateOf<List<CollectedGame>>(emptyList()) }
    val withVault = remember { IosVault.enabled }
    var error by remember(state) { mutableStateOf<String?>(null) }
    LaunchedEffect(paths, state) {
        state.sides = null
        val titles = paths.associateWith(label)
        val collection = withContext(Dispatchers.Default) {
            if (!recoverIosSaveTrades()) return@withContext null
            SaveLibrary.collection(editableIosGames(paths), { path ->
                val name = titles.getValue(path)
                (readIosSave(path, name) as? IosSaveFile.Ready)?.let { CollectedGame(path, name, it) }
            }, { it.save.tradeSide(it.label) })
        }
        if (collection == null) {
            error = iosSaveTradeRecoveryError()
        } else {
            error = null
            games = collection.sources
            // After the saves: reading them finishes a change to both that was interrupted.
            val book = if (withVault) withContext(Dispatchers.Default) { IosVault.peek() } else null
            state.hideMissing = iosPreferences.hidesSpoilersAnywhere()
            state.load(collection.sides, collection.items, book)
        }
    }
    // Whose sprites the Vault's Pokémon and LIVING DEX's missing ones take.
    val from = remember(games) {
        if (!withVault) emptyList() else games.mapNotNull { g ->
            g.save.icons?.let { VaultSide.of(g.save.editor(), g.label, g.save.gameCode) to it }
        }
    }
    CollectionScreen(state, m, onClose, onVault = if (withVault) onVault else null, livingDex = withVault,
        keptIcons = remember(from) { if (from.isEmpty()) null else vaultIcons(from) },
        shadows = remember(from) { if (from.isEmpty()) null else dexIcons(from) },
        icons = { games.getOrNull(it)?.save?.icons },
        onOpen = { item -> games.getOrNull(item.source)?.let { onOpen(it.path, item.at, IosMonIdentity.of(item.mon)) } },
        onTrade = { item -> games.getOrNull(item.source)?.let { onTrade(it.path, item.at, IosMonIdentity.of(item.mon)) } },
        onPalPark = { item ->
            games.getOrNull(item.source)?.let { game ->
                (item.at as? MonRef.Pc)?.at?.let { slot -> onPalPark(game.path, slot, IosMonIdentity.of(item.mon)) }
            }
        },
    )
    error?.let {
        OptionConfirm(tr("COLLECTION"), it, tr("CLOSE"), m, onConfirm = onClose, onDismiss = onClose, cancelLabel = null)
    }
}
