package com.pokedaisy.app.cloud

import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder

/** Where CLOUD SYNC's calls go: the project's, or the emulators' in tests. */
class CloudEndpoints(
    val apiKey: String,
    val project: String,
    val bucket: String,
    val webClientId: String = "",
    val identity: String = "https://identitytoolkit.googleapis.com/v1",
    val identityV2: String = "https://identitytoolkit.googleapis.com/v2",
    val token: String = "https://securetoken.googleapis.com/v1",
    val firestore: String = "https://firestore.googleapis.com/v1",
    val storage: String = "https://firebasestorage.googleapis.com/v0",
    val functions: String = "https://us-central1-$project.cloudfunctions.net",
) {
    val documents get() = "$firestore/projects/$project/databases/(default)/documents"
    val configured get() = apiKey.isNotEmpty() && project.isNotEmpty() && bucket.isNotEmpty()
}

/** What a device says about itself when it registers (shown in DEVICES and to the person approving a code). */
data class DeviceInfo(val name: String, val model: String, val platform: String = "android", val appVersion: String = "")

/**
 * A device's sign-in: whose account ([uid], [email] for the screens), which device of it ([did], the claim the rules
 * check), and the Firebase tokens. The refresh token is a credential: [CloudSessionStore] keeps it encrypted.
 */
data class CloudSession(
    val uid: String,
    val did: String,
    val email: String?,
    val idToken: String,
    val refreshToken: String,
    val expiresAt: Long,
)

/** Where the session lives between launches (Android: a Keystore-encrypted file; tests and previews: memory). */
interface CloudSessionStore {
    fun load(): CloudSession?
    fun save(session: CloudSession?)
}

class MemorySessionStore(private var s: CloudSession? = null) : CloudSessionStore {
    override fun load() = s
    override fun save(session: CloudSession?) { s = session }
}

/** A code waiting for an approval: what the screen shows ([code], the QR's [url]) and what only this device knows. */
data class LinkTicket(val code: String, val secret: String, val url: String, val expiresAt: Long)

/**
 * CLOUD SYNC's sign-in, all REST (no Firebase SDK). Every way in ends with a custom token our functions mint for this
 * device, carrying its id (`did`): Google = Identity Toolkit's signInWithIdp, then the `registerDevice` callable; a code
 * = `startLink` here, approved elsewhere, then `pollLink`. Blocking: call off the UI thread.
 */
class CloudAuth(
    val endpoints: CloudEndpoints,
    private val transport: HttpTransport,
    private val store: CloudSessionStore,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    @Volatile
    var session: CloudSession? = store.load()
        private set

    val signedIn get() = session != null

    /** A valid ID token, renewed when it has under 5 minutes left. */
    @Synchronized
    fun idToken(): String {
        val s = session ?: throw CloudException(CloudException.Reason.SIGNED_OUT)
        if (s.expiresAt - clock() > 5 * 60_000) return s.idToken
        val r = send(HttpRequest(
            "POST", "${endpoints.token}/token?key=${enc(endpoints.apiKey)}",
            mapOf("Content-Type" to "application/x-www-form-urlencoded"),
            "grant_type=refresh_token&refresh_token=${enc(s.refreshToken)}".toByteArray(),
        ))
        if (!r.ok) {
            val why = identityError(r)
            // A refresh token that's revoked (the account removed, a device signed out everywhere) or gone: signed out.
            if (r.code in 400..403) forget()
            throw CloudException(why, "refresh: ${r.code}")
        }
        val j = r.json()
        val fresh = s.copy(
            idToken = j.getString("id_token"),
            refreshToken = j.optString("refresh_token", s.refreshToken),
            expiresAt = clock() + j.optString("expires_in", "3600").toLong() * 1000,
        )
        if (!replace(s, fresh)) throw CloudException(CloudException.Reason.SIGNED_OUT, "signed out meanwhile")
        return fresh.idToken
    }

    /** SIGN IN WITH GOOGLE: [googleIdToken] from Android's account picker (Credential Manager). */
    fun signInWithGoogle(googleIdToken: String, device: DeviceInfo): CloudSession {
        val body = JSONObject()
            .put("postBody", "id_token=${enc(googleIdToken)}&providerId=google.com")
            .put("requestUri", "http://localhost")
            .put("returnSecureToken", true)
            .put("returnIdpCredential", true)
        val r = send(json("POST", "${endpoints.identity}/accounts:signInWithIdp?key=${enc(endpoints.apiKey)}", body))
        if (!r.ok) throw CloudException(identityError(r), "google: ${r.code}")
        val j = r.json()
        // An account with an authenticator (the owner's) gets a pending sign-in instead of a token: its code finishes it.
        if (j.has("mfaPendingCredential")) {
            val info = j.optJSONArray("mfaInfo")
            val totp = (0 until (info?.length() ?: 0)).map { info!!.getJSONObject(it) }.firstOrNull { it.has("totpInfo") }
                ?: throw CloudException(CloudException.Reason.REFUSED, "google: a second factor that isn't an authenticator")
            throw SecondFactorNeeded(j.getString("mfaPendingCredential"), totp.getString("mfaEnrollmentId"),
                j.optString("email").takeIf { it.isNotEmpty() }, device)
        }
        return registerDevice(j.getString("idToken"), j.optString("email").takeIf { it.isNotEmpty() }, device)
    }

    /** Google's sign-in, waiting for the account's authenticator code ([finishSecondFactor]). Holds no token. */
    class SecondFactorNeeded(
        internal val pending: String,
        internal val enrollmentId: String,
        internal val email: String?,
        internal val device: DeviceInfo,
    ) : Exception("second factor")

    /** The authenticator's 6 digits for a [SecondFactorNeeded] sign-in; a wrong or old code is REFUSED. */
    fun finishSecondFactor(need: SecondFactorNeeded, code: String): CloudSession {
        val body = JSONObject()
            .put("mfaPendingCredential", need.pending)
            .put("mfaEnrollmentId", need.enrollmentId)
            .put("totpVerificationInfo", JSONObject().put("verificationCode", code.filter { it.isDigit() }))
        val r = send(json("POST", "${endpoints.identityV2}/accounts/mfaSignIn:finalize?key=${enc(endpoints.apiKey)}", body))
        if (!r.ok) {
            val why = identityError(r)
            throw CloudException(if (why == CloudException.Reason.SIGNED_OUT) CloudException.Reason.REFUSED else why, "second factor: ${r.code}")
        }
        return registerDevice(r.json().getString("idToken"), need.email, need.device)
    }

    /** Every sign-in ends as this device's own (a custom token carrying its id, `did`). */
    private fun registerDevice(idToken: String, email: String?, device: DeviceInfo): CloudSession {
        val minted = call("registerDevice", JSONObject().put("device", device.json()), idToken)
        return fromCustomToken(minted, email)
    }

    /** USE YOUR PHONE / CODE FROM ANOTHER DEVICE: a code for this device to show while it waits. */
    fun startLink(device: DeviceInfo): LinkTicket {
        val j = call("startLink", JSONObject().put("device", device.json()), null)
        return LinkTicket(
            code = j.getString("code"), secret = j.getString("secret"), url = j.getString("url"),
            expiresAt = clock() + j.optLong("expiresIn", 600) * 1000,
        )
    }

    /** FULL: approved, but the account has as many devices as its plan allows; the code waits for one to be removed. */
    enum class LinkState { PENDING, DONE, DECLINED, EXPIRED, FULL }

    /** Asks whether [ticket] was approved; on DONE this device is signed in. */
    fun pollLink(ticket: LinkTicket): LinkState {
        val j = try {
            call("pollLink", JSONObject().put("code", ticket.code).put("secret", ticket.secret), null)
        } catch (e: CloudException) {
            // The server keeps an approved code while the account is full (resource-exhausted), so a later poll signs in.
            if (e.reason == CloudException.Reason.LIMIT) {
                return if (clock() > ticket.expiresAt) LinkState.EXPIRED else LinkState.FULL
            }
            throw e
        }
        return when (j.optString("state")) {
            "approved" -> { fromCustomToken(j, null); LinkState.DONE }
            "pending" -> if (clock() > ticket.expiresAt) LinkState.EXPIRED else LinkState.PENDING
            "declined" -> LinkState.DECLINED
            else -> LinkState.EXPIRED
        }
    }

    /** ADD A DEVICE, approving side: which device waits behind [code] (shown before the yes). */
    fun lookUpLink(code: String): DeviceInfo {
        val d = call("getLink", JSONObject().put("code", code), idToken()).getJSONObject("device")
        return DeviceInfo(d.optString("name"), d.optString("model"), d.optString("platform"), d.optString("appVersion"))
    }

    fun answerLink(code: String, approve: Boolean) {
        call("approveLink", JSONObject().put("code", code).put("approve", approve), idToken())
    }

    /** Whether this account may use the cloud now, without throwing: the screens' "invite only" / "paused" lines. */
    fun status(): JSONObject = call("cloudStatus", JSONObject(), idToken())

    /** DELETE CLOUD DATA: everything, and the account. Signs out after. */
    fun deleteAccount() {
        call("deleteAccount", JSONObject().put("confirm", "DELETE"), idToken())
        forget()
    }

    /** SIGN OUT: this device forgets its sign-in; its files stay. (Other devices and the cloud are untouched.) */
    fun signOut() = forget()

    // ---- the plumbing ----

    private fun fromCustomToken(minted: JSONObject, email: String?): CloudSession {
        val custom = minted.getString("customToken")
        val did = minted.getString("did")
        val body = JSONObject().put("token", custom).put("returnSecureToken", true)
        val r = send(json("POST", "${endpoints.identity}/accounts:signInWithCustomToken?key=${enc(endpoints.apiKey)}", body))
        if (!r.ok) throw CloudException(identityError(r), "custom token: ${r.code}")
        val j = r.json()
        val idToken = j.getString("idToken")
        val s = CloudSession(
            uid = claim(idToken, "user_id") ?: claim(idToken, "sub") ?: throw CloudException(CloudException.Reason.REFUSED, "no uid"),
            did = did,
            email = email ?: claim(idToken, "email"),
            idToken = idToken,
            refreshToken = j.getString("refreshToken"),
            expiresAt = clock() + j.optString("expiresIn", "3600").toLong() * 1000,
        )
        set(s)
        return s
    }

    /** A callable function: `{"data": ...}` in, `{"result": ...}` or `{"error": {status, message}}` out. */
    fun call(name: String, data: JSONObject, bearer: String?): JSONObject {
        val headers = buildMap {
            put("Content-Type", "application/json")
            if (bearer != null) put("Authorization", "Bearer $bearer")
        }
        // Not [send]: a callable's refusal can come as a 5xx with its reason in the body ("cloud paused" is a 503).
        val r = try {
            transport.send(HttpRequest("POST", "${endpoints.functions}/$name", headers, JSONObject().put("data", data).toString().toByteArray()), null)
        } catch (e: IOException) {
            throw CloudException(CloudException.Reason.OFFLINE, "offline", e)
        }
        val j = r.json()
        if (r.ok && j.has("result")) return j.optJSONObject("result") ?: JSONObject()
        val e = j.optJSONObject("error")
        throw CloudException(callableError(e?.optString("status"), e?.optString("message"), r.code), "$name: ${r.code}", said = e?.optString("message")?.take(80))
    }

    private fun send(request: HttpRequest): HttpResponse = try {
        transport.send(request, null).also { if (it.code >= 500) throw CloudException(CloudException.Reason.OFFLINE, "server ${it.code}") }
    } catch (e: IOException) {
        throw CloudException(CloudException.Reason.OFFLINE, "offline", e)
    }

    @Synchronized
    private fun set(s: CloudSession?) {
        session = s
        store.save(s)
    }

    /** A refreshed token kept only while [was] is still the session: never brings back one signed out meanwhile. */
    @Synchronized
    private fun replace(was: CloudSession, fresh: CloudSession): Boolean {
        if (session !== was) return false
        set(fresh)
        return true
    }

    private fun forget() = set(null)

    companion object {
        fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

        fun json(method: String, url: String, body: JSONObject) =
            HttpRequest(method, url, mapOf("Content-Type" to "application/json"), body.toString().toByteArray())

        /** A claim from an ID token's payload (read, not verified: the server verifies every token it gets). */
        fun claim(jwt: String, name: String): String? = runCatching {
            val payload = jwt.split('.')[1]
            val bytes = java.util.Base64.getUrlDecoder().decode(payload.padEnd((payload.length + 3) / 4 * 4, '='))
            JSONObject(bytes.decodeToString()).opt(name)?.toString()
        }.getOrNull()

        /** Identity Toolkit's / securetoken's error answer, as a reason. A blocking function's "invite only" is NOT_INVITED. */
        fun identityError(r: HttpResponse): CloudException.Reason {
            val msg = r.json().optJSONObject("error")?.optString("message").orEmpty()
            return when {
                "invite only" in msg || "BLOCKING_FUNCTION" in msg || "USER_DISABLED" in msg -> CloudException.Reason.NOT_INVITED
                r.code >= 500 -> CloudException.Reason.OFFLINE
                else -> CloudException.Reason.SIGNED_OUT
            }
        }

        fun callableError(status: String?, message: String?, code: Int): CloudException.Reason = when {
            status == "PERMISSION_DENIED" && message == "invite only" -> CloudException.Reason.NOT_INVITED
            status == "UNAVAILABLE" && message == "cloud paused" -> CloudException.Reason.PAUSED
            status == "UNAUTHENTICATED" -> CloudException.Reason.SIGNED_OUT
            status == "RESOURCE_EXHAUSTED" -> CloudException.Reason.LIMIT
            code >= 500 || status == "UNAVAILABLE" || status == "INTERNAL" -> CloudException.Reason.OFFLINE
            else -> CloudException.Reason.REFUSED
        }
    }
}

internal fun DeviceInfo.json(): JSONObject =
    JSONObject().put("name", name).put("model", model).put("platform", platform).put("appVersion", appVersion)
