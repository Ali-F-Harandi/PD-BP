package com.pokedaisy.app

import android.content.Context
import java.io.File

/**
 * Where game-save (SRAM/flash) files live, and how a ROM's save file is found
 * inside that folder. The format is identical whether the file is named
 * `.sav` (mGBA/standalone convention) or `.srm` (RetroArch/libretro convention)
 * — it's the same raw save-RAM dump either way, so both are recognized.
 */
object SavesLocation {

    /** The effective saves folder: [Prefs.savesDirOverride] if the user picked
     * one (see Settings > Folders), else this app's own private files/saves/. */
    fun dir(context: Context, prefs: Prefs = Prefs(context)): File {
        val override = prefs.savesDirOverride
        val dir = if (!override.isNullOrBlank()) File(override) else File(AppStorage.root(context), "saves")
        dir.mkdirs()
        return dir
    }

    /**
     * [rom]'s save file. Its own folder if the player set one (the library menu's SAVE FOLDER,
     * [Prefs.romSaveDir]); else the first of the saves folder and the ALSO LOOK IN folders
     * ([Prefs.extraSaveDirs], Settings > FOLDERS) that holds a save for it - so a save another
     * emulator keeps (RetroArch's per-core folders) is played and written where it is; else a
     * new save in the saves folder. Only the folders themselves are looked in, never below. A DS game looks beside its
     * ROM first ([dirsFor]), and starts a new save there unless the player picked a saves folder (a report: saves made in
     * the app never reached the folder picked for syncing).
     */
    fun saveFor(context: Context, prefs: Prefs, rom: File): File =
        saveIn(
            prefs.romSaveDir(rom)?.let { File(it).apply { mkdirs() } },
            dirsFor(rom, RomIdentity.isNds(rom), searchDirs(context, prefs)),
            rom,
            newIn = if (prefs.savesDirOverride.isNullOrBlank()) null else dir(context, prefs),
        )

    /** [dirs] for [rom]: a DS game's own folder first - melonDS keeps a game's save beside it (`<rom name>.sav`), so
     * that's the save the player has, and where a new one goes by itself - while it can be written there (or already holds the
     * save); then the rest, so a save made elsewhere before still loads. */
    fun dirsFor(rom: File, nds: Boolean, dirs: List<File>): List<File> {
        val beside = rom.absoluteFile.parentFile ?: return dirs
        if (!nds || !(beside.canWrite() || resolve(beside, rom).exists())) return dirs
        return (listOf(beside) + dirs).distinctBy { it.absolutePath }
    }

    /** [saveFor]'s rule: [own] if set, else the first of [dirs] with a save for [rom], else a new one in [newIn] (the
     * folder the player picked), or [dirs]' first. */
    fun saveIn(own: File?, dirs: List<File>, rom: File, newIn: File? = null): File {
        own?.let { return resolve(it, rom) }
        return dirs.asSequence().map { resolve(it, rom) }.firstOrNull { it.exists() } ?: resolve(newIn ?: dirs.first(), rom)
    }

    /** The saves folder, then the ALSO LOOK IN folders, in [saveFor]'s order. */
    fun searchDirs(context: Context, prefs: Prefs): List<File> =
        (listOf(dir(context, prefs)) + prefs.extraSaveDirs.map(::File)).distinctBy { it.absolutePath }

    /** A folder that already holds saves, offered by first-time setup. */
    class Suggestion(val dir: File, val saves: Int)

    /**
     * Folders likely to hold the player's existing saves, with at least one
     * `.sav` / `.srm` in them: the linked ROMs folders (saves kept next to the
     * games) and its `saves/`, then RetroArch's save folders on every volume.
     * Blocking (lists folders) and needs All files access to see anything.
     */
    fun suggestions(prefs: Prefs): List<Suggestion> {
        val candidates = buildList {
            prefs.romsFolders.forEach { add(File(it)); add(File(it, "saves")) }
            for (root in StorageAccess.volumeRoots()) {
                for (core in RETROARCH_SAVE_DIRS) add(File(root, "RetroArch/saves/$core"))
                add(File(root, "RetroArch/saves"))
            }
        }
        return candidates.distinctBy { it.absolutePath }.mapNotNull { dir ->
            val n = dir.listFiles { f -> f.isFile && f.extension.lowercase() in SAVE_EXTENSIONS }?.size ?: 0
            if (n > 0) Suggestion(dir, n) else null
        }
    }

    private val SAVE_EXTENSIONS = setOf("sav", "srm")
    /** RetroArch's GBA cores, for "sort saves by core" setups. */
    private val RETROARCH_SAVE_DIRS = listOf("mGBA", "gpSP", "VBA-M", "VBA Next", "Beetle GBA")

    /**
     * Resolves [romBaseName]'s save file inside [dir]. Prefers an existing
     * `.sav`, falls back to an existing `.srm` (e.g. a save copied in from
     * RetroArch), and defaults to `.sav` for a brand-new save.
     */
    fun resolve(dir: File, romBaseName: String): File {
        val sav = File(dir, "$romBaseName.sav")
        if (sav.exists()) return sav
        val srm = File(dir, "$romBaseName.srm")
        if (srm.exists()) return srm
        return sav
    }

    /** [resolve] for [rom]: the first of its [RomArchive.saveNames] with a save in [dir],
     * else a new `.sav` under the first (an archive's save follows RetroArch's name). */
    fun resolve(dir: File, rom: File): File {
        val names = RomArchive.saveNames(rom)
        return names.asSequence().map { resolve(dir, it) }.firstOrNull { it.exists() } ?: resolve(dir, names.first())
    }
}
