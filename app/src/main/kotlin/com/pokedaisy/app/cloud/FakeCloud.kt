package com.pokedaisy.app.cloud

/**
 * An in-memory cloud with the server's rules (firestore.rules / storage.rules / the functions): a head moves only from
 * the rev it replaces, versions past the account's count are pruned (not pinned ones, not conflicts), revoked
 * devices refused. The sync tests run several "devices" against one, and ui-preview draws the cloud screens
 * over one ([preview]); never touches the network.
 */
class FakeCloud(var now: Long = 1_800_000_000_000L) {
    class Game(var head: CloudHead?, val versions: MutableList<CloudVersion> = mutableListOf(), val blobs: MutableMap<String, ByteArray> = mutableMapOf())

    val games = linkedMapOf<String, Game>()
    val leases = mutableMapOf<String, CloudLease>()
    val devices = linkedMapOf<String, CloudDevice>()
    /** Sprite sheets the account may read (by SHA-256) and each game's sheet. */
    val art = mutableMapOf<String, ByteArray>()
    val gameArt = mutableMapOf<String, GameArt>()
    val rules = mutableMapOf<String, ByteArray>()
    val gameRules = mutableMapOf<String, String>()
    val guides = mutableMapOf<String, ByteArray>()
    val gameGuide = mutableMapOf<String, Pair<String, Map<String, Any?>>>()
    val looks = mutableMapOf<String, ByteArray>()
    val maps = mutableMapOf<String, ByteArray>()
    val gameMap = mutableMapOf<String, Pair<String, Map<String, Any?>?>>()
    val gameLook = mutableMapOf<String, Pair<String, Map<String, List<Int>>>>()
    @Volatile var live: Map<String, Any?>? = null
    val gameItems = mutableMapOf<String, Pair<String, Int>>()
    val gameLogs = mutableMapOf<String, Pair<String?, String?>>()
    /** Covers the account holds (the server's cover/{sha256} + its access records) and which one each game shows (cover, source). */
    val covers = mutableMapOf<String, ByteArray>()
    val gameCovers = mutableMapOf<String, Pair<String, String>>()
    var coverUploads = 0
    /** The server's check takes a while: an upload is held only from the next [hasCover] call on (true = at once). */
    var coversAtOnce = true
    private val coversChecking = mutableMapOf<String, ByteArray>()
    var artUploads = 0
    var keep = CloudLimits.KEEP_DEFAULT
    var settings: CloudSettings? = null
    /** Each game's RetroAchievements and when they last came (the server takes them at most every 10 s). */
    val achievements = linkedMapOf<String, Pair<RaSnapshot, CloudAchievementsInfo>>()
    // FRIENDS: this account's, the games each friend shows, and the trades both ways (functions/friends.js' steps).
    var friendCode = "K7QF2M9XAB"
    var friendName = "Trainer"
    val friends = mutableListOf<CloudFriend>()
    val friendGames = mutableMapOf<String, List<SharedGame>>()
    val trades = mutableListOf<CloudTrade>()
    /** Friend codes other accounts hold, typed into ADD A FRIEND. */
    val codes = mutableMapOf<String, CloudFriend>()
    /** This account's uid, for the trades' from / to. */
    val uid = "me"
    /** The account's limits (the admin's override in tests); usedBytes is worked out from what's stored. */
    var limits = CloudAccount()
    var enabled = true
    var invited = true
    private var ids = 0

    /** Bytes stored: every save version (as the server counts them). */
    fun usedBytes(): Long = games.values.sumOf { g -> g.blobs.values.sumOf { it.size.toLong() } }

    /** A device of this account; [online] false = every call fails as if there were no connection. */
    fun device(name: String, did: String = "did-${devices.size + 1}"): Device {
        devices[did] = CloudDevice(did, name, "Model", "android", "1.6.1", now, false)
        return Device(did, name)
    }

    inner class Device(override val deviceId: String, override val deviceName: String) : CloudApi {
        override val accountUid: String get() = uid
        var online = true

        private fun gate() {
            if (!online) throw CloudException(CloudException.Reason.OFFLINE)
            if (!invited) throw CloudException(CloudException.Reason.NOT_INVITED)
            if (!enabled) throw CloudException(CloudException.Reason.PAUSED)
            if (devices[deviceId]?.revoked != false) throw CloudException(CloudException.Reason.REVOKED)
        }

        override fun serverNow(): Long { gate(); return now }

        override fun heads(): List<CloudHead> { gate(); return games.values.mapNotNull { it.head } }

        override fun head(gameKey: String): CloudHead? { gate(); return games[gameKey]?.head }

        override fun push(gameKey: String, upload: SaveUpload, expected: CloudHead?): CloudHead {
            gate()
            if (upload.bytes.isEmpty() || upload.bytes.size > CloudLimits.maxSave(upload.platform)) throw CloudException(CloudException.Reason.LIMIT)
            if (usedBytes() + upload.bytes.size > limits.maxBytes) throw CloudException(CloudException.Reason.FULL, "space")
            // The rules: a new game only while the account has room for one more save.
            if (games[gameKey]?.head == null && games.values.count { it.head != null } >= limits.maxSaves) throw CloudException(CloudException.Reason.FULL, "saves")
            val g = games.getOrPut(gameKey) { Game(null) }
            if (g.head?.rev != expected?.rev) throw CloudConflict(g.head)
            now += 1000
            val vid = "v${++ids}".padEnd(8, 'x')
            val rev = (expected?.rev ?: 0) + 1
            g.blobs[vid] = upload.bytes.copyOf()
            g.versions += CloudVersion(vid, upload.kind, rev, null, upload.sha1, upload.bytes.size, upload.platform, deviceId, deviceName, now, false, null, upload.summary)
            val h = CloudHead(gameKey, rev, vid, upload.kind, upload.sha1, upload.bytes.size, upload.platform, upload.title,
                deviceId, deviceName, now, "t$now", upload.summary)
            g.head = h
            prune(g)
            return h
        }

        override fun keepConflict(gameKey: String, upload: SaveUpload, baseRev: Int): CloudVersion {
            gate()
            val g = games.getOrPut(gameKey) { Game(null) }
            now += 1000
            val vid = "v${++ids}".padEnd(8, 'x')
            g.blobs[vid] = upload.bytes.copyOf()
            val v = CloudVersion(vid, VersionKind.CONFLICT, null, baseRev, upload.sha1, upload.bytes.size, upload.platform,
                deviceId, deviceName, now, false, now + CloudLimits.CONFLICT_DAYS * 86_400_000L, upload.summary)
            g.versions += v
            return v
        }

        override fun download(gameKey: String, versionId: String): ByteArray {
            gate()
            return games[gameKey]?.blobs?.get(versionId)?.copyOf() ?: throw CloudException(CloudException.Reason.REFUSED, "404")
        }

        override fun versions(gameKey: String): List<CloudVersion> { gate(); return games[gameKey]?.versions.orEmpty().sortedByDescending { it.createdAt } }

        override fun setPinned(gameKey: String, version: CloudVersion, pinned: Boolean) {
            gate()
            val list = games[gameKey]?.versions ?: return
            val i = list.indexOfFirst { it.id == version.id }.takeIf { it >= 0 } ?: return
            list[i] = list[i].copy(pinned = pinned, expireAt = if (pinned) null else list[i].expireAt ?: if (list[i].kind == VersionKind.CONFLICT) now + CloudLimits.CONFLICT_DAYS * 86_400_000L else null)
        }

        override fun lease(gameKey: String): CloudLease? { gate(); return leases[gameKey] }
        override fun holdLease(gameKey: String) { gate(); leases[gameKey] = CloudLease(deviceId, deviceName, now) }
        override fun dropLease(gameKey: String) { gate(); if (leases[gameKey]?.deviceId == deviceId) leases.remove(gameKey) }

        override fun devices(): List<CloudDevice> { gate(); return devices.values.toList() }
        override fun revoke(did: String) { gate(); devices[did]?.let { devices[did] = it.copy(revoked = true) } }
        override fun renameDevice(name: String, appVersion: String) {
            gate(); devices[deviceId]?.let { devices[deviceId] = it.copy(name = name, appVersion = appVersion, lastSeen = now) }
        }

        override fun putAchievements(gameKey: String, snapshot: RaSnapshot) {
            gate()
            val before = achievements[gameKey]?.second
            if (before != null && now - before.updatedAt < 10_000) throw CloudException(CloudException.Reason.REFUSED, "achievements: too soon")
            achievements[gameKey] = snapshot to CloudAchievementsInfo(gameKey, snapshot.gameId, snapshot.counts, deviceName, now)
        }
        override fun achievements(): List<CloudAchievementsInfo> { gate(); return achievements.values.map { it.second } }

        override fun settings(): CloudSettings? { gate(); return settings }
        override fun putSettings(text: String, appVersion: String) {
            gate()
            if (text.length > CloudLimits.MAX_SETTINGS) throw CloudException(CloudException.Reason.LIMIT, "settings too big")
            settings = CloudSettings(text, deviceId, deviceName, appVersion, now)
        }

        override fun friendInfo(): FriendInfo { gate(); return FriendInfo("${friendCode.take(5)}-${friendCode.drop(5)}", friendName, friends.size, 50) }
        override fun newFriendCode(): String { gate(); friendCode = "N3WC0D3XYZ"; return "N3WC0-D3XYZ" }
        override fun setFriendName(name: String): String { gate(); friendName = name.trim(); return friendName }
        override fun addFriend(code: String): CloudFriend {
            gate()
            val f = codes[code.uppercase().replace("-", "")] ?: throw CloudException(CloudException.Reason.REFUSED, "addFriend", said = "no such code")
            if (friends.any { it.uid == f.uid }) throw CloudException(CloudException.Reason.REFUSED, "addFriend", said = "already friends")
            friends += f.copy(since = now)
            return f
        }
        override fun removeFriend(uid: String) {
            gate()
            friends.removeAll { it.uid == uid }
            trades.replaceAll { if (it.state == "offered" && (it.from == uid || it.to == uid)) it.copy(state = "declined") else it }
        }
        override fun reportFriend(uid: String) = removeFriend(uid)
        override fun friends(): List<CloudFriend> { gate(); return friends.toList() }
        override fun sharedGames(uid: String): List<SharedGame> { gate(); return friendGames[uid].orEmpty() }
        override fun trades(): List<CloudTrade> { gate(); return trades.sortedByDescending { it.updatedAt } }
        override fun tradeOffer(to: String, record: ByteArray, mon: TradeMon, game: TradeGame): String {
            gate()
            val f = friends.firstOrNull { it.uid == to } ?: throw CloudException(CloudException.Reason.REFUSED, "tradeOffer", said = "not friends")
            val id = "trade${trades.size + 1}xxxxxx"
            trades += CloudTrade(id, uid, to, friendName, f.name, "escrow", TradeSideInfo(record, mon, game), null, now)
            return id
        }
        override fun tradeStep(id: String, state: String, answer: Triple<ByteArray, TradeMon, TradeGame>?) {
            gate()
            val i = trades.indexOfFirst { it.id == id }
            val t = trades.getOrNull(i) ?: throw CloudException(CloudException.Reason.REFUSED, "tradeStep", said = "no such trade")
            val role = if (t.from == uid) "from" else "to"
            if (state !in (TRADE_STEPS[role]?.get(t.state) ?: emptyList())) throw CloudException(CloudException.Reason.REFUSED, "tradeStep", said = "moved: ${t.state}")
            trades[i] = when (state) {
                "accepting" -> t.copy(state = state, answer = answer?.let { (r, m, g) -> TradeSideInfo(r, m, g) }, updatedAt = now)
                "offered" -> t.copy(state = state, answer = if (role == "to") null else t.answer, updatedAt = now)
                "closed", "done" -> t.copy(state = state, offer = t.offer.copy(record = null), answer = t.answer?.copy(record = null), updatedAt = now)
                else -> t.copy(state = state, updatedAt = now)
            }
        }

        override fun keepVersions(): Int { gate(); return keep }
        override fun setKeepVersions(n: Int) { gate(); require(n in 1..CloudLimits.MAX_KEEP); keep = n }
        override fun account(): CloudAccount {
            gate()
            return limits.copy(usedBytes = usedBytes(), saveCount = games.values.sumOf { it.versions.size }, gameCount = games.values.count { it.head != null })
        }

        override fun hasArt(sha256: String): Boolean { gate(); return sha256 in art }
        override fun uploadArt(sha256: String, png: ByteArray) {
            gate()
            artUploads++
            // The server's check (functions/art.js): the name must be the file's SHA-256.
            if (SpriteSheet.sha256(png) == sha256 && png.size <= CloudLimits.MAX_ART) art[sha256] = png
        }
        override fun setGameArt(gameKey: String, art: GameArt) { gate(); gameArt[gameKey] = art }
        override fun hasRules(sha256: String): Boolean { gate(); return sha256 in rules }
        override fun uploadRules(sha256: String, gz: ByteArray) {
            gate()
            if (SpriteSheet.sha256(gz) == sha256 && gz.size <= CloudLimits.MAX_RULES) rules[sha256] = gz
        }
        override fun setGameRules(gameKey: String, sheet: String) { gate(); gameRules[gameKey] = sheet }
        override fun hasGuide(sha256: String): Boolean { gate(); return sha256 in guides }
        override fun uploadGuide(sha256: String, gz: ByteArray) {
            gate()
            if (SpriteSheet.sha256(gz) == sha256 && gz.size <= CloudLimits.MAX_GUIDE) guides[sha256] = gz
        }
        override fun setGameGuide(gameKey: String, sheet: String, progress: Map<String, Any?>) { gate(); gameGuide[gameKey] = sheet to progress }
        override fun hasMap(sha256: String): Boolean { gate(); return sha256 in maps }
        override fun uploadMap(sha256: String, gz: ByteArray) { gate(); maps[sha256] = gz }
        override fun setGameMap(gameKey: String, sheet: String, where: Map<String, Any?>?) { gate(); gameMap[gameKey] = sheet to where }
        override fun setLive(gameKey: String, fields: Map<String, Any?>, ended: Boolean): Boolean {
            gate(); live = fields + mapOf("game" to gameKey, "state" to if (ended) "ended" else "playing"); return true
        }
        override fun setGameItems(gameKey: String, sheet: String, count: Int) { gate(); gameItems[gameKey] = sheet to count }
        override fun hasLook(sha256: String): Boolean { gate(); return sha256 in looks }
        override fun uploadLook(sha256: String, png: ByteArray) { gate(); looks[sha256] = png }
        override fun setGameLook(gameKey: String, sheet: String?, parts: Map<String, List<Int>>, badges: Int, stars: Int, badgeSheet: String?) {
            gate(); if (sheet == null) gameLook.remove(gameKey) else gameLook[gameKey] = sheet to parts
        }
        override fun setGameLogs(gameKey: String, nuzlocke: String?, hunts: String?) {
            gate()
            if (nuzlocke == null && hunts == null) gameLogs.remove(gameKey) else gameLogs[gameKey] = nuzlocke to hunts
        }
        override fun hasCover(sha256: String): Boolean {
            gate()
            coversChecking.remove(sha256)?.let { covers[sha256] = it; return false }
            return sha256 in covers
        }
        override fun uploadCover(sha256: String, bytes: ByteArray, contentType: String) {
            gate()
            coverUploads++
            // The server's check (functions/art.js' coverRefusal): the name is the file's SHA-256, an image within the caps.
            val img = CoverImage.of(bytes)
            if (SpriteSheet.sha256(bytes) != sha256 || bytes.size > CloudLimits.MAX_COVER || img == null || !img.fits) return
            if (coversAtOnce) covers[sha256] = bytes else coversChecking[sha256] = bytes
        }
        override fun setGameCover(gameKey: String, sha256: String, source: String) {
            gate()
            // firestore.rules: only a cover the account holds, from the list of sources.
            if (sha256 !in covers || source !in CloudCovers.SOURCES) throw CloudException(CloudException.Reason.REFUSED)
            gameCovers[gameKey] = sha256 to source
        }

    }

    /** The functions' pruning: the game's newest [keep], then the account's maxSaves (the oldest older versions go). */
    private fun prune(g: Game) {
        val heads = g.versions.filter { it.kind != VersionKind.CONFLICT }.sortedByDescending { it.createdAt }
        val gone = heads.drop(keep).filter { !it.pinned && it.id != g.head?.versionId }.map { it.id }.toSet()
        g.versions.removeAll { it.id in gone }
        gone.forEach { g.blobs.remove(it) }
        val all = games.values.flatMap { game -> game.versions.map { game to it } }
        val over = all.size - limits.maxSaves
        if (over > 0) {
            all.filter { (game, v) -> !v.pinned && v.id != game.head?.versionId }
                .sortedWith(compareBy({ it.second.kind == VersionKind.CONFLICT }, { it.second.createdAt }))
                .take(over)
                .forEach { (game, v) -> game.versions.remove(v); game.blobs.remove(v.id) }
        }
    }

    companion object {
        /** functions/friends.js' TRADE_STEPS: who may move a trade from which state to which. */
        val TRADE_STEPS = mapOf(
            "from" to mapOf("escrow" to listOf("offered", "returning"), "offered" to listOf("returning"), "declined" to listOf("returning"),
                "returning" to listOf("closed"), "accepted" to listOf("done")),
            "to" to mapOf("offered" to listOf("declined", "accepting"), "accepting" to listOf("offered", "accepted")),
        )

        /** The cloud ui-preview's shots draw: two devices, a few games, one in conflict. */
        fun preview(): FakeCloud = FakeCloud().apply {
            val thor = device("AYN Thor", "thor")
            val phone = device("Pixel 8", "phone")
            fun save(d: Device, key: String, title: String, mins: Int, badges: Int, b: Byte) =
                d.push(key, SaveUpload(ByteArray(131072) { b }, key.take(39) + b, "gba", title,
                    SaveSummary("RED", 12345, mins, badges, 120, 88, mins.toLong())), d.head(key))
            save(thor, "1".repeat(40), "FireRed", 1260, 5, 1)
            save(phone, "1".repeat(40), "FireRed", 1335, 6, 2)
            save(thor, "2".repeat(40), "Emerald", 600, 3, 3)
            save(thor, "3".repeat(40), "Crystal", 210, 2, 4)
            leases["2".repeat(40)] = CloudLease("phone", "Pixel 8", now)
            val set = RaSnapshot(515, "FireRed", "red", List(80) { CloudAchievement(it + 1, "Achievement ${it + 1}", "", 5, if (it < 23) 1 else 0, 0, null) })
            achievements["1".repeat(40)] = set to CloudAchievementsInfo("1".repeat(40), 515, set.counts, "AYN Thor", now)
        }
    }
}
