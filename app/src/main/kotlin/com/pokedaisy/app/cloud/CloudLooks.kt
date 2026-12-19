package com.pokedaisy.app.cloud

import android.util.Log
import com.pokedaisy.app.companion.data.CardArt
import com.pokedaisy.app.companion.data.CardWebLook
import com.pokedaisy.app.companion.data.Gen1TrainerCard
import com.pokedaisy.app.companion.data.Gen2TrainerCard
import com.pokedaisy.app.companion.data.GameKind
import com.pokedaisy.app.companion.data.RomArt
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.data.TrainerCardArt
import com.pokedaisy.app.companion.data.TrainerCardInfo
import com.pokedaisy.app.companion.ui.mapHeadAsset
import okio.FileSystem
import java.util.concurrent.ConcurrentHashMap

/**
 * The running game's own look for the website (cloud.pokedaisy.com's OVERVIEW and games list): its TRAINER CARD front and
 * back, badges and map head ([CardWebLook]), drawn from the player's own ROM like the CARD tab. The card read from the
 * last sample is kept ([observe]); the picture is drawn only when a sync sends it ([send], on the sync's thread), and goes
 * up only when it changed. Only the account that sent a picture reads it (functions/art.js), since it carries the save's
 * name and money. Never fails a sync.
 */
object CloudLooks {
    private const val TAG = "pokedaisy/cloud"

    class Seen(val card: TrainerCardInfo, val gender: Int, val game: GameKind?)

    @Volatile private var seen: Seen? = null
    /** What each game last sent: the picture's SHA-256 with its parts. */
    private val sentGame = ConcurrentHashMap<String, String>()
    private val sentSheets = ConcurrentHashMap.newKeySet<String>()

    /** A game starts: the last one's card goes. */
    fun reset() { seen = null }

    /** Emulator thread, each sample: the card as it stands (cheap: no drawing here). */
    fun observe(snap: SnapshotView) {
        val c = snap.trainerCard ?: return
        if (!snap.connected) return
        seen = Seen(c, snap.playerGender, snap.game)
    }

    fun current(): Seen? = seen

    /** The style's card art from the art cache, or null (not scanned yet). Blocking. */
    private fun artOf(s: Seen): CardArt? {
        val style = s.card.style
        val dir = RomArt.dir()
        return when (style) {
            in Gen2TrainerCard.STYLES -> Gen2TrainerCard.cached(style) ?: Gen2TrainerCard.load(dir, style)
            in Gen1TrainerCard.STYLES -> Gen1TrainerCard.cached(style) ?: Gen1TrainerCard.load(dir, style)
            else -> TrainerCardArt.cached(style) ?: TrainerCardArt.load(dir, style)
        }
    }

    /** The map's head for the player (the MAP tab's), from the art cache, or null. */
    private fun headOf(s: Seen): RomArt.Image? = runCatching {
        val name = mapHeadAsset(s.game, s.gender) ?: return null
        val path = RomArt.dir() / "regionmap/$name.png"
        RomArt.Image.decodePng(FileSystem.SYSTEM.read(path) { readByteArray() })?.takeIf { it.width <= 32 && it.height <= 32 }
    }.getOrNull()

    /** Sync thread ([Cloud.afterPlay]): [s]'s picture for [gameKey], sent when it changed. Throws on a refusal. */
    fun send(api: CloudApi, gameKey: String, s: Seen) {
        val art = artOf(s) ?: return
        val look = CardWebLook.build(s.card, art, headOf(s)) ?: return
        val png = look.image.png()
        if (png.size > CloudLimits.MAX_LOOK) { Log.w(TAG, "card picture too big: ${png.size}"); return }
        val sha = SpriteSheet.sha256(png)
        // The badges alone, for friends: a sprite sheet (the server's art kind), the same bytes for everyone with the game.
        val strip = look.badgeStrip?.png()
        val stripSha = strip?.let(SpriteSheet::sha256)
        val print = "$sha|${look.parts}|${look.badges}|${look.stars}|$stripSha"
        if (sentGame[gameKey] == print) return
        if (sha !in sentSheets && !api.hasLook(sha)) api.uploadLook(sha, png)
        sentSheets += sha
        if (strip != null && stripSha != null && stripSha !in sentSheets) {
            if (!api.hasArt(stripSha)) api.uploadArt(stripSha, strip)
            sentSheets += stripSha
        }
        api.setGameLook(gameKey, sha, look.parts, look.badges, look.stars, stripSha)
        sentGame[gameKey] = print
    }
}
