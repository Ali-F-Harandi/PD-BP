package com.pokedaisy.app.companion

import com.pokedaisy.app.Hotkeys
import kotlinx.atomicfu.atomic
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pokedaisy.app.companion.data.*
import com.pokedaisy.app.companion.i18n.tr
import okio.Path

/**
 * What LOAD STATE says when slot [index] didn't load: an empty slot, a state another DS core made ([madeOn] = its name:
 * states don't cross cores), or one that's there and can't be read. "Nothing to load" beside the slot's own picture had
 * a player think the state was lost (Discord, 1.7.3-beta.1).
 */
fun stateLoadFailedText(index: Int, hasState: Boolean, madeOn: String? = null): String = when {
    !hasState -> tr("Slot {0}: nothing to load", index)
    madeOn != null -> tr("Slot {0} was saved with {1}: pick it in DS CORE to load it", index, madeOn)
    else -> tr("Slot {0} couldn't be loaded", index)
}

/** Shared slot actions. The host serializes [onCore] between frames, and backs up battery data in [beforeLoad]. */
class StateSlotController(
    val files: StateFiles,
    private val onCore: (() -> Boolean) -> Boolean,
    private val write: (Path) -> Boolean,
    private val read: (Path) -> Boolean,
    private val beforeLoad: () -> Unit,
    private val thumbnail: () -> ByteArray? = { null },
    private val snapshot: () -> ByteArray? = { null },
    private val loaded: (Path) -> Unit = {},
    private val failed: (String) -> Unit = {},
    initialIndex: Int = 0,
    private val selected: (Int) -> Unit = {},
    private val completed: (Hotkeys.Action, Int, Boolean) -> Unit = { _, _, _ -> },
    private val allowed: (Hotkeys.Action?) -> Boolean = { true },
    /** The state's copy of the battery save is the save file's (UNDO TURN loads only such a state); null = not checked. */
    private val matchesSave: (Path) -> Boolean = { true },
) : StateSlots {
    private val closed = atomic(false)
    fun close() { closed.value = true }
    override var currentIndex by mutableStateOf(initialIndex.coerceIn(0, 9))
        private set

    override fun list(): List<StateSlots.Slot> = if (closed.value) emptyList() else (0..9).map { i ->
        val state = files.stateFile(i)
        val thumb = files.thumbFile(i)
        StateSlots.Slot(i, files.exists(i), state.lastModified,
            thumb.takeIf { it.isFile }?.toString(), thumb.lastModified)
    }

    override fun requestSave(index: Int) {
        if (!select(index)) return
        perform(tr("Slot {0}: save failed", index), Hotkeys.Action.SAVE_STATE) {
            files.saveSlot(index, write, thumbnail(), snapshot())
        }
    }

    override fun requestLoad(index: Int) {
        if (!select(index)) return
        perform(stateLoadFailedText(index, files.exists(index)), Hotkeys.Action.LOAD_STATE) {
            loadWithUndo(files.stateFile(index))
        }
    }

    /** The trainer's start is separate from all interactive slots and their save backups. */
    fun captureRetry(): Boolean = runCatching {
        !closed.value && onCore { !closed.value && files.writeState(files.retryFile, write, snapshot = snapshot()) }
    }.getOrDefault(false)

    fun loadRetry() = perform(tr("Can't go back to that battle"), Hotkeys.Action.LOAD_STATE, index = -1) {
        loadWithUndo(files.retryFile)
    }

    /** UNDO TURN: the turn state [i] of the battle going on ([StateFiles.turnFile]). [direct]: the caller is already
     * between frames on the core's thread, and no state transaction is wanted around it (iOS's resets the camera). */
    fun captureTurn(i: Int, direct: Boolean = false): Boolean = runCatching {
        val capture = { !closed.value && files.writeState(files.turnFile(i), write) }
        if (direct) capture() else onCore(capture)
    }.getOrDefault(false)

    /** UNDO TURN: loads turn state [i] (with UNDO LOAD's copy, like any load); [done] says whether it loaded. A state
     * whose save differs from the save file's is refused, so the save is never written back. */
    fun loadTurn(i: Int, done: (Boolean) -> Unit) {
        if (closed.value || !allowed(Hotkeys.Action.LOAD_STATE)) { done(false); return }
        val source = files.turnFile(i)
        val ok = runCatching {
            onCore { !closed.value && matchesSave(source) && loadWithUndo(source) }
        }.getOrDefault(false)
        if (closed.value) return
        if (!ok) failed(tr("Can't undo that turn"))
        done(ok)
    }

    private fun loadWithUndo(source: Path): Boolean {
        if (!source.isFile || source.length <= 0L) return false
        beforeLoad()
        // Refuse the load if its undo snapshot couldn't be made.
        if (!files.writeState(files.undoLoadFile, write, snapshot = snapshot())) return false
        return load(source)
    }

    override fun requestDelete(index: Int) {
        if (index !in 0..9) return
        perform(tr("Couldn't delete slot {0}", index)) { files.deleteSlot(index); true }
    }

    override fun requestUndoSave() = perform(tr("Nothing to undo"), Hotkeys.Action.UNDO_SAVE) { files.undoSave(currentIndex) }

    override fun requestUndoLoad() = perform(tr("Nothing to undo"), Hotkeys.Action.UNDO_LOAD) {
        if (!files.undoLoadFile.isFile) return@perform false
        beforeLoad()
        load(files.undoLoadFile)
    }

    private fun load(path: Path): Boolean {
        if (!read(path)) return false
        if (!closed.value) loaded(path)
        return true
    }

    /** Change the current slot without writing or loading a state. */
    fun select(index: Int): Boolean {
        if (closed.value || index !in 0..9) return false
        currentIndex = index
        selected(index)
        return true
    }

    private fun perform(message: String, kind: Hotkeys.Action? = null, index: Int = currentIndex, action: () -> Boolean) {
        if (closed.value || !allowed(kind)) return
        val ok = runCatching { onCore { !closed.value && action() } }.getOrDefault(false)
        if (closed.value) return
        if (!ok) failed(message)
        if (kind != null) completed(kind, index, ok)
    }
}
