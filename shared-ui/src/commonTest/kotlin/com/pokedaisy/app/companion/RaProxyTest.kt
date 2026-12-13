package com.pokedaisy.app.companion

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RaProxyTest {
    @Test
    fun hostFromARunningStatus() {
        val status = """{"version":3,"running":true,"shouldBeRunning":true,"online":false,"host":"127.0.0.1:8080",
            "queue":{"count":0,"state":"idle","nextWindowAt":null},"pendingAwards":{"count":2,"state":"waiting","error":null}}"""
        assertEquals("127.0.0.1:8080", RaProxy.hostFromStatus(status))
    }

    @Test
    fun noHostWhenStoppedOrOld() {
        assertNull(RaProxy.hostFromStatus("""{"version":3,"running":false,"host":"127.0.0.1:8080"}"""))
        assertNull(RaProxy.hostFromStatus("""{"version":2,"running":true}"""))
        assertNull(RaProxy.hostFromStatus("not json"))
        assertNull(RaProxy.hostFromStatus(null))
        assertNull(RaProxy.hostFromStatus("[]"))
    }

    @Test
    fun onlyThisDevice() {
        assertEquals("127.0.0.1:8080", RaProxy.normalizeHost(" http://127.0.0.1:8080/ "))
        assertEquals("127.0.0.1:9000", RaProxy.normalizeHost("localhost:9000"))
        assertNull(RaProxy.normalizeHost("192.168.1.5:8080"))
        assertNull(RaProxy.normalizeHost("evil.example.com:8080"))
        assertNull(RaProxy.normalizeHost("127.0.0.1"))
        assertNull(RaProxy.normalizeHost("127.0.0.1:0"))
        assertNull(RaProxy.normalizeHost("127.0.0.1:99999"))
        assertNull(RaProxy.normalizeHost("127.0.0.1:80/path"))
        assertNull(RaProxy.normalizeHost("https://127.0.0.1:8080"))
        assertNull(RaProxy.normalizeHost("user@127.0.0.1:8080"))
    }

    @Test
    fun routesOnlyServerRequests() {
        val host = "127.0.0.1:8080"
        assertEquals("http://127.0.0.1:8080/dorequest.php", RaProxy.route("https://retroachievements.org/dorequest.php", host))
        assertEquals("https://retroachievements.org/dorequest.php", RaProxy.route("https://retroachievements.org/dorequest.php", null))
        assertEquals("https://media.retroachievements.org/Badge/1.png", RaProxy.route("https://media.retroachievements.org/Badge/1.png", host))
        assertEquals("https://retroachievements.org.example.com/x", RaProxy.route("https://retroachievements.org.example.com/x", host))
    }

    @Test
    fun pins() {
        assertEquals("com.raofflineproxy" to "ab+cd", RaProxy.parsePin("com.raofflineproxy:ab+cd"))
        assertNull(RaProxy.parsePin("com.raofflineproxy:"))
        assertNull(RaProxy.parsePin(":ab"))
        assertNull(RaProxy.parsePin(null))
    }

    @Test
    fun statusAndItsLine() {
        val status = RaProxy.parseStatus("""{"running":true,"online":false,"host":"127.0.0.1:8080","pendingAwards":{"count":3,"state":"waiting"}}""")
        assertEquals(RaProxy.Status("127.0.0.1:8080", online = false, pending = 3), status)
        assertEquals(RaProxy.Status(null, online = true, pending = 0), RaProxy.parseStatus("""{"running":false,"online":true}"""))
        assertNull(RaProxy.parseStatus("nope"))
        assertEquals("Earn achievements offline, sent when you're back online", RaProxy.Choice(false, status).subtitle)
        assertEquals("3 unlocks waiting to be sent", RaProxy.Choice(true, status).subtitle)
        assertEquals("1 unlock waiting to be sent", RaProxy.Choice(true, status!!.copy(pending = 1)).subtitle)
        assertEquals("Offline: your unlocks wait there until you're back online", RaProxy.Choice(true, status.copy(pending = 0)).subtitle)
        assertEquals("Achievements go through its proxy", RaProxy.Choice(true, status.copy(pending = 0, online = true)).subtitle)
        assertEquals("Its proxy isn't running: start it in RAOfflineProxy", RaProxy.Choice(true, null).subtitle)
        assertEquals("Its proxy isn't running: start it in RAOfflineProxy", RaProxy.Choice(true, status.copy(host = null)).subtitle)
    }
}
