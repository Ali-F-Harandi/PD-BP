package com.pokedaisy.app.cloud

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.io.OutputStream
import java.util.Base64

/** CLOUD SYNC's sign-in against canned answers: what goes out, what comes back, and every refusal's reason. */
class CloudAuthTest {
    private val e = CloudEndpoints("KEY", "proj", "bucket", functions = "https://fn")

    private class Fake(val answer: (HttpRequest) -> HttpResponse) : HttpTransport {
        val sent = mutableListOf<HttpRequest>()
        var offline = false
        override fun send(request: HttpRequest, download: OutputStream?): HttpResponse {
            if (offline) throw IOException("no network")
            sent += request
            return answer(request)
        }
    }

    private fun jwt(claims: String) = "h.${Base64.getUrlEncoder().withoutPadding().encodeToString(claims.toByteArray())}.s"
    private fun ok(j: JSONObject) = HttpResponse(200, emptyMap(), j.toString().toByteArray())
    private fun result(j: JSONObject) = ok(JSONObject().put("result", j))
    private fun error(code: Int, status: String, message: String) =
        HttpResponse(code, emptyMap(), JSONObject().put("error", JSONObject().put("status", status).put("message", message)).toString().toByteArray())

    private val idToken = jwt("""{"user_id":"uid1","did":"dev1","email":"me@example.com"}""")

    private fun server(registerError: HttpResponse? = null) = Fake { r ->
        when {
            r.url.contains("signInWithIdp") -> ok(JSONObject().put("idToken", jwt("""{"user_id":"uid1"}""")).put("email", "me@example.com"))
            r.url.endsWith("/registerDevice") -> registerError ?: result(JSONObject().put("did", "dev1").put("customToken", "CT"))
            r.url.contains("signInWithCustomToken") -> ok(JSONObject().put("idToken", idToken).put("refreshToken", "RT").put("expiresIn", "3600"))
            r.url.endsWith("/startLink") -> result(JSONObject().put("code", "K7QF-2M9X").put("secret", "S").put("url", "https://pokedaisy.com/link/#K7QF-2M9X").put("expiresIn", 600))
            r.url.endsWith("/pollLink") -> result(JSONObject().put("state", "approved").put("did", "dev1").put("customToken", "CT"))
            r.url.contains("securetoken") -> ok(JSONObject().put("id_token", "fresh").put("refresh_token", "RT2").put("expires_in", "3600"))
            else -> HttpResponse(404, emptyMap(), ByteArray(0))
        }
    }

    @Test
    fun googleEndsInADeviceSignIn() {
        val t = server()
        val store = MemorySessionStore()
        val a = CloudAuth(e, t, store) { 1_000L }
        val s = a.signInWithGoogle("GOOGLE", DeviceInfo("Thor", "AYN Thor"))
        assertEquals("uid1", s.uid)
        assertEquals("dev1", s.did)
        assertEquals("me@example.com", s.email)
        assertEquals("RT", store.load()!!.refreshToken)
        // Identity Toolkit got the Google token, the callable got the first ID token, never the other way round.
        val idp = JSONObject(t.sent[0].body!!.decodeToString())
        assertEquals("id_token=GOOGLE&providerId=google.com", idp.getString("postBody"))
        assertTrue(t.sent[0].url.endsWith("?key=KEY"))
        assertTrue(t.sent[1].headers["Authorization"]!!.startsWith("Bearer "))
        assertEquals("Thor", JSONObject(t.sent[1].body!!.decodeToString()).getJSONObject("data").getJSONObject("device").getString("name"))
        assertEquals("CT", JSONObject(t.sent[2].body!!.decodeToString()).getString("token"))
    }

    @Test
    fun anAccountWithAnAuthenticatorFinishesWithItsCode() {
        val t = Fake { r ->
            when {
                // Identity Platform's answer for an account with a second factor: no idToken, a pending credential.
                r.url.contains("signInWithIdp") -> ok(JSONObject().put("mfaPendingCredential", "PENDING").put("email", "me@example.com")
                    .put("mfaInfo", org.json.JSONArray().put(JSONObject().put("mfaEnrollmentId", "ENROL").put("totpInfo", JSONObject()))))
                r.url.contains("mfaSignIn:finalize") -> {
                    val b = JSONObject(r.body!!.decodeToString())
                    if (b.getJSONObject("totpVerificationInfo").getString("verificationCode") == "123456") ok(JSONObject().put("idToken", jwt("""{"user_id":"uid1"}""")))
                    else HttpResponse(400, emptyMap(), JSONObject().put("error", JSONObject().put("message", "INVALID_VERIFICATION_CODE")).toString().toByteArray())
                }
                r.url.endsWith("/registerDevice") -> result(JSONObject().put("did", "dev1").put("customToken", "CT"))
                r.url.contains("signInWithCustomToken") -> ok(JSONObject().put("idToken", idToken).put("refreshToken", "RT").put("expiresIn", "3600"))
                else -> HttpResponse(404, emptyMap(), ByteArray(0))
            }
        }
        val a = CloudAuth(e, t, MemorySessionStore()) { 1_000L }
        val need = try {
            a.signInWithGoogle("GOOGLE", DeviceInfo("Thor", "AYN Thor")); fail("wanted the code first"); return
        } catch (n: CloudAuth.SecondFactorNeeded) { n }
        assertTrue(t.sent.none { it.url.endsWith("/registerDevice") })
        try { a.finishSecondFactor(need, "000000"); fail() } catch (x: CloudException) { assertEquals(CloudException.Reason.REFUSED, x.reason) }
        val s = a.finishSecondFactor(need, "123 456")
        assertEquals("dev1", s.did)
        assertEquals("me@example.com", s.email)
        val fin = JSONObject(t.sent.last { it.url.contains("mfaSignIn:finalize") }.body!!.decodeToString())
        assertEquals("PENDING", fin.getString("mfaPendingCredential"))
        assertEquals("ENROL", fin.getString("mfaEnrollmentId"))
        assertTrue(t.sent.first { it.url.contains("mfaSignIn:finalize") }.url.startsWith("https://identitytoolkit.googleapis.com/v2/"))
    }

    @Test
    fun aCodeForAFullAccountWaitsThenSignsIn() {
        var full = true
        val t = Fake { r ->
            when {
                r.url.endsWith("/startLink") -> result(JSONObject().put("code", "K7QF-2M9X").put("secret", "S").put("url", "u").put("expiresIn", 600))
                r.url.endsWith("/pollLink") ->
                    if (full) error(429, "RESOURCE_EXHAUSTED", "too many devices")
                    else result(JSONObject().put("state", "approved").put("did", "dev1").put("customToken", "CT"))
                r.url.contains("signInWithCustomToken") -> ok(JSONObject().put("idToken", idToken).put("refreshToken", "RT").put("expiresIn", "3600"))
                else -> HttpResponse(404, emptyMap(), ByteArray(0))
            }
        }
        var now = 1_000L
        val a = CloudAuth(e, t, MemorySessionStore()) { now }
        val ticket = a.startLink(DeviceInfo("RP6", "Retroid Pocket 6"))
        assertEquals(CloudAuth.LinkState.FULL, a.pollLink(ticket))
        assertNull(a.session)
        full = false
        assertEquals(CloudAuth.LinkState.DONE, a.pollLink(ticket))
        assertEquals("dev1", a.session!!.did)
        // Still full when the code runs out: it ended.
        full = true
        val late = a.startLink(DeviceInfo("RP6", "Retroid Pocket 6"))
        now += 601_000
        assertEquals(CloudAuth.LinkState.EXPIRED, a.pollLink(late))
    }

    @Test
    fun aCodeSignsInOnceApproved() {
        val t = server()
        val a = CloudAuth(e, t, MemorySessionStore()) { 1_000L }
        val ticket = a.startLink(DeviceInfo("RP6", "Retroid Pocket 6"))
        assertEquals("K7QF-2M9X", ticket.code)
        assertNull(a.session)
        assertEquals(CloudAuth.LinkState.DONE, a.pollLink(ticket))
        assertEquals("dev1", a.session!!.did)
        // The poll carries the secret, and no bearer: the device isn't signed in yet.
        val poll = t.sent.first { it.url.endsWith("/pollLink") }
        assertEquals("S", JSONObject(poll.body!!.decodeToString()).getJSONObject("data").getString("secret"))
        assertFalse(poll.headers.containsKey("Authorization"))
    }

    @Test
    fun refusalsSayWhy() {
        assertReason(CloudException.Reason.NOT_INVITED) {
            CloudAuth(e, server(error(403, "PERMISSION_DENIED", "invite only")), MemorySessionStore()).signInWithGoogle("G", DeviceInfo("a", "b"))
        }
        assertReason(CloudException.Reason.PAUSED) {
            CloudAuth(e, server(error(503, "UNAVAILABLE", "cloud paused")), MemorySessionStore()).signInWithGoogle("G", DeviceInfo("a", "b"))
        }
        assertReason(CloudException.Reason.LIMIT) {
            CloudAuth(e, server(error(429, "RESOURCE_EXHAUSTED", "too many devices")), MemorySessionStore()).signInWithGoogle("G", DeviceInfo("a", "b"))
        }
        // A blocking function's refusal (the account isn't on the list): no account is even made.
        val blocked = Fake { HttpResponse(400, emptyMap(), """{"error":{"message":"BLOCKING_FUNCTION_ERROR_RESPONSE : ((invite only))"}}""".toByteArray()) }
        assertReason(CloudException.Reason.NOT_INVITED) { CloudAuth(e, blocked, MemorySessionStore()).signInWithGoogle("G", DeviceInfo("a", "b")) }
        val off = server().apply { offline = true }
        assertReason(CloudException.Reason.OFFLINE) { CloudAuth(e, off, MemorySessionStore()).startLink(DeviceInfo("a", "b")) }
    }

    @Test
    fun theTokenIsRenewedAndARevokedOneSignsOut() {
        val near = CloudSession("uid1", "dev1", null, "old", "RT", expiresAt = 1_000L + 60_000)
        val t = server()
        val store = MemorySessionStore(near)
        val a = CloudAuth(e, t, store) { 1_000L }
        assertEquals("fresh", a.idToken())
        assertEquals("RT2", store.load()!!.refreshToken)
        val revoked = Fake { HttpResponse(400, emptyMap(), """{"error":{"message":"TOKEN_EXPIRED"}}""".toByteArray()) }
        val b = CloudAuth(e, revoked, MemorySessionStore(near)) { 1_000L }
        assertReason(CloudException.Reason.SIGNED_OUT) { b.idToken() }
        assertNull(b.session)
    }

    private fun assertReason(want: CloudException.Reason, block: () -> Unit) {
        try {
            block()
            fail("expected $want")
        } catch (x: CloudException) {
            assertEquals(want, x.reason)
        }
    }
}
