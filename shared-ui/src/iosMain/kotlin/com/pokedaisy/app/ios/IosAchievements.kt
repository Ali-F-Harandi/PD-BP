package com.pokedaisy.app.ios

import com.pokedaisy.app.achievements.RaSession
import com.pokedaisy.app.companion.data.RomIdentityReader
import com.pokedaisy.app.core.PkApiCore
import com.pokedaisy.app.game.IosRaClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okio.Path
import platform.UIKit.UIDevice

internal object IosAchievements {
    val session = RaSession(IosRaClient, { iosPreferences }, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate))

    /** The RetroArch version the User-Agent reports, matching the Android host. */
    private const val RETROARCH_VERSION = "1.22.2"

    fun start() {
        // [PD-BP] every request to retroachievements.org identifies as RetroArch, like the Android host.
        session.init("RetroArch/$RETROARCH_VERSION (iOS ${UIDevice.currentDevice.systemVersion})")
    }

    fun hashFor(rom: Path): String? = RomIdentityReader.forPath(rom).raHash()

    /** RetroAchievements console ID (`RC_CONSOLE_GBA = 5`, `RC_CONSOLE_GAMEBOY = 4`, `RC_CONSOLE_GAMEBOY_COLOR = 6`, `RC_CONSOLE_NINTENDO_DS = 18`). */
    fun consoleFor(rom: Path): Int = RomIdentityReader.forPath(rom).raConsole()

    /** The RetroArch-on-iOS core clause for the game's system, appended to the User-Agent while it runs. */
    private fun coreUserAgent(rom: Path): String = when (consoleFor(rom)) {
        18 -> "melonds_libretro_ios/1.1"
        else -> "mgba_libretro_ios/0.10.5"
    }

    fun attach(rom: Path, restoredProgress: ByteArray?, track: Boolean) {
        val hash = lazy(LazyThreadSafetyMode.NONE) { if (track) hashFor(rom) else null }
        session.onCoreStarted({ hash.value }, restoredProgress, coreUserAgent(rom))
    }

    fun unload() = session.onCoreStopping()

    fun detach() {
        session.onCoreStopped()
        session.setCheatsActive(false)
        session.setExpShareActive(false)
        session.setAlwaysCatchActive(false)
        session.setMirageIslandActive(false)
        session.setShinyOddsActive(false)
        session.setFlightAnywhere(false)
    }

    fun writeState(path: Path): Boolean {
        if (!PkApiCore.saveState(path.toString())) return false
        session.writeProgressForState(path)
        return true
    }
}
