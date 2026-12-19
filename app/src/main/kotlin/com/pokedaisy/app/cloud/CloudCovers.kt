package com.pokedaisy.app.cloud

import android.content.Context
import com.pokedaisy.app.AppStorage
import com.pokedaisy.app.CoverArtSync
import com.pokedaisy.app.Prefs
import com.pokedaisy.app.romCoverManual
import com.pokedaisy.app.romCoverSource
import java.io.File

/**
 * A cover file's image type and size, from its header alone (nothing decoded): what the server's coverRefusal reads
 * (the private cloud repo's functions/art.js), so the app never sends a file the server would drop.
 */
data class CoverImage(val type: String, val width: Int, val height: Int) {
    /** Within the server's caps: at most [CloudLimits.MAX_COVER_SIDE] pixels a side. */
    val fits get() = width in 1..CloudLimits.MAX_COVER_SIDE && height in 1..CloudLimits.MAX_COVER_SIDE

    companion object {
        /** The three types a cover may be (storage.rules). */
        val TYPES = listOf("image/png", "image/jpeg", "image/webp")

        /** [b]'s type and size, or null when it isn't a PNG, JPEG or WebP whose header says so (an icon, a GIF...). */
        fun of(b: ByteArray): CoverImage? {
            val n = b.size
            fun u(i: Int) = b[i].toInt() and 0xFF
            fun be16(o: Int) = (u(o) shl 8) or u(o + 1)
            fun be32(o: Int) = (u(o).toLong() shl 24) or (u(o + 1).toLong() shl 16) or (u(o + 2).toLong() shl 8) or u(o + 3).toLong()
            fun le16(o: Int) = u(o) or (u(o + 1) shl 8)
            fun le24(o: Int) = u(o) or (u(o + 1) shl 8) or (u(o + 2) shl 16)
            fun tag(o: Int, t: String) = o + t.length <= n && t.indices.all { u(o + it) == t[it].code }
            fun side(v: Long) = if (v > Int.MAX_VALUE) Int.MAX_VALUE else v.toInt()
            if (n >= 33 && u(0) == 0x89 && tag(1, "PNG\r\n\u001a\n")) {
                if (be32(8) != 13L || !tag(12, "IHDR")) return null
                return CoverImage("image/png", side(be32(16)), side(be32(20)))
            }
            if (n >= 4 && u(0) == 0xFF && u(1) == 0xD8 && u(2) == 0xFF) {
                // The markers up to the first start of frame (SOF0-SOF15 but DHT C4, JPG C8, DAC CC).
                var o = 2
                while (o + 4 <= n) {
                    if (u(o) != 0xFF) return null
                    val m = u(o + 1)
                    if (m == 0xFF) { o++; continue }
                    if (m == 0xD8 || m == 0x01 || m in 0xD0..0xD7) { o += 2; continue }
                    if (m == 0xD9 || m == 0xDA) return null
                    val len = be16(o + 2)
                    if (len < 2) return null
                    if (m in 0xC0..0xCF && m != 0xC4 && m != 0xC8 && m != 0xCC) {
                        if (o + 9 > n) return null
                        return CoverImage("image/jpeg", be16(o + 7), be16(o + 5))
                    }
                    o += 2 + len
                }
                return null
            }
            if (n >= 30 && tag(0, "RIFF") && tag(8, "WEBP")) {
                if (tag(12, "VP8 ") && u(23) == 0x9D && u(24) == 0x01 && u(25) == 0x2A) {
                    return CoverImage("image/webp", le16(26) and 0x3FFF, le16(28) and 0x3FFF)
                }
                if (tag(12, "VP8L") && u(20) == 0x2F) {
                    val bits = u(21).toLong() or (u(22).toLong() shl 8) or (u(23).toLong() shl 16) or (u(24).toLong() shl 24)
                    return CoverImage("image/webp", (bits and 0x3FFF).toInt() + 1, ((bits shr 14) and 0x3FFF).toInt() + 1)
                }
                if (tag(12, "VP8X")) return CoverImage("image/webp", le24(24) + 1, le24(27) + 1)
                return null
            }
            return null
        }
    }
}

/**
 * Sends each game's library cover for the website (CLOUD SYNC > COVERS, the cloud repo's docs/plans/cover-art.md): the
 * file the library shows, **as the app got it** - ScreenScraper's box art, RetroAchievements' or SteamGridDB's picture is
 * copied byte for byte into `covers/<rom>.png` (only a player's own picked picture is re-encoded, and it dedups only with
 * itself) - so the same cover is the same SHA-256 on every device and the server keeps one copy for every account that sent
 * those bytes. The server never fetches art. Once per device and cover file (its size and time in [SyncState.Game.cover]):
 * skipped when the account already holds the file, else uploaded for the server to check; then the game names it once the
 * server has given the account access (a few seconds; else the next sync does). Never fails a sync.
 */
object CloudCovers {
    /** Where a cover came from, as firestore.rules take it (gameCover/{g}.source). */
    val SOURCES = listOf("screenscraper", "retroachievements", "steamgriddb", "own")

    /** How long a sync waits for the server's check of a cover it just sent before naming it (else the next sync names it). */
    private const val CHECK_WAIT_MS = 12_000L
    private const val CHECK_POLL_MS = 1_500L
    /** [SyncState.Game.cover]'s mark for a cover sent and not yet named (the server was still checking it). */
    private const val SENT = "sent:"

    /** The library's cover file of [rom] (LibraryActivity's coverFile). */
    fun coverFile(context: Context, rom: File) = File(File(AppStorage.root(context), "covers"), "${rom.name}.png")

    /** Where [rom]'s cover came from, in the rules' words: the player's own picture, else the source the library noted. */
    fun sourceOf(prefs: Prefs, rom: File): String = when {
        prefs.romCoverManual(rom) -> "own"
        else -> when (prefs.romCoverSource(rom)) {
            CoverArtSync.Source.SCREENSCRAPER.name -> "screenscraper"
            CoverArtSync.Source.RETROACHIEVEMENTS.name -> "retroachievements"
            CoverArtSync.Source.STEAMGRIDDB.name -> "steamgriddb"
            else -> "own"
        }
    }

    fun send(context: Context, api: CloudApi, state: SyncState, game: LocalGame, rom: File) =
        send(api, state, game, coverFile(context, rom), sourceOf(Prefs(context), rom))

    /** [send] for a cover [file] from [source]; [sleep] waits between checks (the tests skip it). */
    fun send(api: CloudApi, state: SyncState, game: LocalGame, file: File, source: String, sleep: (Long) -> Unit = Thread::sleep) {
        if (!file.isFile || file.length() <= 0) return
        val stamp = "${file.length()}:${file.lastModified()}:"
        val before = state[game.gameKey].cover?.takeIf { it.startsWith(stamp) }?.removePrefix(stamp)
        // Done for this file (named, or nothing to send).
        if (before != null && !before.startsWith(SENT)) return
        val bytes = if (file.length() <= CloudLimits.MAX_COVER) runCatching { file.readBytes() }.getOrNull() else null
        val img = bytes?.let { CoverImage.of(it) }
        if (bytes == null || img == null || !img.fits) {
            // Too big, or not one of the three types (a SteamGridDB icon file...): nothing the server would keep. Not read again
            // until the cover changes.
            state.update(game.gameKey) { it.copy(cover = "${stamp}none") }
            return
        }
        val sha = SpriteSheet.sha256(bytes)
        var held = api.hasCover(sha)
        // Sent by an earlier sync and still not held: the server refused it (a cover taken down...). Never sent again.
        if (!held && before == "$SENT$sha") {
            state.update(game.gameKey) { it.copy(cover = "${stamp}none") }
            return
        }
        if (!held) {
            api.uploadCover(sha, bytes, img.type)
            state.update(game.gameKey) { it.copy(cover = "$stamp$SENT$sha") }
            var waited = 0L
            while (!held && waited < CHECK_WAIT_MS) {
                sleep(CHECK_POLL_MS)
                waited += CHECK_POLL_MS
                held = api.hasCover(sha)
            }
        }
        // Not checked yet (a slow server): the next sync finds it held and names it, without sending it again.
        if (!held) return
        api.setGameCover(game.gameKey, sha, source.takeIf { it in SOURCES } ?: "own")
        state.update(game.gameKey) { it.copy(cover = "$stamp$sha") }
    }
}
