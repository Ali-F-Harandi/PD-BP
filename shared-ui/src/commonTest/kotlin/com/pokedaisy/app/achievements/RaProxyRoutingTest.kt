package com.pokedaisy.app.achievements

import com.pokedaisy.app.game.RaClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** RAOfflineProxy's routing in [RaSession.serverCall]: asked before a server request, kept 30 s, dropped when it fails. */
class RaProxyRoutingTest {
    private val server = "https://retroachievements.org/dorequest.php"
    private val proxied = "http://127.0.0.1:8080/dorequest.php"

    @Test fun theFirstRequestAsksAndTheNextOnesReuseTheAnswer() {
        val (session, fetched) = session()
        var lookups = 0
        session.proxyLookup = { lookups++; "127.0.0.1:8080" }
        session.serverCall(1, server, "r=login2", null) // the sign-in at the app's start
        session.serverCall(2, server, "r=achievementsets", null)
        assertEquals(listOf(proxied, proxied), fetched)
        assertEquals(1, lookups)
    }

    @Test fun otherHostsAreNeverMovedNorAsked() {
        val (session, fetched) = session()
        var lookups = 0
        session.proxyLookup = { lookups++; "127.0.0.1:8080" }
        session.serverCall(1, "https://media.retroachievements.org/Badge/1.png", null, null)
        assertEquals(listOf("https://media.retroachievements.org/Badge/1.png"), fetched)
        assertEquals(0, lookups)
    }

    @Test fun aProxyThatCantBeReachedIsDroppedUntilTheNextCheck() {
        val (session, fetched) = session(failProxy = true)
        var lookups = 0
        session.proxyLookup = { lookups++; "127.0.0.1:8080" }
        session.serverCall(1, server, "r=login2", null)
        assertNull(session.proxyHost)
        session.serverCall(2, server, "r=login2", null)
        assertEquals(listOf(proxied, server), fetched)
        assertEquals(1, lookups)
    }

    @Test fun theHostsOwnAnswerWins() {
        val (session, fetched) = session()
        session.proxyLookup = { "127.0.0.1:8080" }
        session.proxyChecked(null) // the player turned it off
        session.serverCall(1, server, "r=login2", null)
        session.proxyChecked("127.0.0.1:9000") // a game's start found it on another port
        session.serverCall(2, server, "r=login2", null)
        assertEquals(listOf(server, "http://127.0.0.1:9000/dorequest.php"), fetched)
    }

    @Test fun withoutALookupNothingMoves() {
        val (session, fetched) = session()
        session.serverCall(1, server, "r=login2", null)
        assertEquals(listOf(server), fetched)
    }

    private fun session(failProxy: Boolean = false): Pair<RaSession, MutableList<String>> {
        val fetched = mutableListOf<String>()
        val session = RaSession(
            QuietClient(), prefs = { null }, scope = CoroutineScope(Dispatchers.Unconfined),
            fetch = { _, url, _, _ ->
                fetched += url
                if (failProxy && url.startsWith("http://127.0.0.1")) error("connection refused")
                RaResponse(200, ByteArray(0))
            },
        )
        return session to fetched
    }

    private class QuietClient : RaClient {
        override fun initialize(callbacks: RaClient.Callbacks) = true
        override fun raUserAgentClause() = ""
        override fun raQueueResponse(id: Int, status: Int, body: ByteArray?) {}
        override fun raPump() {}
        override fun raLoginWithPassword(user: String, password: String) {}
        override fun raLoginWithToken(user: String, token: String) {}
        override fun raLogout() {}
            override fun raSetSoftcoreAsHardcore(enabled: Boolean) {}
        override fun raLoadGame(hash: String?) = false
        override fun raUnloadGame() {}
        override fun raDoFrame() {}
        override fun raIdle() {}
        override fun raAwardAchievement(id: Int): Boolean = false
        override fun raSerializeProgress(): ByteArray? = null
        override fun raDeserializeProgress(data: ByteArray?) {}
        override fun raAchievementList(): ByteArray? = null
        override fun raLeaderboardList(): ByteArray? = null
        override fun raFetchLeaderboard(token: Int, id: Int, aroundUser: Boolean, first: Int, count: Int) {}
        override fun raFetchAllProgress(token: Int, console: Int) {}
        override fun raDebugStatus() = ""
    }
}
