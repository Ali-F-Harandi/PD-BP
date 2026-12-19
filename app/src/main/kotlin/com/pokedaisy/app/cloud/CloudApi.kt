package com.pokedaisy.app.cloud


/**
 * What a save says about the game, for the conflict window and the website: who's playing, how far. Every field may be
 * missing (a game whose save the app can't read). Read by [SaveFacts] from the save itself.
 */
data class SaveSummary(
    val trainer: String? = null,
    val trainerId: Long? = null,
    val playMinutes: Int? = null,
    val badges: Int? = null,
    val dexSeen: Int? = null,
    val dexCaught: Int? = null,
    /** Gen 3's save counter: each in-game save adds one, so a lower one for the same trainer is an older save. */
    val saveCounter: Long? = null,
) {
    fun toMap(): Map<String, Any?> = buildMap {
        trainer?.let { put("trainer", it.take(16)) }
        trainerId?.let { put("trainerId", it) }
        playMinutes?.let { put("playMinutes", it) }
        badges?.let { put("badges", it) }
        dexSeen?.let { put("dexSeen", it) }
        dexCaught?.let { put("dexCaught", it) }
        saveCounter?.let { put("saveCounter", it) }
    }

    val empty get() = toMap().isEmpty()

    companion object {
        fun of(m: Map<String, Any?>?): SaveSummary? = m?.let {
            SaveSummary(
                trainer = it["trainer"] as? String,
                trainerId = (it["trainerId"] as? Number)?.toLong(),
                playMinutes = (it["playMinutes"] as? Number)?.toInt(),
                badges = (it["badges"] as? Number)?.toInt(),
                dexSeen = (it["dexSeen"] as? Number)?.toInt(),
                dexCaught = (it["dexCaught"] as? Number)?.toInt(),
                saveCounter = (it["saveCounter"] as? Number)?.toLong(),
            )
        }
    }
}

/**
 * How a version came to be: a device's own save, a RESTORE of an older one, a file uploaded on the website, a save edited
 * in the website's editor (written the game's way: the next save of the one it was made from), a lost conflict.
 */
enum class VersionKind(val id: String) {
    SAVE("save"), RESTORED("restored"), UPLOADED("uploaded"), EDITED("edited"), CONFLICT("conflict");

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: SAVE
    }
}

/** A game's newest save in the cloud. [updateTime] is the document's, the precondition for the next upload over it. */
data class CloudHead(
    val gameKey: String,
    val rev: Int,
    val versionId: String,
    val kind: VersionKind,
    val sha1: String,
    val size: Int,
    val platform: String,
    val title: String,
    val deviceId: String,
    val deviceName: String,
    /** Server time, ms. */
    val updatedAt: Long,
    val updateTime: String?,
    val summary: SaveSummary?,
)

data class CloudVersion(
    val id: String,
    val kind: VersionKind,
    val rev: Int?,
    val baseRev: Int?,
    val sha1: String,
    val size: Int,
    val platform: String,
    val deviceId: String,
    val deviceName: String,
    val createdAt: Long,
    val pinned: Boolean,
    /** A conflict's deletion date (none once pinned). */
    val expireAt: Long?,
    val summary: SaveSummary?,
)

/** "This game is open on <device>". */
data class CloudLease(val deviceId: String, val deviceName: String, val heartbeat: Long)

data class CloudDevice(
    val did: String,
    val name: String,
    val model: String,
    val platform: String,
    val appVersion: String,
    val lastSeen: Long?,
    val revoked: Boolean,
)

/** A save going up: its bytes and what the server records with them. */
class SaveUpload(
    val bytes: ByteArray,
    val sha1: String,
    val platform: String,
    val title: String,
    val summary: SaveSummary?,
    val kind: VersionKind = VersionKind.SAVE,
)

/**
 * The head moved since the device last saw it (another device uploaded first, maybe while this one was offline): the
 * upload didn't land. [head] is the cloud's newest now.
 */
class CloudConflict(val head: CloudHead?) : Exception("the cloud save moved")

/**
 * Everything CLOUD SYNC asks of the server, for one signed-in device. [FirebaseCloudApi] is the real one; [FakeCloud]
 * gives in-memory ones with the same rules (the tests, ui-preview). Blocking; never on the UI or emulator thread. Throws
 * [CloudException] (offline, refused...) and, from [push], [CloudConflict].
 */
interface CloudApi {
    val deviceId: String
    val deviceName: String
    /** The signed-in account's uid (a trade's from / to). */
    val accountUid: String

    /** The cloud's time now, by its clock (a device's own may be wrong). */
    fun serverNow(): Long

    fun heads(): List<CloudHead>
    fun head(gameKey: String): CloudHead?

    /**
     * [upload] as the game's new head, over [expected] (null: the game has none yet). Lands only if the head is still
     * [expected]; else [CloudConflict]. Never overwrites: the bytes go to a new version first.
     */
    fun push(gameKey: String, upload: SaveUpload, expected: CloudHead?): CloudHead

    /** Keeps a side that lost a conflict as a version (deleted after [CloudLimits.CONFLICT_DAYS]), the head untouched. */
    fun keepConflict(gameKey: String, upload: SaveUpload, baseRev: Int): CloudVersion

    fun download(gameKey: String, versionId: String): ByteArray

    /** Newest first. */
    fun versions(gameKey: String): List<CloudVersion>
    fun setPinned(gameKey: String, version: CloudVersion, pinned: Boolean)

    fun lease(gameKey: String): CloudLease?
    fun holdLease(gameKey: String)
    fun dropLease(gameKey: String)

    fun devices(): List<CloudDevice>
    fun revoke(did: String)
    fun renameDevice(name: String, appVersion: String)

    fun keepVersions(): Int
    fun setKeepVersions(n: Int)
    /** This account's limits and the space it uses (the defaults, or the admin's override for it). */
    fun account(): CloudAccount

    /** The account may read sprite sheet [sha256] (it sent it, from this device or another: users/{uid}/art/{sha256}). */
    fun hasArt(sha256: String): Boolean
    /** Sends a sprite sheet for the server to check and keep ([CloudArt]); the account can read it once that's done. */
    fun uploadArt(sha256: String, png: ByteArray)
    /** Names the sheet [gameKey]'s sprites are in. */
    fun setGameArt(gameKey: String, art: GameArt)
    /** The account may read rules sheet [sha256] (users/{uid}/rules/{sha256}: [CloudRules]). */
    fun hasRules(sha256: String): Boolean
    /** Sends a ROM hack's rules sheet (gzipped JSON) for the server to check and keep, as [uploadArt]. */
    fun uploadRules(sha256: String, gz: ByteArray)
    /** Names the rules sheet [gameKey]'s save reads with on the website. */
    fun setGameRules(gameKey: String, sheet: String)

    /** The account may read guide sheet [sha256] (users/{uid}/guide/{sha256}: [CloudGuides]). */
    fun hasGuide(sha256: String): Boolean
    /** Sends a game's GUIDE sheet (gzipped JSON, GuideWebSheet) for the server to check and keep, as [uploadRules]. */
    fun uploadGuide(sha256: String, gz: ByteArray)
    /** Names [gameKey]'s guide sheet on the website, with where the save stands in it ([progress]: GuideWebSheet.Progress). */
    fun setGameGuide(gameKey: String, sheet: String, progress: Map<String, Any?>)
    /** [gameKey]'s NUZLOCKE run and SHINY HUNT log for the website ([CloudLogs]); with neither, the document goes. */
    fun setGameLogs(gameKey: String, nuzlocke: String?, hunts: String?)
    /** The account may read region map sheet [sha256] (users/{uid}/map/{sha256}: [CloudMaps]). */
    fun hasMap(sha256: String): Boolean
    /** Sends a game's region map sheet (gzipped JSON with its picture, RegionWebMap) for the server to check and keep. */
    fun uploadMap(sha256: String, gz: ByteArray)
    /** Names [gameKey]'s map sheet on the website, with where the save stands on it ([where]: RegionWebMap.Where, or null). */
    fun setGameMap(gameKey: String, sheet: String, where: Map<String, Any?>?)
    /** LIVE VIEW: [gameKey] as it stands ([fields]: LiveWebState's), [ended] once it closed. False: the server said too
     * soon after the last one (nothing to do: the next change goes). Throws on any other refusal. */
    fun setLive(gameKey: String, fields: Map<String, Any?>, ended: Boolean): Boolean
    /** Names [gameKey]'s item icon sheet on the website ([CloudItems]: a sprite sheet, sent with [uploadArt]): item n in
     * cell n of [count]. */
    fun setGameItems(gameKey: String, sheet: String, count: Int)
    /** The account may read card picture [sha256] (users/{uid}/look/{sha256}: [CloudLooks]). */
    fun hasLook(sha256: String): Boolean
    /** Sends a game's card picture (a PNG, CardWebLook) for the server to check and keep, as [uploadArt]. */
    fun uploadLook(sha256: String, png: ByteArray)
    /** Names [gameKey]'s card picture on the website: where each part is ([parts]: x, y, w, h), its badges (bit i = badge
     * i + 1) and stars; [badgeSheet]: the badges alone as a sprite sheet ([CardWebLook.Look.badgeStrip], sent with
     * [uploadArt]), for friends. Null [sheet]: the game has none (the document goes). */
    fun setGameLook(gameKey: String, sheet: String?, parts: Map<String, List<Int>> = emptyMap(), badges: Int = 0, stars: Int = 0, badgeSheet: String? = null)
    /** The account may read cover [sha256] (it sent those bytes, from this device or another: users/{uid}/cover/{sha256}). */
    fun hasCover(sha256: String): Boolean
    /** Sends a game's cover ([CloudCovers]: PNG, JPEG or WebP as the app got it) for the server to check and keep. */
    fun uploadCover(sha256: String, bytes: ByteArray, contentType: String)
    /** Names the cover [gameKey] shows on the website (one the account holds) and where the library got it. */
    fun setGameCover(gameKey: String, sha256: String, source: String)

    /** [snapshot] as [gameKey]'s RetroAchievements ([CloudAchievements]): its summary and its list, together. */
    fun putAchievements(gameKey: String, snapshot: RaSnapshot)
    /** Every game's achievement counts the account has (CLOUD SAVES' rows). */
    fun achievements(): List<CloudAchievementsInfo>

    /** The settings file a device sent ([putSettings]), or null: SETTINGS > USE CLOUD SETTINGS. */
    fun settings(): CloudSettings?
    /** This device's settings file ([com.pokedaisy.app.SettingsBackup]'s text) as the account's, over any before. */
    fun putSettings(text: String, appVersion: String)

    // ---- FRIENDS and trades (functions/cloud.js' friend / trade calls; firestore.rules' friends, shared, cloudTrades) ----

    /** This account's friend code (shown XXXXX-XXXXX) and the name friends see. */
    fun friendInfo(): FriendInfo
    /** A new code: the old one stops working. */
    fun newFriendCode(): String
    fun setFriendName(name: String): String
    /** Adds the account whose code was typed, on both sides; refusals carry [CloudException.said]. */
    fun addFriend(code: String): CloudFriend
    fun removeFriend(uid: String)
    fun reportFriend(uid: String)
    fun friends(): List<CloudFriend>
    /** What friend [uid] chose to show of their games. */
    fun sharedGames(uid: String): List<SharedGame>
    /** This account's trades, both ways, newest first. */
    fun trades(): List<CloudTrade>
    /** A new offer of [record] (still in the save: escrow) to friend [to]; its id. */
    fun tradeOffer(to: String, record: ByteArray, mon: TradeMon, game: TradeGame): String
    /** One step of a trade (functions/friends.js' TRADE_STEPS); `accepting` carries the answer. */
    fun tradeStep(id: String, state: String, answer: Triple<ByteArray, TradeMon, TradeGame>? = null)
}

data class FriendInfo(val code: String, val name: String, val friends: Int, val max: Int)
data class CloudFriend(val uid: String, val name: String, val since: Long)

/** A Pokémon as a friend or an offer shows it (functions/friends.js' cleanMon). */
data class TradeMon(
    val species: Int, val dex: Int, val level: Int, val name: String, val nickname: String?, val shiny: Boolean, val isEgg: Boolean,
    val types: List<Int>,
) {
    val shown: String get() = nickname ?: name
    fun toMap(): Map<String, Any?> = mapOf("species" to species, "dex" to dex, "level" to level, "name" to name, "nickname" to nickname,
        "shiny" to shiny, "isEgg" to isEgg, "types" to types)
    companion object {
        @Suppress("UNCHECKED_CAST")
        fun of(m: Map<String, Any?>?): TradeMon? = m?.let {
            TradeMon(
                (it["species"] as? Number)?.toInt() ?: return null, (it["dex"] as? Number)?.toInt() ?: 0, (it["level"] as? Number)?.toInt() ?: 1,
                it["name"] as? String ?: "", it["nickname"] as? String, it["shiny"] == true, it["isEgg"] == true,
                (it["types"] as? List<Any?>)?.map { t -> (t as? Number)?.toInt() ?: 0 } ?: listOf(0, 0),
            )
        }
    }
}

/** The game an offer comes from or goes to, and what the other side's checks need of it (functions/friends.js' cleanGame). */
data class TradeGame(
    val key: String, val title: String, val family: String, val national: Boolean, val linkRs: Boolean, val english: Boolean,
    /** A DS game's highest item id (its cart's): the other side checks a held item against it. 0 = not said. */
    val maxItem: Int = 0,
) {
    fun toMap(): Map<String, Any?> = mapOf("key" to key, "title" to title, "family" to family, "national" to national, "linkRs" to linkRs,
        "english" to english, "maxItem" to maxItem)
    companion object {
        fun of(m: Map<String, Any?>?): TradeGame? = m?.let {
            TradeGame(it["key"] as? String ?: "", it["title"] as? String ?: "", it["family"] as? String ?: return null,
                it["national"] == true, it["linkRs"] != false, it["english"] == true, (it["maxItem"] as? Number)?.toInt() ?: 0)
        }
    }
}

/** One side of a trade: the Pokémon, its record while the trade needs it (base64 there), the game. */
data class TradeSideInfo(val record: ByteArray?, val mon: TradeMon?, val game: TradeGame?)

data class CloudTrade(
    val id: String, val from: String, val to: String, val fromName: String, val toName: String, val state: String,
    val offer: TradeSideInfo, val answer: TradeSideInfo?, val updatedAt: Long,
)

/** What a friend sees of one game (users/{uid}/shared/{game}). */
data class SharedGame(
    val key: String, val title: String, val platform: String, val trainer: String?, val playMinutes: Int?, val badges: Int?,
    val dexCaught: Int?, val party: List<TradeMon>, val updatedAt: Long,
)

/** One device's settings file in the cloud, for another device to take on purpose. */
data class CloudSettings(val text: String, val deviceId: String, val deviceName: String, val appVersion: String, val updatedAt: Long)

/**
 * An account's plan and limits ([CloudLimits]' defaults until the server answers) and what it uses: cloud space, saves
 * stored (every game's current save and older ones: a new game needs room for one more), its games.
 */
data class CloudAccount(
    val plan: String = "basic",
    val maxBytes: Long = CloudLimits.DEFAULT_MAX_BYTES,
    val maxSaves: Int = CloudLimits.DEFAULT_MAX_SAVES,
    val maxDevices: Int = CloudLimits.DEFAULT_MAX_DEVICES,
    val usedBytes: Long = 0,
    val saveCount: Int = 0,
    val gameCount: Int = 0,
    /** When a plan with an end (the Free tier) runs out, in millis, or null; [expired]: it has, so nothing new goes up. */
    val until: Long? = null,
    val expired: Boolean = false,
) {
    fun hasRoom(bytes: Long) = usedBytes + bytes <= maxBytes
    /** Room for another game (its first save). Older saves make room by themselves: the oldest go past [maxSaves]. */
    val roomForAGame get() = gameCount < maxSaves
}
