package com.pokedaisy.app.cloud

/**
 * CLOUD SYNC's numbers, the same as the server's (the private cloud repo's functions/cloud-limits.js and
 * rules: its test/cloud.test.js reads this file and checks they agree).
 */
object CloudLimits {
    /** The most a save may weigh: a DS one, then any other (128 KB flash + RetroArch's 16-byte RTC footer, rounded up). */
    const val MAX_SAVE_NDS = 2_097_152
    const val MAX_SAVE_OTHER = 262_144
    /** A sprite sheet's PNG at most (functions/art.js' ART_MAX_BYTES, storage.rules). */
    const val MAX_ART = 2_097_152
    /** A ROM hack's rules sheet, gzipped (functions/art.js' RULES_MAX_BYTES, storage.rules). */
    const val MAX_RULES = 2_097_152
    /** A game's GUIDE sheet, gzipped (functions/art.js' GUIDE_MAX_BYTES, storage.rules). */
    const val MAX_GUIDE = 524_288
    /** A game's card picture (CardWebLook, functions/art.js' LOOK_MAX_BYTES). */
    const val MAX_LOOK = 262_144
    /** A game's region map sheet, gzipped JSON with its picture inside (RegionWebMap, functions/art.js' MAP_MAX_BYTES). */
    const val MAX_MAP = 1_048_576
    /** A game's cover at most, and its pixels a side (functions/art.js' COVER_MAX_BYTES / COVER_MAX_SIDE, storage.rules). */
    const val MAX_COVER = 1_048_576
    const val MAX_COVER_SIDE = 2048
    /** BACKUPS PER GAME: the choices and the default (versions kept per game in the cloud). */
    val KEEP_CHOICES = listOf(3, 5, 10, 20)
    const val KEEP_DEFAULT = 10
    /** A settings file in the cloud, in characters (a Firestore document; functions/cloud-limits.js' MAX_SETTINGS). */
    const val MAX_SETTINGS = 900_000
    /** The most BACKUPS PER GAME the server takes. */
    const val MAX_KEEP = 50
    /**
     * The default plan's limits (the cloud repo's functions/cloud-limits.js' PLANS), until the server says the account's own
     * ([CloudAccount]): cloud space, saves stored in all (every game's current save and older ones), devices.
     */
    const val DEFAULT_MAX_BYTES = 1_073_741_824L
    const val DEFAULT_MAX_SAVES = 300
    const val DEFAULT_MAX_DEVICES = 5
    /** A side that lost a conflict is kept this long. */
    const val CONFLICT_DAYS = 30
    /** How long the check before a game starts may hold it up, at most. */
    const val LAUNCH_CHECK_MS = 4_000L
    /** "Open on <device>": a heartbeat this often while a game is up, stale after [LEASE_STALE_MS]. */
    const val LEASE_BEAT_MS = 120_000L
    const val LEASE_STALE_MS = 360_000L
    /** LIVE VIEW: a changed game goes up at most this often (the rules refuse a write under 4 s after the last). */
    const val LIVE_EVERY_MS = 5_000L
    /** A copy of a game's save is sent this often while it's played (when it changed and isn't being written). */
    const val PLAYING_UPLOAD_MS = 600_000L

    fun maxSave(platform: String) = if (platform == "nds") MAX_SAVE_NDS else MAX_SAVE_OTHER
}
