package com.pokedaisy.app.cloud

import com.pokedaisy.app.RomArchive
import com.pokedaisy.app.RomIdentity
import com.pokedaisy.app.companion.data.NdsArt
import com.pokedaisy.app.companion.data.RomArt
import com.pokedaisy.app.companion.data.save.RomMonIcons
import okio.Path.Companion.toOkioPath
import java.io.File
import java.security.MessageDigest

/**
 * A game's party icons as one PNG, for the website's view of its saves (/cloud/): cell n is species n's icon (its first
 * frame, 32 x 32), [COLS] to a row; the egg's is cell [egg]. Built from the player's own ROM (the save editor's icon
 * readers: [RomMonIcons] for a GBA game, [NdsArt.monIcons] for a DS cart), never bundled. Named by its SHA-256, so the
 * same art (FireRed and a randomized FireRed, two devices) is the same sheet.
 */
class SpriteSheet(val png: ByteArray, val sha256: String, val count: Int, val egg: Int) {
    val cols get() = COLS
    val cell get() = CELL

    companion object {
        const val CELL = 32
        const val COLS = 32
        /** Bumped when a sheet is drawn differently: devices send theirs again (2: a ROM hack's every species). */
        const val VERSION = 2
        /** Rows at most (functions/art.js' ART_MAX_ROWS): 2048 cells. */
        const val MAX_ROWS = 64
        /** Fewer icons than this: not a game's set (a ROM whose tables didn't check out). */
        private const val MIN_ICONS = 10

        /** Cells 0 until [count], cell i from [icon] (null: left clear). Null when too few icons came out. */
        fun build(count: Int, egg: Int, icon: (Int) -> RomArt.Image?): SpriteSheet? {
            require(count in 1..COLS * MAX_ROWS && egg in 0 until count)
            val rows = (count + COLS - 1) / COLS
            val img = RomArt.Image(COLS * CELL, rows * CELL)
            var drawn = 0
            for (i in 0 until count) {
                val ic = runCatching { icon(i) }.getOrNull() ?: continue
                if (ic.width < CELL || ic.height < CELL) continue
                val x0 = (i % COLS) * CELL
                val y0 = (i / COLS) * CELL
                for (y in 0 until CELL) System.arraycopy(ic.argb, y * ic.width, img.argb, (y0 + y) * img.width + x0, CELL)
                drawn++
            }
            if (drawn < MIN_ICONS) return null
            val png = img.png()
            return SpriteSheet(png, sha256(png), count, egg)
        }

        fun sha256(b: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

        /** Gen 3: internal species 0..411, the egg's icon is species 412 (SPECIES_EGG). */
        const val GEN3_COUNT = 413
        const val GEN3_EGG = 412
        /** The DS games: National Dex 0..649, the egg after them. */
        const val DS_COUNT = 651
        const val DS_EGG = 650

        /** [game]'s sheet from its ROM file, or null (an archive, a cart whose icons the app can't read). Blocking. */
        fun forGame(game: LocalGame, rom: File): SpriteSheet? {
            if (RomArchive.isArchive(rom) || !rom.isFile) return null
            val path = rom.toOkioPath()
            return when (game.platform) {
                "gba" -> {
                    val code = runCatching { RomIdentity.gameCode(rom) }.getOrNull()
                    val rev = runCatching { RomIdentity.revision(rom) }.getOrNull()
                    val icons = RomMonIcons.forRom(path, game.gameKey, code, rev) ?: return null
                    // A ROM hack's every species up to its egg (its own rules: Unbound's, Lazarus's...), retail's 412 else.
                    val hackEgg = runCatching {
                        com.pokedaisy.app.SaveFileEdits.formatFor(rom)?.takeIf { !it.retail }?.let { com.pokedaisy.app.SaveFileEdits.rulesFor(rom, it).eggSpecies }
                    }.getOrNull()?.takeIf { it in GEN3_COUNT until COLS * MAX_ROWS }
                    if (hackEgg != null) build(hackEgg + 1, hackEgg) { icons.get(it) } else build(GEN3_COUNT, GEN3_EGG) { icons.get(it) }
                }
                "nds" -> {
                    val icons = runCatching { NdsArt.monIcons(path) }.getOrNull() ?: return null
                    build(DS_COUNT, DS_EGG) { i -> if (i == DS_EGG) icons.get(0, isEgg = true) else icons.get(i) }
                }
                else -> null
            }
        }
    }
}

/** Which sheet a game's sprites are in (users/{uid}/gameArt/{gameKey}), for the website. */
data class GameArt(val sheet: String, val cols: Int, val cell: Int, val count: Int, val egg: Int)

/**
 * Sends [game]'s sprite sheet once per device and ROM: skipped when the account already has that sheet (another game or
 * device sent the same art), else uploaded for the server to check (functions/art.js: the name must be the file's
 * SHA-256, the file a sheet-shaped PNG); the server keeps one copy of each sheet for every account that sent it. Then the
 * game names its sheet. Never fails a sync: a sheet that doesn't go up is tried again next time.
 */
object CloudArt {
    /** Sheets sent this run, still being checked by the server (the account has no access to them for a few seconds). */
    private val sent = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    fun send(api: CloudApi, state: SyncState, game: LocalGame, rom: File) = send(api, state, game) { SpriteSheet.forGame(game, rom) }

    /** [send] with the sheet from [build] (read only when this device hasn't sent one for the game yet). */
    fun send(api: CloudApi, state: SyncState, game: LocalGame, build: () -> SpriteSheet?) {
        val done = state[game.gameKey].art
        if (done != null && done.startsWith("${SpriteSheet.VERSION}:")) return
        val sheet = build()
        if (sheet == null) {
            // Nothing to send for this ROM (and nothing will change for it): don't read it again.
            state.update(game.gameKey) { it.copy(art = "${SpriteSheet.VERSION}:none") }
            return
        }
        if (sheet.sha256 !in sent && !api.hasArt(sheet.sha256)) {
            api.uploadArt(sheet.sha256, sheet.png)
            sent += sheet.sha256
        }
        api.setGameArt(game.gameKey, GameArt(sheet.sha256, sheet.cols, sheet.cell, sheet.count, sheet.egg))
        state.update(game.gameKey) { it.copy(art = "${SpriteSheet.VERSION}:${sheet.sha256}") }
    }
}
