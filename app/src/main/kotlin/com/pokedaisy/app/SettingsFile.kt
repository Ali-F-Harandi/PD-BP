package com.pokedaisy.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.pokedaisy.app.cheats.CheatStore
import java.io.File
import java.util.Calendar
import okio.Path.Companion.toOkioPath

/**
 * The settings file on Android ([SettingsBackup] has the format): written to / read from a file the player picks
 * (Android's document picker), from Settings > APP > SETTINGS FILE and the first-time setup's first step. Blocking:
 * off the UI thread.
 */
object SettingsFile {
    const val MIME = "application/json"

    fun suggestedName(): String = Calendar.getInstance().let {
        SettingsBackup.fileName(it.get(Calendar.YEAR), it.get(Calendar.MONTH) + 1, it.get(Calendar.DAY_OF_MONTH))
    }

    private fun prefsFile(context: Context) = context.getSharedPreferences("pokedaisy", Context.MODE_PRIVATE)

    /** The settings file's text: what SETTINGS FILE writes and CLOUD SYNC > SEND MY SETTINGS sends. */
    fun exportText(context: Context): String = SettingsFileStore.exportText(
        allPrefs = prefsFile(context).all,
        controlsDir = context.controlsDir,
        filesDir = context.filesDir.toOkioPath(),
        appVersion = BuildConfig.VERSION_NAME,
        exportedAt = System.currentTimeMillis(),
    )

    /** Writes the settings file to [uri]. */
    fun export(context: androidx.activity.ComponentActivity, uri: Uri): Result<Unit> = runCatching {
        val text = exportText(context)
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) }
            ?: error("can't write")
    }

    sealed interface Imported {
        data class Done(val settings: Int, val files: Int) : Imported
        data class Refused(val message: String) : Imported
    }

    /** Puts the settings file at [uri] back: every setting it has written (committed, not queued), the rest of the
     * device's settings back at their defaults, its button / hotkey / cheat files written. Then [restart]. */
    fun import(context: androidx.activity.ComponentActivity, uri: Uri): Imported {
        val text = runCatching {
            context.contentResolver.openInputStream(uri)?.use { s ->
                val bytes = s.readNBytesCompat(SettingsBackup.MAX_BYTES + 1)
                if (bytes.size > SettingsBackup.MAX_BYTES) null else String(bytes)
            }
        }.getOrNull() ?: return Imported.Refused(com.pokedaisy.app.companion.i18n.tr("Can't read that file"))
        return importText(context, text)
    }

    /** Puts a settings file's [text] back (a file the player picked, or CLOUD SYNC > USE CLOUD SETTINGS), as [import]. */
    fun importText(context: Context, text: String): Imported {
        val prefs = prefsFile(context)
        val result = SettingsFileStore.importText(
            text = text,
            currentKeys = prefs.all.keys,
            controlsDir = context.controlsDir,
            filesDir = context.filesDir.toOkioPath(),
            folderExists = { File(it).isDirectory },
            commitPrefs = { edits ->
                val edit = prefs.edit()
                for ((key, value) in edits) when (value) {
                    null -> edit.remove(key)
                    is Boolean -> edit.putBoolean(key, value)
                    is Int -> edit.putInt(key, value)
                    is Long -> edit.putLong(key, value)
                    is Float -> edit.putFloat(key, value)
                    is String -> edit.putString(key, value)
                }
                edit.commit()
            },
        )
        return when (result) {
            is SettingsFileStore.Imported.Done -> Imported.Done(result.settings, result.files)
            is SettingsFileStore.Imported.Refused -> Imported.Refused(result.message)
        }
    }

    /** Starts the app again on its library: language, theme, fonts and every screen read the settings at start. */
    fun restart(activity: androidx.activity.ComponentActivity) {
        val intent = Intent(activity, LibraryActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        activity.startActivity(intent)
        activity.finishAffinity()
        Runtime.getRuntime().exit(0)
    }

    private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(1 shl 16)
        while (out.size() < limit) {
            val n = read(buf, 0, minOf(buf.size, limit - out.size()))
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}
