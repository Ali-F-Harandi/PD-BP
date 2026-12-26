package com.pokedaisy.app.companion

import com.pokedaisy.app.companion.data.CatchIndex
import kotlinx.coroutines.flow.StateFlow
import okio.Path
import kotlin.concurrent.Volatile

/** One of the player's games for the DEX's ALL MY GAMES: its name in the library and its [CatchIndex] file. */
data class CatchGame(val title: String, val file: Path, /** The file is there: the game was read. */ val read: Boolean)

/** [reading]: games being read now, or waiting for it. */
data class CatchGamesState(
    val games: List<CatchGame> = emptyList(), val reading: Int = 0,
    /** The host can't read a game that isn't running (iOS): one is added when its DEX is opened. */
    val whenPlayed: Boolean = false,
)

/** The host's library, read for its wild Pokémon. */
interface CatchGameSource {
    val state: StateFlow<CatchGamesState>
    /** The page is open: lists the games and reads those that weren't yet, where the host can. */
    fun open()
    fun close()
    /** The running game's own ([make] on any thread but the UI's), kept in its file if it has none. */
    fun record(make: () -> CatchIndex?)
}

object CatchGames {
    /** Set while a game runs, by the hosts that have a library to look in; null = no ALL MY GAMES. */
    @Volatile var source: CatchGameSource? = null
}
