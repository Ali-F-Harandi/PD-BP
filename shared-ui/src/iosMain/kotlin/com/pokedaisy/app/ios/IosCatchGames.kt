package com.pokedaisy.app.ios

import com.pokedaisy.app.companion.CatchGame
import com.pokedaisy.app.companion.CatchGameSource
import com.pokedaisy.app.companion.CatchGamesState
import com.pokedaisy.app.companion.data.CatchFiles
import com.pokedaisy.app.companion.data.CatchIndex
import com.pokedaisy.app.companion.LibraryPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.SYSTEM
import platform.Foundation.NSUserDefaults

/**
 * The library for the DEX's ALL MY GAMES while [running] plays. iOS has no second process to read the others in (the
 * decoders keep the game they read in globals), so a game is added when its own DEX is opened.
 */
internal class IosCatchGames(private val running: String) : CatchGameSource {
    override val state = MutableStateFlow(CatchGamesState(whenPlayed = true))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val dir = appFilesDir() / CatchFiles.FOLDER

    private fun fileOf(path: String): Path {
        val about = FileSystem.SYSTEM.metadataOrNull(path.toPath())
        // By name: the app's folder has another path after an update.
        return CatchFiles.file(dir, path.substringAfterLast('/'), about?.size ?: 0, about?.lastModifiedAtMillis ?: 0, IosDiagnostics.buildNumber.toString())
    }

    override fun open() {
        scope.launch {
            runCatching {
                // The library's own names, read only.
                val names = LibraryPreferences({ NSUserDefaults.standardUserDefaults.stringForKey("library_preferences") }, {})
                val files = PokeDaisyHost.games().associateWith(::fileOf)
                CatchFiles.prune(dir, files.values.toSet())
                state.value = CatchGamesState(files.map { (path, f) ->
                    CatchGame(names.displayName(path.substringAfterLast('/'), iosRomTitle(path)), f, CatchFiles.read(f))
                }, whenPlayed = true)
            }
        }
    }

    override fun close() {}

    override fun record(make: () -> CatchIndex?) {
        scope.launch {
            runCatching {
                val file = fileOf(running)
                if (!CatchFiles.read(file)) make()?.let { CatchFiles.write(file, it) }
            }
        }
    }
}
