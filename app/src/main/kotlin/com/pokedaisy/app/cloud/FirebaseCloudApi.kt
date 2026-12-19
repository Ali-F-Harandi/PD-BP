package com.pokedaisy.app.cloud

import com.pokedaisy.app.cloud.FirestoreJson.Ts
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.security.SecureRandom
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * [CloudApi] over Firebase's REST APIs: Firestore for the heads, versions, leases, devices and ROM slots, Cloud Storage
 * for the bytes. Every request carries this device's ID token (its `did` claim is what the rules check). A refusal is
 * explained by asking `cloudStatus` (removed from the list, paused, this device revoked) so the screens can say why.
 */
class FirebaseCloudApi(
    private val auth: CloudAuth,
    private val transport: HttpTransport,
    override val deviceName: String,
    private val clock: () -> Long = System::currentTimeMillis,
) : CloudApi {
    private val e get() = auth.endpoints
    private val session get() = auth.session ?: throw CloudException(CloudException.Reason.SIGNED_OUT)
    private val uid get() = session.uid
    override val deviceId get() = session.did
    override val accountUid get() = session.uid
    private val userDoc get() = "projects/${e.project}/databases/(default)/documents/users/$uid"
    private val userUrl get() = "${e.documents}/users/$uid"

    /** Server time minus ours, from the last answer's Date header. */
    @Volatile private var skew = 0L

    override fun serverNow() = clock() + skew

    // ---- saves ----

    override fun heads(): List<CloudHead> = list("$userUrl/games").map(::head)

    override fun head(gameKey: String): CloudHead? = get("$userUrl/games/$gameKey")?.let(::head)

    override fun push(gameKey: String, upload: SaveUpload, expected: CloudHead?): CloudHead {
        checkSize(upload)
        val vid = newId()
        putBlob("users/$uid/saves/$gameKey/$vid", upload.bytes, "application/octet-stream", null)
        val rev = (expected?.rev ?: 0) + 1
        val version = mapOf(
            "kind" to upload.kind.id, "rev" to rev, "sha1" to upload.sha1, "size" to upload.bytes.size,
            "platform" to upload.platform, "deviceId" to deviceId, "deviceName" to deviceName.take(40), "pinned" to false,
        ) + (upload.summary?.takeIf { !it.empty }?.let { mapOf("summary" to it.toMap()) } ?: emptyMap())
        val head = mapOf(
            "rev" to rev, "parentRev" to (expected?.rev ?: 0), "versionId" to vid, "kind" to upload.kind.id,
            "sha1" to upload.sha1, "size" to upload.bytes.size, "platform" to upload.platform, "title" to upload.title.take(80),
            "deviceId" to deviceId, "deviceName" to deviceName.take(40),
        ) + (upload.summary?.takeIf { !it.empty }?.let { mapOf("summary" to it.toMap()) } ?: emptyMap())
        val writes = JSONArray()
            .put(FirestoreJson.write("$userDoc/games/$gameKey/versions/$vid", version, mask = false, serverTime = listOf("createdAt"), exists = false))
            .put(FirestoreJson.write(
                "$userDoc/games/$gameKey", head, mask = false, serverTime = listOf("updatedAt"),
                exists = if (expected == null) false else null, updateTime = expected?.updateTime,
            ))
        val r = commit(writes)
        if (!r.ok) {
            // Lost the race, or a stale device: the head isn't [expected] any more. A head that's still it means a
            // refusal of another kind (writing too often, removed, paused).
            val now = head(gameKey)
            if (now?.rev != expected?.rev) throw CloudConflict(now)
            throw refusal(r)
        }
        return head(gameKey) ?: throw CloudException(CloudException.Reason.OFFLINE, "head gone")
    }

    override fun keepConflict(gameKey: String, upload: SaveUpload, baseRev: Int): CloudVersion {
        checkSize(upload)
        val vid = newId()
        putBlob("users/$uid/saves/$gameKey/$vid", upload.bytes, "application/octet-stream", null)
        val expire = serverNow() + CloudLimits.CONFLICT_DAYS * 86_400_000L
        val fields = mapOf(
            "kind" to VersionKind.CONFLICT.id, "baseRev" to baseRev, "sha1" to upload.sha1, "size" to upload.bytes.size,
            "platform" to upload.platform, "deviceId" to deviceId, "deviceName" to deviceName.take(40), "pinned" to false,
            "expireAt" to Ts(expire),
        ) + (upload.summary?.takeIf { !it.empty }?.let { mapOf("summary" to it.toMap()) } ?: emptyMap())
        val r = commit(JSONArray().put(FirestoreJson.write(
            "$userDoc/games/$gameKey/versions/$vid", fields, mask = false, serverTime = listOf("createdAt"), exists = false,
        )))
        if (!r.ok) throw refusal(r)
        return CloudVersion(vid, VersionKind.CONFLICT, null, baseRev, upload.sha1, upload.bytes.size, upload.platform,
            deviceId, deviceName, serverNow(), false, expire, upload.summary)
    }

    override fun download(gameKey: String, versionId: String): ByteArray {
        val r = send(HttpRequest("GET", blobUrl("users/$uid/saves/$gameKey/$versionId") + "?alt=media", storageAuth()))
        if (!r.ok) throw refusal(r)
        return r.body
    }

    override fun versions(gameKey: String): List<CloudVersion> =
        list("$userUrl/games/$gameKey/versions").map { d ->
            CloudVersion(
                id = d.id, kind = VersionKind.of(d.str("kind")), rev = d.int("rev"), baseRev = d.int("baseRev"),
                sha1 = d.str("sha1").orEmpty(), size = d.int("size") ?: 0, platform = d.str("platform").orEmpty(),
                deviceId = d.str("deviceId").orEmpty(), deviceName = d.str("deviceName").orEmpty(),
                createdAt = d.time("createdAt") ?: 0, pinned = d.bool("pinned") == true, expireAt = d.time("expireAt"),
                summary = SaveSummary.of(d.map("summary")),
            )
        }.sortedByDescending { it.createdAt }

    override fun setPinned(gameKey: String, version: CloudVersion, pinned: Boolean) {
        val fields = buildMap<String, Any?> {
            put("pinned", pinned)
            if (!pinned && version.kind == VersionKind.CONFLICT) put("expireAt", Ts(serverNow() + CloudLimits.CONFLICT_DAYS * 86_400_000L))
        }
        // Pinning drops a conflict's expiry: a field named in the mask but not sent is deleted.
        val delete = if (pinned) listOf("expireAt") else emptyList()
        val r = commit(JSONArray().put(FirestoreJson.write("$userDoc/games/$gameKey/versions/${version.id}", fields, delete = delete)))
        if (!r.ok) throw refusal(r)
    }

    // ---- "open on <device>" ----

    override fun lease(gameKey: String): CloudLease? = get("$userUrl/leases/$gameKey")?.let {
        CloudLease(it.str("deviceId").orEmpty(), it.str("deviceName").orEmpty(), it.time("heartbeat") ?: 0)
    }

    override fun holdLease(gameKey: String) {
        val r = commit(JSONArray().put(FirestoreJson.write(
            "$userDoc/leases/$gameKey", mapOf("deviceId" to deviceId, "deviceName" to deviceName.take(40)),
            mask = false, serverTime = listOf("heartbeat"),
        )))
        if (!r.ok && r.code != 403) throw refusal(r)   // 403: a heartbeat under 20 s after the last; harmless
    }

    override fun dropLease(gameKey: String) {
        val l = lease(gameKey) ?: return
        if (l.deviceId != deviceId) return
        send(HttpRequest("DELETE", "$userUrl/leases/$gameKey", bearer()))
    }

    // ---- devices and settings ----

    override fun devices(): List<CloudDevice> = list("$userUrl/devices").map {
        CloudDevice(it.id, it.str("name").orEmpty(), it.str("model").orEmpty(), it.str("platform").orEmpty(),
            it.str("appVersion").orEmpty(), it.time("lastSeen"), it.bool("revoked") == true)
    }

    override fun revoke(did: String) {
        val r = commit(JSONArray().put(FirestoreJson.write("$userDoc/devices/$did", mapOf("revoked" to true))))
        if (!r.ok) throw refusal(r)
    }

    override fun renameDevice(name: String, appVersion: String) {
        val w = FirestoreJson.write("$userDoc/devices/$deviceId", mapOf("name" to name.take(40), "appVersion" to appVersion.take(20)))
        w.put("updateTransforms", JSONArray().put(JSONObject().put("fieldPath", "lastSeen").put("setToServerValue", "REQUEST_TIME")))
        val r = commit(JSONArray().put(w))
        if (!r.ok) throw refusal(r)
    }

    override fun keepVersions(): Int = get(userUrl)?.int("keepVersions")?.takeIf { it in 1..CloudLimits.MAX_KEEP } ?: CloudLimits.KEEP_DEFAULT

    override fun setKeepVersions(n: Int) {
        require(n in 1..CloudLimits.MAX_KEEP)
        val r = commit(JSONArray().put(FirestoreJson.write(userDoc, mapOf("keepVersions" to n), mask = false, serverTime = listOf("updatedAt"))))
        if (!r.ok) throw refusal(r)
    }

    override fun putAchievements(gameKey: String, snapshot: RaSnapshot) {
        val summary = snapshot.summaryFields() + mapOf("deviceId" to deviceId, "deviceName" to deviceName.take(40))
        val r = commit(JSONArray()
            .put(FirestoreJson.write("$userDoc/achievements/$gameKey", summary, mask = false, serverTime = listOf("updatedAt")))
            .put(FirestoreJson.write("$userDoc/achievements/$gameKey/list/current", mapOf("items" to snapshot.itemFields()),
                mask = false, serverTime = listOf("updatedAt"))))
        if (!r.ok) throw refusal(r)
    }

    override fun achievements(): List<CloudAchievementsInfo> = list("$userUrl/achievements").map {
        CloudAchievementsInfo(it.id, it.int("gameId") ?: 0,
            RaCounts(it.int("total") ?: 0, it.int("unlocked") ?: 0, it.int("points") ?: 0, it.int("pointsUnlocked") ?: 0),
            it.str("deviceName").orEmpty(), it.time("updatedAt") ?: 0)
    }

    override fun settings(): CloudSettings? = get("$userUrl/settings/current")?.let {
        CloudSettings(it.str("text").orEmpty(), it.str("deviceId").orEmpty(), it.str("deviceName").orEmpty(), it.str("appVersion").orEmpty(), it.time("updatedAt") ?: 0)
    }

    override fun putSettings(text: String, appVersion: String) {
        if (text.length > CloudLimits.MAX_SETTINGS) throw CloudException(CloudException.Reason.LIMIT, "settings too big")
        val fields = mapOf("text" to text, "deviceId" to deviceId, "deviceName" to deviceName.take(40), "appVersion" to appVersion.take(20))
        val r = commit(JSONArray().put(FirestoreJson.write("$userDoc/settings/current", fields, mask = false, serverTime = listOf("updatedAt"))))
        if (!r.ok) throw refusal(r)
    }

    // ---- friends and trades ----

    private fun callFn(name: String, data: JSONObject = JSONObject()): JSONObject = auth.call(name, data, auth.idToken())

    override fun friendInfo(): FriendInfo = callFn("friendInfo").let {
        FriendInfo(it.optString("code"), it.optString("name"), it.optInt("friends"), it.optInt("max"))
    }

    override fun newFriendCode(): String = callFn("newFriendCode").optString("code")

    override fun setFriendName(name: String): String = callFn("setFriendName", JSONObject().put("name", name)).optString("name")

    override fun addFriend(code: String): CloudFriend = callFn("addFriend", JSONObject().put("code", code)).let {
        CloudFriend(it.optString("uid"), it.optString("name"), serverNow())
    }

    override fun removeFriend(uid: String) { callFn("removeFriend", JSONObject().put("uid", uid)) }

    override fun reportFriend(uid: String) { callFn("reportFriend", JSONObject().put("uid", uid).put("reason", "other")) }

    override fun friends(): List<CloudFriend> = list("$userUrl/friends").map {
        CloudFriend(it.id, it.str("name").orEmpty(), it.time("since") ?: 0)
    }.sortedBy { it.name.lowercase() }

    @Suppress("UNCHECKED_CAST")
    override fun sharedGames(uid: String): List<SharedGame> = list("${e.documents}/users/$uid/shared").map {
        val s = it.map("summary").orEmpty()
        SharedGame(
            it.id, it.str("title").orEmpty(), it.str("platform").orEmpty(), s["trainer"] as? String, (s["playMinutes"] as? Number)?.toInt(),
            (s["badges"] as? Number)?.toInt(), (s["dexCaught"] as? Number)?.toInt(),
            (it.fields["party"] as? List<Any?>).orEmpty().mapNotNull { m -> TradeMon.of(m as? Map<String, Any?>) }, it.time("updatedAt") ?: 0,
        )
    }.sortedByDescending { it.updatedAt }

    override fun trades(): List<CloudTrade> =
        (query("cloudTrades", "from", uid) + query("cloudTrades", "to", uid)).map(::trade).sortedByDescending { it.updatedAt }

    override fun tradeOffer(to: String, record: ByteArray, mon: TradeMon, game: TradeGame): String =
        callFn("tradeOffer", JSONObject().put("to", to).put("record", b64(record)).put("mon", JSONObject(mon.toMap())).put("game", JSONObject(game.toMap())))
            .optString("id")

    override fun tradeStep(id: String, state: String, answer: Triple<ByteArray, TradeMon, TradeGame>?) {
        val data = JSONObject().put("id", id).put("state", state)
        answer?.let { (record, mon, game) -> data.put("record", b64(record)).put("mon", JSONObject(mon.toMap())).put("game", JSONObject(game.toMap())) }
        callFn("tradeStep", data)
    }

    private fun b64(bytes: ByteArray) = java.util.Base64.getEncoder().encodeToString(bytes)

    @Suppress("UNCHECKED_CAST")
    private fun trade(d: FirestoreJson.Doc): CloudTrade {
        fun side(m: Map<String, Any?>?): TradeSideInfo? = m?.let {
            TradeSideInfo((it["record"] as? String)?.let { r -> runCatching { java.util.Base64.getDecoder().decode(r) }.getOrNull() },
                TradeMon.of(it["mon"] as? Map<String, Any?>), TradeGame.of(it["game"] as? Map<String, Any?>))
        }
        return CloudTrade(
            d.id, d.str("from").orEmpty(), d.str("to").orEmpty(), d.str("fromName").orEmpty(), d.str("toName").orEmpty(), d.str("state").orEmpty(),
            side(d.map("offer")) ?: TradeSideInfo(null, null, null), side(d.map("answer")), d.time("updatedAt") ?: 0,
        )
    }

    /** The documents of [collection] whose [field] is [value] (a runQuery: rules prove the reader may see each). */
    private fun query(collection: String, field: String, value: String): List<FirestoreJson.Doc> {
        val q = JSONObject().put("structuredQuery", JSONObject()
            .put("from", JSONArray().put(JSONObject().put("collectionId", collection)))
            .put("where", JSONObject().put("fieldFilter", JSONObject()
                .put("field", JSONObject().put("fieldPath", field)).put("op", "EQUAL").put("value", FirestoreJson.value(value)))))
        val r = send(HttpRequest("POST", "${e.documents}:runQuery", bearer() + mapOf("Content-Type" to "application/json"), q.toString().toByteArray()))
        if (!r.ok) throw refusal(r)
        val a = JSONArray(String(r.body))
        return (0 until a.length()).mapNotNull { a.getJSONObject(it).optJSONObject("document")?.let(FirestoreJson::doc) }
    }

    /** The account's limits and space, from the cloudStatus call (the app can't read its gate document itself). */
    override fun account(): CloudAccount {
        val s = auth.status()
        val l = s.optJSONObject("limits") ?: JSONObject()
        val d = CloudAccount()
        return CloudAccount(
            plan = s.optString("plan", d.plan),
            maxBytes = l.optLong("maxBytes", d.maxBytes),
            maxSaves = l.optInt("maxSaves", d.maxSaves),
            maxDevices = l.optInt("maxDevices", d.maxDevices),
            usedBytes = s.optLong("usedBytes", 0),
            saveCount = s.optInt("saveCount", 0),
            gameCount = s.optInt("gameCount", 0),
            until = if (s.isNull("until")) null else s.optLong("until").takeIf { it > 0 },
            expired = s.optBoolean("expired", false),
        )
    }

    // ---- sprites ----

    override fun hasArt(sha256: String): Boolean = get("$userUrl/art/$sha256") != null

    override fun uploadArt(sha256: String, png: ByteArray) {
        require(sha256.matches(Regex("[0-9a-f]{64}")) && png.size <= CloudLimits.MAX_ART)
        putBlob("users/$uid/art-incoming/$sha256", png, "image/png", null)
    }

    override fun setGameArt(gameKey: String, art: GameArt) {
        val fields = mapOf("sheet" to art.sheet, "cols" to art.cols, "cell" to art.cell, "count" to art.count, "egg" to art.egg)
        val r = commit(JSONArray().put(FirestoreJson.write("$userDoc/gameArt/$gameKey", fields, mask = false, serverTime = listOf("updatedAt"))))
        if (!r.ok) throw refusal(r)
    }

    override fun hasRules(sha256: String): Boolean = get("$userUrl/rules/$sha256") != null

    override fun uploadRules(sha256: String, gz: ByteArray) {
        require(sha256.matches(Regex("[0-9a-f]{64}")) && gz.size <= CloudLimits.MAX_RULES)
        putBlob("users/$uid/rules-incoming/$sha256", gz, "application/gzip", null)
    }

    override fun setGameRules(gameKey: String, sheet: String) {
        val r = commit(JSONArray().put(FirestoreJson.write("$userDoc/gameRules/$gameKey", mapOf("sheet" to sheet), mask = false, serverTime = listOf("updatedAt"))))
        if (!r.ok) throw refusal(r)
    }

    override fun hasGuide(sha256: String): Boolean = get("$userUrl/guide/$sha256") != null

    override fun uploadGuide(sha256: String, gz: ByteArray) {
        require(sha256.matches(Regex("[0-9a-f]{64}")) && gz.size <= CloudLimits.MAX_GUIDE)
        putBlob("users/$uid/guide-incoming/$sha256", gz, "application/gzip", null)
    }

    override fun setGameLogs(gameKey: String, nuzlocke: String?, hunts: String?) {
        val name = "$userDoc/gameLogs/$gameKey"
        val fields = buildMap<String, Any?> { nuzlocke?.let { put("nuzlocke", it) }; hunts?.let { put("hunts", it) } }
        val write = if (fields.isEmpty()) JSONObject().put("delete", name)
        else FirestoreJson.write(name, fields, mask = false, serverTime = listOf("updatedAt"))
        val r = commit(JSONArray().put(write))
        if (!r.ok) throw refusal(r)
    }

    override fun hasMap(sha256: String): Boolean = get("$userUrl/map/$sha256") != null

    override fun uploadMap(sha256: String, gz: ByteArray) {
        require(sha256.matches(Regex("[0-9a-f]{64}")) && gz.size <= CloudLimits.MAX_MAP)
        putBlob("users/$uid/map-incoming/$sha256", gz, "application/gzip", null)
    }

    override fun setGameMap(gameKey: String, sheet: String, where: Map<String, Any?>?) {
        val fields = buildMap<String, Any?> { put("sheet", sheet); where?.let { put("where", it) } }
        val r = commit(JSONArray().put(FirestoreJson.write("$userDoc/gameMap/$gameKey", fields, mask = false, serverTime = listOf("updatedAt"))))
        if (!r.ok) throw refusal(r)
    }

    override fun setLive(gameKey: String, fields: Map<String, Any?>, ended: Boolean): Boolean {
        require(gameKey.matches(Regex("[0-9a-f]{40}")))
        val doc = fields + mapOf("game" to gameKey, "state" to if (ended) "ended" else "playing")
        val r = commit(JSONArray().put(FirestoreJson.write("$userDoc/live/now", doc, mask = false, serverTime = listOf("updatedAt"))))
        if (r.ok) return true
        if (r.code == 403 && !ended) return false   // under 4 s after the last
        throw refusal(r)
    }

    override fun setGameItems(gameKey: String, sheet: String, count: Int) {
        require(sheet.matches(Regex("[0-9a-f]{64}")) && count in 1..2048)
        val fields = mapOf("sheet" to sheet, "count" to count)
        val r = commit(JSONArray().put(FirestoreJson.write("$userDoc/gameItems/$gameKey", fields, mask = false, serverTime = listOf("updatedAt"))))
        if (!r.ok) throw refusal(r)
    }

    override fun hasLook(sha256: String): Boolean = get("$userUrl/look/$sha256") != null

    override fun uploadLook(sha256: String, png: ByteArray) {
        require(sha256.matches(Regex("[0-9a-f]{64}")) && png.size <= CloudLimits.MAX_LOOK)
        putBlob("users/$uid/look-incoming/$sha256", png, "image/png", null)
    }

    override fun setGameLook(gameKey: String, sheet: String?, parts: Map<String, List<Int>>, badges: Int, stars: Int, badgeSheet: String?) {
        val name = "$userDoc/gameLook/$gameKey"
        val fields = buildMap<String, Any?> {
            put("sheet", sheet); put("parts", parts); put("badges", badges); put("stars", stars)
            badgeSheet?.takeIf { it.matches(Regex("[0-9a-f]{64}")) }?.let { put("badgeSheet", it) }
        }
        val write = if (sheet == null) JSONObject().put("delete", name)
        else FirestoreJson.write(name, fields, mask = false, serverTime = listOf("updatedAt"))
        val r = commit(JSONArray().put(write))
        if (!r.ok) throw refusal(r)
    }

    override fun setGameGuide(gameKey: String, sheet: String, progress: Map<String, Any?>) {
        val r = commit(JSONArray().put(FirestoreJson.write("$userDoc/gameGuide/$gameKey", mapOf("sheet" to sheet, "progress" to progress),
            mask = false, serverTime = listOf("updatedAt"))))
        if (!r.ok) throw refusal(r)
    }

    // ---- covers ----

    override fun hasCover(sha256: String): Boolean = get("$userUrl/cover/$sha256") != null

    override fun uploadCover(sha256: String, bytes: ByteArray, contentType: String) {
        require(sha256.matches(Regex("[0-9a-f]{64}")) && bytes.size <= CloudLimits.MAX_COVER && contentType in CoverImage.TYPES)
        putBlob("users/$uid/cover-incoming/$sha256", bytes, contentType, null)
    }

    override fun setGameCover(gameKey: String, sha256: String, source: String) {
        val fields = mapOf("cover" to sha256, "source" to source)
        val r = commit(JSONArray().put(FirestoreJson.write("$userDoc/gameCover/$gameKey", fields, mask = false, serverTime = listOf("updatedAt"))))
        if (!r.ok) throw refusal(r)
    }

    // ---- the plumbing ----

    private fun checkSize(u: SaveUpload) {
        if (u.bytes.isEmpty() || u.bytes.size > CloudLimits.maxSave(u.platform)) throw CloudException(CloudException.Reason.LIMIT, "size")
    }

    private fun bearer() = mapOf("Authorization" to "Bearer ${auth.idToken()}")
    private fun storageAuth() = mapOf("Authorization" to "Firebase ${auth.idToken()}")

    private fun blobUrl(path: String) = "${e.storage}/b/${e.bucket}/o/${CloudAuth.enc(path)}"

    private fun putBlob(path: String, bytes: ByteArray, type: String, metadata: Map<String, String>?) {
        val r = send(HttpRequest(
            "POST", "${e.storage}/b/${e.bucket}/o?name=${CloudAuth.enc(path)}",
            storageAuth() + mapOf("Content-Type" to type), bytes,
        ))
        if (!r.ok) throw refusal(r)
    }

    private fun commit(writes: JSONArray): HttpResponse =
        send(HttpRequest("POST", "${e.documents}:commit", bearer() + mapOf("Content-Type" to "application/json"),
            JSONObject().put("writes", writes).toString().toByteArray()))

    private fun get(url: String): FirestoreJson.Doc? {
        val r = send(HttpRequest("GET", url, bearer()))
        if (r.code == 404) return null
        if (!r.ok) throw refusal(r)
        return FirestoreJson.doc(r.json())
    }

    private fun list(url: String): List<FirestoreJson.Doc> {
        val out = ArrayList<FirestoreJson.Doc>()
        var page: String? = null
        do {
            val r = send(HttpRequest("GET", "$url?pageSize=300" + (page?.let { "&pageToken=${CloudAuth.enc(it)}" } ?: ""), bearer()))
            if (!r.ok) throw refusal(r)
            val j = r.json()
            out += FirestoreJson.docs(j)
            page = j.optString("nextPageToken").takeIf { it.isNotEmpty() }
        } while (page != null)
        return out
    }

    private fun send(request: HttpRequest): HttpResponse {
        val r = try {
            transport.send(request, null)
        } catch (x: IOException) {
            throw CloudException(CloudException.Reason.OFFLINE, "offline", x)
        }
        r.header("Date")?.let { d ->
            runCatching { ZonedDateTime.parse(d, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }
                .onSuccess { skew = it - clock() }
        }
        if (r.code >= 500) throw CloudException(CloudException.Reason.OFFLINE, "server ${r.code}")
        return r
    }

    /** Why the server said no: a 401 / 403 is asked about (removed, paused, this device revoked), the rest by code. */
    private fun refusal(r: HttpResponse): CloudException {
        // The server's own words (Firestore / Storage put no data or tokens there), for the log.
        val said = runCatching { r.json().optJSONObject("error")?.let { "${it.optString("status")} ${it.optString("message")}" } }.getOrNull()
            ?.take(160).orEmpty()
        if (r.code == 401) return CloudException(CloudException.Reason.SIGNED_OUT, "401")
        if (r.code == 429) return CloudException(CloudException.Reason.LIMIT, "429")
        if (r.code == 403 || r.code == 400 || r.code == 409) {
            val s = runCatching { auth.status() }.getOrNull()
            return when {
                s == null -> CloudException(CloudException.Reason.REFUSED, "${r.code}")
                !s.optBoolean("invited") -> CloudException(CloudException.Reason.NOT_INVITED)
                !s.optBoolean("enabled") -> CloudException(CloudException.Reason.PAUSED)
                s.optBoolean("revoked") -> CloudException(CloudException.Reason.REVOKED)
                // A plan with an end ran out: everything stored stays readable, nothing new goes up.
                s.optBoolean("expired") -> CloudException(CloudException.Reason.PLAN_ENDED)
                // Storage refuses a file the account has no room for (a save is at most 2 MB); Firestore a new game past
                // the plan's total saves.
                spaceLeft(s) < CloudLimits.MAX_SAVE_NDS || s.optInt("gameCount", 0) >= (s.optJSONObject("limits")?.optInt("maxSaves", Int.MAX_VALUE) ?: Int.MAX_VALUE) ->
                    CloudException(CloudException.Reason.FULL, "${r.code} $said")
                else -> CloudException(CloudException.Reason.LIMIT, "${r.code} $said")
            }
        }
        return CloudException(CloudException.Reason.REFUSED, "${r.code}")
    }

    private fun spaceLeft(status: JSONObject): Long {
        val max = status.optJSONObject("limits")?.optLong("maxBytes", CloudLimits.DEFAULT_MAX_BYTES) ?: CloudLimits.DEFAULT_MAX_BYTES
        return max - status.optLong("usedBytes", 0)
    }

    companion object {
        private val random = SecureRandom()
        private const val ID_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"

        /** A version's id: 20 random characters (the rules want 8-40 of [A-Za-z0-9_-]). */
        fun newId(): String = String(CharArray(20) { ID_CHARS[random.nextInt(ID_CHARS.length)] })

        fun head(d: FirestoreJson.Doc) = CloudHead(
            gameKey = d.id, rev = d.int("rev") ?: 0, versionId = d.str("versionId").orEmpty(), kind = VersionKind.of(d.str("kind")),
            sha1 = d.str("sha1").orEmpty(), size = d.int("size") ?: 0, platform = d.str("platform").orEmpty(),
            title = d.str("title").orEmpty(), deviceId = d.str("deviceId").orEmpty(), deviceName = d.str("deviceName").orEmpty(),
            updatedAt = d.time("updatedAt") ?: 0, updateTime = d.updateTime, summary = SaveSummary.of(d.map("summary")),
        )
    }
}
