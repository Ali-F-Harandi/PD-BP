package com.pokedaisy.app.cloud

import com.pokedaisy.app.SaveFileEdits
import com.pokedaisy.app.companion.data.save.Gen3WebSheet
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.GZIPOutputStream

/**
 * A ROM hack's rules for the website's save pages (/cloud/): the save editor's layout and rules for the game, read from
 * the player's own ROM ([SaveFileEdits.formatFor] / [SaveFileEdits.rulesFor]), as [Gen3WebSheet]'s JSON gzipped. The
 * website has no ROM, so without it a hack's save shows its trainer only. Sent once per device and ROM the way sprite
 * sheets are ([CloudArt], functions/art.js: one copy kept whoever sends it, read only by accounts that sent it), then the
 * game names its sheet. Retail games send none: the website has their tables. Never fails a sync.
 */
object CloudRules {
    private val sent = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /** [game]'s sheet, gzipped, or null (not a GBA game the save editor reads, or a retail one). Blocking. */
    fun forGame(game: LocalGame, rom: File): ByteArray? {
        if (game.platform != "gba" || !rom.isFile) return null
        val format = runCatching { SaveFileEdits.formatFor(rom) }.getOrNull() ?: return null
        val rules = runCatching { SaveFileEdits.rulesFor(rom, format) }.getOrNull() ?: return null
        // A retail cart reads with retail's tables, which the website has; an edited-in-place one (a randomizer's) with its own.
        if (format.retail && rules === format.rules) return null
        return gzip(Gen3WebSheet.build(format, rules))
    }

    /** Gzip with no name or time in its header: the same sheet is the same bytes on every device (one copy kept). */
    fun gzip(text: String): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(text.toByteArray(Charsets.UTF_8)) }
        return out.toByteArray()
    }

    fun send(api: CloudApi, state: SyncState, game: LocalGame, rom: File) = send(api, state, game) { forGame(game, rom) }

    /** [send] with the sheet from [build] (read only when this device hasn't sent one for the game yet). */
    fun send(api: CloudApi, state: SyncState, game: LocalGame, build: () -> ByteArray?) {
        val done = state[game.gameKey].rules
        if (done != null && done.startsWith("${Gen3WebSheet.VERSION}:")) return
        val gz = build()
        if (gz == null || gz.size > CloudLimits.MAX_RULES) {
            state.update(game.gameKey) { it.copy(rules = "${Gen3WebSheet.VERSION}:none") }
            return
        }
        val sha = SpriteSheet.sha256(gz)
        if (sha !in sent && !api.hasRules(sha)) {
            api.uploadRules(sha, gz)
            sent += sha
        }
        api.setGameRules(game.gameKey, sha)
        state.update(game.gameKey) { it.copy(rules = "${Gen3WebSheet.VERSION}:$sha") }
    }
}
