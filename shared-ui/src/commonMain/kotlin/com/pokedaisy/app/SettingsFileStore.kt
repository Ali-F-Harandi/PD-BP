package com.pokedaisy.app

import com.pokedaisy.app.cheats.CheatStore
import com.pokedaisy.app.companion.data.delete
import com.pokedaisy.app.companion.data.isDirectory
import com.pokedaisy.app.companion.data.isFile
import com.pokedaisy.app.companion.data.length
import com.pokedaisy.app.companion.data.listFiles
import com.pokedaisy.app.companion.data.mkdirs
import com.pokedaisy.app.companion.data.readText
import com.pokedaisy.app.companion.data.writeTextAtomically
import com.pokedaisy.app.companion.i18n.tr
import okio.Path
import kotlin.time.Clock

/**
 * Shared settings file export/import over [SettingsBackup] and [okio.Path].
 * Platforms supply their preference map / writer and file picker; all serialization,
 * validation, text-file collection, and cheat/binding restoration live here.
 */
object SettingsFileStore {
    const val MIME = "application/json"

    sealed interface Imported {
        data class Done(val settings: Int, val files: Int) : Imported
        data class Refused(val message: String) : Imported
    }

    /** The text files a settings file carries, keyed by their archive name. */
    fun textFiles(controlsDir: Path, filesDir: Path): Map<String, Path> {
        val cheats = CheatStore.dir(filesDir)
        return buildMap {
            put(SettingsBackup.CONTROLS_FILE, controlsDir / SettingsBackup.CONTROLS_FILE)
            put(SettingsBackup.HOTKEYS_FILE, controlsDir / SettingsBackup.HOTKEYS_FILE)
            cheats.listFiles().filter { it.isFile }.forEach { put("cheats/${it.name}", it) }
        }.filterKeys(SettingsBackup::fileAllowed)
    }

    /** Encodes [allPrefs] and allowed text files into a [SettingsBackup] JSON string. */
    fun exportText(
        allPrefs: Map<String, Any?>,
        controlsDir: Path,
        filesDir: Path,
        appVersion: String,
        exportedAt: Long = Clock.System.now().toEpochMilliseconds(),
    ): String {
        val files = textFiles(controlsDir, filesDir)
            .filterValues { it.isFile && it.length < SettingsBackup.MAX_BYTES }
            .mapValues { it.value.readText() }
        return SettingsBackup.encode(allPrefs, files, appVersion, exportedAt)
    }

    /**
     * Decodes [text] and applies its preference edits via [commitPrefs], then restores
     * controls, hotkeys, and per-game cheat files.
     */
    fun importText(
        text: String,
        currentKeys: Set<String>,
        controlsDir: Path,
        filesDir: Path,
        folderExists: (String) -> Boolean = { false },
        commitPrefs: (Map<String, Any?>) -> Boolean,
    ): Imported {
        val backup = try {
            SettingsBackup.decode(text)
        } catch (e: SettingsBackup.NotSettings) {
            return Imported.Refused(
                when (e.refusal) {
                    SettingsBackup.Refusal.NEWER_APP -> tr("That settings file is from a newer PokeDaisy: update the app first")
                    SettingsBackup.Refusal.NOT_SETTINGS -> tr("That isn't a PokeDaisy settings file")
                },
            )
        }
        val edits = LinkedHashMap(SettingsBackup.restoreEdits(currentKeys, backup, folderExists))
        // The library shouldn't open first-time setup over a restored library.
        edits["setup_done"] = true
        edits["setup_requested"] = null
        if (!commitPrefs(edits)) return Imported.Refused(tr("Can't write the settings"))

        var files = 0
        val targets = textFiles(controlsDir, filesDir)
        val cheatsDir = CheatStore.dir(filesDir)
        for ((name, body) in backup.files) {
            val target = targets[name] ?: if (name.startsWith("cheats/")) {
                cheatsDir / name.removePrefix("cheats/")
            } else {
                continue
            }
            if (runCatching {
                    target.parent?.mkdirs()
                    target.writeTextAtomically(body)
                }.isSuccess
            ) {
                files++
            }
        }
        // Buttons and hotkeys at their defaults in the file: back to defaults here too.
        for (name in listOf(SettingsBackup.CONTROLS_FILE, SettingsBackup.HOTKEYS_FILE)) {
            if (name !in backup.files) runCatching { targets[name]?.delete() }
        }
        return Imported.Done(backup.prefs.size, files)
    }
}
