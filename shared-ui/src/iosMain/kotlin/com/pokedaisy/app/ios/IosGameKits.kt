package com.pokedaisy.app.ios

import com.pokedaisy.app.Prefs
import com.pokedaisy.app.companion.kits.GameKit
import com.pokedaisy.app.companion.kits.GameKitStore
import com.pokedaisy.app.companion.kits.KitError
import com.pokedaisy.app.companion.kits.OfficialKitUpdater
import com.pokedaisy.app.companion.ui.GameKitsHost
import com.pokedaisy.app.companion.ui.GameKitsPage
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okio.Path
import platform.Foundation.NSBundle
import platform.Foundation.NSDate
import platform.Foundation.timeIntervalSince1970

/**
 * Thin iOS host for [GameKitStore], [OfficialKitUpdater], and [GameKitsPage].
 * Keeps `.pdkit` files under `Application Support/PokeDaisy/kits/` and syncs official kits via Ktor.
 */
internal object IosGameKits {
    @Volatile private var syncing = false
    private val http by lazy { HttpClient { install(HttpTimeout) { connectTimeoutMillis = 10_000 } } }

    fun dir(filesDir: Path = appFilesDir()): Path = filesDir / "kits"

    val appVersion: String
        get() = NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String ?: "dev"

    fun load(filesDir: Path = appFilesDir()) {
        runCatching {
            GameKitStore.loadRegistry(
                enabled = true,
                dir = dir(filesDir),
                offIds = iosPreferences.gameKitsOff,
                appVersion = appVersion,
            )
        }
    }

    fun list(filesDir: Path = appFilesDir()): List<GameKitStore.Stored> =
        GameKitStore.list(dir(filesDir), iosPreferences.gameKitsOff, appVersion)

    fun add(files: Map<String, ByteArray>, filesDir: Path = appFilesDir()): GameKit {
        val kit = GameKitStore.add(dir(filesDir), files, iosPreferences.gameKitsOff, appVersion)
        load(filesDir)
        return kit
    }

    fun delete(id: String, filesDir: Path = appFilesDir()) {
        GameKitStore.delete(dir(filesDir), id)
        iosPreferences.gameKitsOff = iosPreferences.gameKitsOff - id
        load(filesDir)
    }

    fun setOff(id: String, off: Boolean, filesDir: Path = appFilesDir()) {
        iosPreferences.gameKitsOff = if (off) iosPreferences.gameKitsOff + id else iosPreferences.gameKitsOff - id
        load(filesDir)
    }

    fun host(pick: () -> Unit, onChanged: () -> Unit): GameKitsHost = object : GameKitsHost {
        override val prefs: Prefs get() = iosPreferences
        override val appVersion: String get() = IosGameKits.appVersion
        override fun list(): List<GameKitStore.Stored> = IosGameKits.list()
        override fun add(files: Map<String, ByteArray>): GameKit = IosGameKits.add(files).also { onChanged() }
        override fun delete(id: String) { IosGameKits.delete(id); onChanged() }
        override fun setOff(id: String, off: Boolean) { IosGameKits.setOff(id, off); onChanged() }
        override fun pick() = pick()
        override fun fetch(url: String, maxBytes: Int): ByteArray = fetchBytes(url, maxBytes)
        override fun getOfficial(id: String): GameKit = OfficialKitUpdater.getOne(
            id = id, appVersion = appVersion, onAdd = { add(it) }, onDelete = { delete(it) }, fetch = ::fetchBytes,
        ).also { onChanged() }
        override fun nowMillis(): Long = IosGameKits.nowMillis()
    }

    fun importPicked(page: GameKitsPage, path: Path) {
        page.read { GameKitStore.unzipFile(path) }
    }

    fun syncIfDue(onChanged: () -> Unit) {
        if (!iosPreferences.officialKitsAuto || syncing) return
        val now = nowMillis()
        if (now - iosPreferences.officialKitsCheckedAt < OfficialKitUpdater.EVERY_MS) return
        syncing = true
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val changed = OfficialKitUpdater.sync(
                    dir = dir(),
                    appVersion = appVersion,
                    offIds = { iosPreferences.gameKitsOff },
                    onAdd = { add(it) },
                    onDelete = { delete(it) },
                    fetch = ::fetchBytes,
                )
                iosPreferences.officialKitsCheckedAt = nowMillis()
                if (changed) withContext(Dispatchers.Main) { onChanged() }
            } catch (_: Exception) {
                // Offline or transient failure: leave kept kits untouched and retry next launch.
            } finally {
                syncing = false
            }
        }
    }

    private fun fetchBytes(url: String, maxBytes: Int): ByteArray = runBlocking {
        val response = http.get(url) {
            header("User-Agent", "PokeDaisy/$appVersion (iOS)")
            timeout { socketTimeoutMillis = 15_000; requestTimeoutMillis = 25_000 }
        }
        if (response.status.value != 200) throw KitError("$url: HTTP ${response.status.value}")
        val bytes = response.body<ByteArray>()
        if (bytes.size > maxBytes) throw KitError("$url is too big")
        bytes
    }

    internal fun nowMillis(): Long = (NSDate().timeIntervalSince1970 * 1000.0).toLong()
}
