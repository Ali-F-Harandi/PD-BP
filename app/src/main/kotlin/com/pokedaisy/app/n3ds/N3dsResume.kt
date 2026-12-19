package com.pokedaisy.app.n3ds

import java.io.File
import java.security.MessageDigest

/**
 * RESUME GAMES for a 3DS game: Azahar's own state, taken as the game is left (to the background, closed, another game),
 * loaded as it opens again. An Azahar state holds the game's memory, and the game holds its whole save in memory, but not
 * the save file: a state loaded over a save that moved on since (LOAD SAVE, RESTORE BACKUP, a copy edited elsewhere and
 * imported, another device's) would bring the older save back the next time the player saves in the game. So the save
 * folder's digest is written beside the state, and a state whose digest no longer matches is set aside, never loaded
 * (the GBA games' `pkStateMatchesSave`, the Wii games' `WiiFiles.resumeMatches`). States don't cross 3DS cores either.
 */
object N3dsResume {
    /** Beside the state: the save folder's digest when it was taken. */
    fun digestFile(state: File) = File(state.path + ".save")

    /** Beside the state: the 3DS CORE that took it (as a slot's). */
    fun coreFile(state: File) = File(state.path + ".core")

    /** After [state] was written by [core]: what it was taken over. [before]: the save's digest from just before it. The
     * game saved in between: which of the two saves the state holds can't be told, so it goes (false) and the game
     * starts from that save. */
    fun note(state: File, saveFolder: File, core: String, before: String? = null): Boolean {
        val now = digest(saveFolder)
        if (before != null && before != now) { drop(state); return false }
        digestFile(state).writeText(now)
        coreFile(state).writeText(core)
        return true
    }

    enum class Verdict { LOAD, NONE, SAVE_CHANGED, OTHER_CORE }

    /** Whether [state] may be loaded into [core]'s game with the save in [saveFolder]. */
    fun check(state: File, saveFolder: File, core: String): Verdict {
        if (!state.isFile || state.length() == 0L) return Verdict.NONE
        val digest = digestFile(state).takeIf { it.isFile }?.readText() ?: return Verdict.SAVE_CHANGED
        if (digest != digest(saveFolder)) return Verdict.SAVE_CHANGED
        val madeOn = coreFile(state).takeIf { it.isFile }?.readText()?.trim()
        if (madeOn != null && madeOn != core) return Verdict.OTHER_CORE
        return Verdict.LOAD
    }

    /** A state the save moved on from: kept as `<name>.replaced` (nothing loads it), so it's never lost by surprise. */
    fun setAside(state: File) {
        if (!state.isFile) return
        val aside = File(state.path + ".replaced")
        aside.delete()
        state.renameTo(aside)
        digestFile(state).delete()
        coreFile(state).delete()
    }

    /** The state and what's beside it gone (RESTART GAME: the next open boots from the save). */
    fun drop(state: File) {
        state.delete()
        digestFile(state).delete()
        coreFile(state).delete()
    }

    /** The save folder's files, by name and content, as one SHA-1; "none" before the game's first save. */
    fun digest(saveFolder: File): String {
        val files = if (saveFolder.isDirectory) saveFolder.walkTopDown().filter { it.isFile }.sortedBy { it.relativeTo(saveFolder).invariantSeparatorsPath }.toList()
            else emptyList()
        if (files.isEmpty()) return "none"
        val md = MessageDigest.getInstance("SHA-1")
        for (f in files) {
            md.update(f.relativeTo(saveFolder).invariantSeparatorsPath.toByteArray())
            md.update(0)
            f.inputStream().use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    md.update(buf, 0, n)
                }
            }
            md.update(0)
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
