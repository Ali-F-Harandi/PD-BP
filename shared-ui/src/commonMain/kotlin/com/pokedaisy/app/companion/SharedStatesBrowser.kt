package com.pokedaisy.app.companion

import com.pokedaisy.app.companion.data.StateFiles
import com.pokedaisy.app.companion.data.isDirectory
import com.pokedaisy.app.companion.data.isFile
import com.pokedaisy.app.companion.data.lastModified
import com.pokedaisy.app.companion.data.length
import com.pokedaisy.app.companion.data.listFiles
import com.pokedaisy.app.companion.data.readText
import okio.FileSystem
import okio.Path
import okio.SYSTEM

/**
 * Shared save-state browser over [okio.Path] (used by both Android's Settings > FOLDERS > SAVE STATES
 * and iOS's Settings > SAVE STATES). Every game's states live in `<root>/<crc32>/`, optionally named
 * by `name.txt` or matched against the library's ROM CRCs. Blocking — call off the UI thread.
 */
object SharedStatesBrowser {
    const val RESUME = -1
    const val RETRY = -2
    const val SLOT_MIN = 0
    const val SLOT_MAX = 9
    const val NAME_FILE = "name.txt"
    private val GAME_DIR = Regex("[0-9a-f]{8}")

    fun isGameDir(name: String): Boolean = GAME_DIR.matches(name)

    data class StateEntry(
        val slot: Int,
        val file: Path,
        val thumb: Path?,
        val savedAt: Long,
        val bytes: Long,
    )

    data class GameStates(
        val key: String,
        val dir: Path,
        val name: String?,
        val romPath: String?,
        val states: List<StateEntry>,
        val bytes: Long,
    ) {
        val newest: Long get() = states.maxOfOrNull { it.savedAt } ?: 0L
        val cover: Path? get() = states.filter { it.thumb != null }.maxByOrNull { it.savedAt }?.thumb
    }

    /** Every game folder in [root] holding at least one state, newest first. */
    fun list(
        root: Path,
        libraryByKey: Map<String, String>,
        label: (String) -> String,
    ): List<GameStates> = root.listFiles()
        .filter { it.isDirectory && isGameDir(it.name) }
        .mapNotNull { dir ->
            val states = statesIn(dir)
            if (states.isEmpty()) return@mapNotNull null
            val rom = libraryByKey[dir.name]
            val note = runCatching { (dir / NAME_FILE).takeIf { it.isFile }?.readText()?.trim() }.getOrNull()
            GameStates(
                key = dir.name,
                dir = dir,
                name = rom?.let(label) ?: note?.takeIf { it.isNotEmpty() },
                romPath = rom,
                states = states,
                bytes = dirSize(dir),
            )
        }
        .sortedByDescending { it.newest }

    /** [dir]'s states: resume, slots 0..9, and boss retry, each with its PNG thumbnail when present. */
    fun statesIn(dir: Path): List<StateEntry> {
        fun entry(slot: Int, name: String): StateEntry? {
            val f = dir / name
            if (!f.isFile || f.length == 0L) return null
            return StateEntry(slot, f, (dir / "$name.png").takeIf { it.isFile }, f.lastModified, f.length)
        }
        return listOfNotNull(entry(RESUME, "resume")) +
            (SLOT_MIN..SLOT_MAX).mapNotNull { entry(it, "ss$it") } +
            listOfNotNull(entry(RETRY, "battle_retry"))
    }

    /** Deletes [state] along with its picture, companion copy, and sidecars (leaving slot undo copies). */
    fun delete(
        game: GameStates,
        state: StateEntry,
        sidecars: List<String> = listOf(StateFiles.ACHIEVEMENT_PROGRESS_SUFFIX),
    ) {
        StateFiles(game.dir, sidecars).removeState(state.file)
    }

    /** Deletes every state of [game] (its whole folder). */
    fun deleteGame(game: GameStates) {
        runCatching { FileSystem.SYSTEM.deleteRecursively(game.dir) }
    }

    private fun dirSize(dir: Path): Long {
        var total = 0L
        for (child in dir.listFiles()) {
            total += if (child.isDirectory) dirSize(child) else child.length
        }
        return total
    }
}
