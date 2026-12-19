package com.pokedaisy.app

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import com.pokedaisy.app.companion.kits.GameKit
import com.pokedaisy.app.companion.kits.GameKitStore
import com.pokedaisy.app.companion.ui.GameKitsHost
import com.pokedaisy.app.companion.ui.GbaTextMetrics
import java.io.File

/**
 * Android wrapper around the shared [com.pokedaisy.app.companion.ui.GameKitsPage] composable.
 * Preserves Android URI/File import entry points for [SettingsActivity].
 */
class GameKitsPage(
    private val activity: Context,
    @Suppress("UNUSED_PARAMETER") runOnUi: (() -> Unit) -> Unit,
    private val pick: () -> Unit,
) {
    private val shared = com.pokedaisy.app.companion.ui.GameKitsPage(object : GameKitsHost {
        override val prefs: Prefs get() = Prefs(activity)
        override val appVersion: String get() = BuildConfig.VERSION_NAME
        override fun list(): List<GameKitStore.Stored> = GameKitFiles.listStored(activity)
        override fun add(files: Map<String, ByteArray>): GameKit = GameKitFiles.add(activity, files)
        override fun delete(id: String) = GameKitFiles.delete(activity, id)
        override fun setOff(id: String, off: Boolean) = GameKitFiles.setOff(activity, id, off)
        override fun pick() = this@GameKitsPage.pick()
        override fun fetch(url: String, maxBytes: Int): ByteArray = OfficialKitSync.fetch(url, maxBytes)
        override fun getOfficial(id: String): GameKit = OfficialKitSync.getOne(activity, id)
        override fun nowMillis(): Long = System.currentTimeMillis()
    })

    fun value(): String = shared.value()
    /** Opens an official kit's window once the catalog has it (a game's INFO: GET THE KIT). */
    fun showOfficial(id: String) = shared.showOfficial(id)
    fun add() = shared.add()
    fun import(uri: Uri) = shared.read { GameKitFiles.read(activity, uri) }
    fun importFile(file: File) = shared.read { GameKitFiles.readOwnCopy(file) }

    @Composable
    fun Screen(m: GbaTextMetrics, small: GbaTextMetrics) = shared.Screen(m, small)

    @Composable
    fun Dialogs(m: GbaTextMetrics) = shared.Dialogs(m)
}
