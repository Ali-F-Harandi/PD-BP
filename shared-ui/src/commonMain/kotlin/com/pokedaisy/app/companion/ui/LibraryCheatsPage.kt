package com.pokedaisy.app.companion.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.pokedaisy.app.Prefs
import com.pokedaisy.app.cheats.CheatStore
import com.pokedaisy.app.companion.GameCheats
import com.pokedaisy.app.companion.data.RomIdentityReader
import com.pokedaisy.app.companion.data.romCrc32
import com.pokedaisy.app.companion.i18n.tk
import com.pokedaisy.app.companion.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.Path
import okio.Path.Companion.toPath

/**
 * Shared pre-launch per-game CHEATS editor (opened from a game's library menu or Settings > CHEATS).
 * Manages master switch, game selector, code toggles, ADD CODE, IMPORT FILE, and REMOVE.
 */
@Composable
fun LibraryCheatsPage(
    games: List<String>,
    initialGame: String?,
    label: (String) -> String,
    filesDir: Path,
    prefs: Prefs,
    m: GbaTextMetrics,
    small: GbaTextMetrics,
    onPickImportFile: ((onPicked: (String?) -> Unit) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    var selectedGame by remember(initialGame) {
        mutableStateOf(initialGame?.takeIf { it in games } ?: games.firstOrNull())
    }
    var pickingGame by remember { mutableStateOf(false) }
    var addingCode by remember { mutableStateOf(false) }
    var removeMode by remember { mutableStateOf(false) }
    var removingIndex by remember { mutableStateOf<Int?>(null) }
    var removingAll by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<Pair<String, String>?>(null) }
    var revision by remember { mutableIntStateOf(0) }

    var crc by remember { mutableStateOf<String?>(null) }
    var isDs by remember { mutableStateOf(false) }
    var session by remember { mutableStateOf<GameCheats?>(null) }

    LaunchedEffect(selectedGame) {
        crc = null
        session = null
        removeMode = false
        val path = selectedGame ?: return@LaunchedEffect
        val okioPath = path.toPath()
        val computedCrc = withContext(Dispatchers.IO) {
            runCatching { romCrc32(okioPath).toString(16).padStart(8, '0') }.getOrNull()
        }
        val ds = withContext(Dispatchers.IO) { runCatching { RomIdentityReader.forPath(okioPath).isNds() }.getOrDefault(false) }
        crc = computedCrc
        isDs = ds
        session = computedCrc?.let { c ->
            withContext(Dispatchers.IO) {
                GameCheats(
                    supported = true,
                    openStore = { CheatStore.forCrc(filesDir, c) },
                    enabled = { false },
                    submit = {},
                    ds = ds,
                ).also { it.start() }
            }
        }
        revision++
    }

    @Suppress("UNUSED_EXPRESSION") revision
    val cheatList = session?.list.orEmpty()

    if (addingCode) {
        CompanionBackHandler { addingCode = false }
        CheatAddForm(
            m, small, ds = isDs, nextNumber = cheatList.size + 1,
            onCancel = { addingCode = false },
            onAdd = { cheat ->
                session?.add(cheat)
                revision++
                addingCode = false
            },
            modifier = modifier.fillMaxSize(),
        )
        return
    }

    fun onOff(on: Boolean) = if (on) tk("ON") else tk("OFF")
    val master = prefs.cheatsEnabled
    val ready = selectedGame != null && crc != null && session != null

    val rows = buildList {
        add(
            SettingRow(tk("CHEATS"), onOff(master), subtitle = "GameShark, Action Replay and CodeBreaker codes") {
                prefs.cheatsEnabled = !master
                revision++
            },
        )
        add(
            SettingRow(tk("GAME"), selectedGame?.let(label) ?: tk("NONE")) {
                if (games.isNotEmpty()) pickingGame = true
            },
        )
        add(groupTitle(tk("CODES")))
        when {
            selectedGame == null -> add(SettingRow(tk("NO GAMES IN THE LIBRARY"), null, enabled = false) {})
            crc == null -> add(SettingRow(tk("LOADING…"), null, enabled = false) {})
            cheatList.isEmpty() -> add(SettingRow(tk("NO CHEATS FOR THIS GAME"), null, enabled = false) {})
            else -> cheatList.forEachIndexed { i, c ->
                if (removeMode) {
                    add(cheatRow(c.name, tk("REMOVE")) { removingIndex = i })
                } else {
                    add(
                        cheatRow(c.name, onOff(c.enabled), enabled = master) {
                            session?.setEnabled(i, !c.enabled)
                            revision++
                        },
                    )
                }
            }
        }
    }

    Column(modifier.fillMaxSize()) {
        OptionListWindow(m, Modifier.fillMaxWidth()) {
            GbaText(
                tr("A cheat can break a save, so the save is backed up every time a game starts (RESTORE BACKUP in its library menu). Achievements pause while a cheat is on."),
                OptionColors.muted, OptionColors.mutedShadow, small, maxLines = Int.MAX_VALUE,
                modifier = Modifier.padding(horizontal = m.u * 4),
            )
        }
        Spacer(Modifier.height(m.u * 4))
        OptionListWindow(m, Modifier.fillMaxWidth().weight(1f)) {
            GroupedRows(rows, m, cursor = -1, onClick = { rows[it].onClick() })
        }
        Spacer(Modifier.height(m.u * 4))
        Row(horizontalArrangement = Arrangement.spacedBy(m.u * 4)) {
            OptionButton(tk("ADD CODE"), m, emphasis = true, enabled = ready, onClick = { removeMode = false; addingCode = true })
            if (onPickImportFile != null) {
                OptionButton(tk("IMPORT FILE"), m, enabled = ready, onClick = {
                    val activeSession = session ?: return@OptionButton
                    onPickImportFile { picked ->
                        if (picked != null) {
                            scope.launch {
                                val result = withContext(Dispatchers.IO) { activeSession.import(picked) }
                                revision++
                                notice = cheatImportNotice(result)
                            }
                        }
                    }
                })
            }
            Spacer(Modifier.weight(1f))
            if (cheatList.isNotEmpty()) {
                if (removeMode) OptionButton(tk("REMOVE ALL"), m, onClick = { removingAll = true })
                OptionButton(if (removeMode) tk("DONE") else tk("REMOVE"), m, onClick = { removeMode = !removeMode })
            }
        }
    }

    if (pickingGame && games.isNotEmpty()) {
        OptionSelector(
            title = tr("GAME"),
            options = games,
            selected = selectedGame ?: games.first(),
            label = label,
            m = m,
            onPick = { picked -> selectedGame = picked; pickingGame = false },
            onDismiss = { pickingGame = false },
        )
    }

    removingIndex?.let { idx ->
        val cheat = cheatList.getOrNull(idx)
        if (cheat != null) {
            OptionConfirm(
                title = tr("REMOVE CHEAT?"),
                message = cheat.name,
                confirmLabel = tr("REMOVE"),
                m = m,
                onConfirm = {
                    session?.remove(idx)
                    removingIndex = null
                    if (session?.list.isNullOrEmpty()) removeMode = false
                    revision++
                },
                onDismiss = { removingIndex = null },
            )
        } else {
            removingIndex = null
        }
    }

    if (removingAll) RemoveAllCheatsConfirm(cheatList.size, m, onDismiss = { removingAll = false }) {
        session?.removeAll()
        removingAll = false
        removeMode = false
        revision++
    }

    notice?.let { (title, message) ->
        OptionConfirm(title, message, tr("OK"), m, onConfirm = { notice = null }, onDismiss = { notice = null }, cancelLabel = null)
    }
}

/** REMOVE ALL's question, on every cheat list. */
@Composable
fun RemoveAllCheatsConfirm(count: Int, m: GbaTextMetrics, onDismiss: () -> Unit, onConfirm: () -> Unit) = OptionConfirm(
    title = tk("REMOVE ALL CHEATS?"),
    message = removeAllCheatsText(count),
    confirmLabel = tk("REMOVE ALL"),
    m = m,
    onConfirm = onConfirm,
    onDismiss = onDismiss,
)

internal fun removeAllCheatsText(count: Int) = tr("Every code of this game ({0}) is removed.", count)
