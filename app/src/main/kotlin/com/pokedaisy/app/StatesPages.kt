package com.pokedaisy.app

import androidx.compose.runtime.Composable
import com.pokedaisy.app.companion.SharedStatesBrowser
import com.pokedaisy.app.companion.ui.GbaTextMetrics
import com.pokedaisy.app.companion.ui.SharedSettingsFilePage
import com.pokedaisy.app.companion.ui.SharedSettingsFileText
import com.pokedaisy.app.companion.ui.SharedStatePreview
import com.pokedaisy.app.companion.ui.SharedStatesFolderPage
import com.pokedaisy.app.companion.ui.SharedStatesGamePage
import com.pokedaisy.app.companion.ui.SharedStatesModel
import com.pokedaisy.app.companion.ui.sharedStateLabel
import java.io.File
import okio.Path.Companion.toOkioPath

/** A state's name on the SAVE STATES pages. */
internal fun stateLabel(slot: Int): String = sharedStateLabel(slot)

/** What the SAVE STATES page shows: the folder in use and every game's states in it. */
internal data class StatesModel(
    val root: File,
    val custom: Boolean,
    /** Null while listing. */
    val games: List<StatesBrowser.Game>?,
    /** "12 / 40" while states move to another folder. */
    val moving: String? = null,
)

private fun StatesBrowser.State.toShared() = SharedStatesBrowser.StateEntry(
    slot = slot,
    file = file.toOkioPath(),
    thumb = thumb?.toOkioPath(),
    savedAt = savedAt,
    bytes = bytes,
)

private fun StatesBrowser.Game.toShared() = SharedStatesBrowser.GameStates(
    key = key,
    dir = dir.toOkioPath(),
    name = name,
    romPath = rom?.absolutePath,
    states = states.map { it.toShared() },
    bytes = bytes,
)

/** SAVE STATES: delegates to shared [SharedStatesFolderPage]. */
@Composable
internal fun StatesFolderPage(
    model: StatesModel,
    tick: Int,
    m: GbaTextMetrics,
    small: GbaTextMetrics,
    onChangeFolder: () -> Unit,
    onUseDefault: () -> Unit,
    onCopyPath: () -> Unit,
    onOpenGame: (StatesBrowser.Game) -> Unit,
) {
    val byKey = model.games?.associateBy { it.key }.orEmpty()
    SharedStatesFolderPage(
        model = SharedStatesModel(
            rootDisplay = shortPath(model.root.absolutePath),
            custom = model.custom,
            games = model.games?.map { it.toShared() },
            moving = model.moving,
        ),
        tick = tick,
        m = m,
        small = small,
        onChangeFolder = onChangeFolder,
        onUseDefault = onUseDefault,
        onCopyPath = onCopyPath,
        onOpenGame = { g -> byKey[g.key]?.let(onOpenGame) },
    )
}

/** One game's states: delegates to shared [SharedStatesGamePage]. */
@Composable
internal fun StatesGamePage(
    game: StatesBrowser.Game,
    tick: Int,
    m: GbaTextMetrics,
    small: GbaTextMetrics,
    onOpen: (StatesBrowser.State) -> Unit,
    onDeleteAll: () -> Unit,
) {
    val bySlot = game.states.associateBy { it.slot }
    SharedStatesGamePage(
        game = game.toShared(),
        dirDisplay = shortPath(game.dir.absolutePath),
        tick = tick,
        m = m,
        small = small,
        onOpen = { s -> bySlot[s.slot]?.let(onOpen) },
        onDeleteAll = onDeleteAll,
    )
}

/** A state's picture large, with DELETE: delegates to shared [SharedStatePreview]. */
@Composable
internal fun StatePreview(
    game: StatesBrowser.Game,
    state: StatesBrowser.State,
    tick: Int,
    m: GbaTextMetrics,
    small: GbaTextMetrics,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) = SharedStatePreview(game.toShared(), state.toShared(), tick, m, small, onDelete, onDismiss)

/** SETTINGS FILE: delegates to shared [SharedSettingsFilePage]. */
@Composable
internal fun SettingsFilePage(
    m: GbaTextMetrics,
    small: GbaTextMetrics,
    busy: Boolean,
    message: String?,
    onExport: () -> Unit,
    onImport: () -> Unit,
) = SharedSettingsFilePage(m, small, busy, message, onExport, onImport)

/** What a settings file holds and leaves out: delegates to shared [SharedSettingsFileText]. */
@Composable
internal fun SettingsFileText(small: GbaTextMetrics) = SharedSettingsFileText(small)
