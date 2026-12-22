package com.pokedaisy.app.achievements

import com.pokedaisy.app.companion.AchievementPopup
import com.pokedaisy.app.game.GameSession.FrameWork
import com.pokedaisy.app.game.RaClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class RaFrameTest {
    @Test fun onlyForwardFramesUpdateSuppressionAndRunTheClient() {
        val native = RecordingClient()
        val session = session(native)
        session.onFrame(FrameWork.HELD) { error("A held frame cannot update achievements") }
        session.onFrame(FrameWork.REWINDING) { error("Rewind cannot update achievements") }
        assertEquals(emptyList(), native.events)

        session.onFrame(FrameWork.ADVANCING) {
            native.events += "suppression"
            session.setCheatsActive(true)
        }
        session.onFrame(FrameWork.REWINDING)
        session.onFrame(FrameWork.ADVANCING) { session.setCheatsActive(false) }
        // [PD-BP] achievements never pause: even with cheats on, every frame evaluates.
        assertEquals(listOf("suppression", "pump", "evaluate", "pump", "evaluate"), native.events)
    }

    @Test fun allExistingGameplaySuppressionsStillPumpAndRun() {
        val native = RecordingClient()
        val session = session(native)
        val suppressions = listOf(
            session::setCheatsActive, session::setShinyOddsActive, session::setFlightAnywhere, session::setExpShareActive, session::setLevelUpUsed,
            { active: Boolean -> session.coopBattle = active },
        )
        suppressions.forEach { set ->
            set(true)
            session.onFrame(FrameWork.ADVANCING)
            set(false)
            session.onFrame(FrameWork.ADVANCING)
        }
        // [PD-BP] none of these pause anything any more: every advancing frame evaluates.
        assertEquals(List(suppressions.size) { listOf("pump", "evaluate", "pump", "evaluate") }.flatten(), native.events)
    }

    /** [PD-BP] fast-forward strides the evaluation so the set's per-frame cost doesn't eat the speed. */
    @Test fun fastForwardStridesTheEvaluation() {
        val native = RecordingClient()
        val session = session(native)
        // 2x: every 2nd frame evaluates.
        session.onFrame(FrameWork.ADVANCING, 2f)
        session.onFrame(FrameWork.ADVANCING, 2f)
        assertEquals(listOf("pump", "pump", "evaluate"), native.events)
        native.events.clear()
        // Flat out (the battle switcher's held frame): every 4th.
        repeat(3) { session.onFrame(FrameWork.ADVANCING, Float.POSITIVE_INFINITY) }
        assertEquals(List(3) { "pump" }, native.events)
        session.onFrame(FrameWork.ADVANCING, Float.POSITIVE_INFINITY)
        assertEquals(List(3) { "pump" } + listOf("evaluate"), native.events)
        native.events.clear()
        // Back at 1x: every frame again.
        session.onFrame(FrameWork.ADVANCING, 1f)
        assertEquals(listOf("pump", "evaluate"), native.events)
    }

    /** A game that starts with something on that pauses achievements says so, whichever it is (EXP SHARE and ALWAYS CATCH
     * said nothing: a player's achievements "stopped working"). */
    @Test fun aGameStartedWhilePausedSaysWhy() = runBlocking {
        val pauses = mapOf<String, (RaSession) -> Unit>(
            "cheats" to { it.setCheatsActive(true) }, "shiny odds" to { it.setShinyOddsActive(true) },
            "exp share" to { it.setExpShareActive(true) }, "always catch" to { it.setAlwaysCatchActive(true) },
            "flight" to { it.setFlightAnywhere(true) }, "wild pin" to { it.setWildPinActive(true) },
            "other version" to { it.setOtherVersionActive(true) }, "level up all" to { it.setLevelUpUsed(true) },
        )
        for ((name, pause) in pauses) {
            val session = session(RecordingClient())
            val seen = mutableListOf<AchievementPopup>()
            val job = launch(Dispatchers.Unconfined) { session.popups.collect { seen += it } }
            pause(session)
            session.onGameLoaded(0, null, 1, "A GAME", null, "hash", 10, 2, 100, 20)
            assertEquals(listOf(AchievementPopup.Kind.GAME_LOADED, AchievementPopup.Kind.NOTICE), seen.map { it.kind }, name)
            job.cancel()
        }
    }

    @Test fun aNativeFrameFailureStillReachesTheHostErrorHandler() {
        val native = RecordingClient()
        val session = session(native)
        native.failOnPump = true
        assertFailsWith<IllegalStateException> { session.onFrame(FrameWork.ADVANCING) }
        assertEquals(listOf("pump"), native.events)
        native.failOnPump = false
        session.onFrame(FrameWork.ADVANCING)
        assertEquals(listOf("pump", "pump", "evaluate"), native.events)
    }

    private fun session(native: RecordingClient) =
        RaSession(native, prefs = { null }, scope = CoroutineScope(Dispatchers.Unconfined)).apply {
            init("test")
            onCoreStarted({ null })
        }

    private class RecordingClient : RaClient {
        val events = mutableListOf<String>()
        var failOnPump = false

        override fun initialize(callbacks: RaClient.Callbacks) = true
        override fun raUserAgentClause() = ""
        override fun raQueueResponse(id: Int, status: Int, body: ByteArray?) {}
        override fun raPump() {
            events += "pump"
            check(!failOnPump)
        }
        override fun raLoginWithPassword(user: String, password: String) {}
        override fun raLoginWithToken(user: String, token: String) {}
        override fun raLogout() {}
        override fun raSetSoftcoreAsHardcore(enabled: Boolean) {}
        override fun raLoadGame(hash: String?) = false
        override fun raUnloadGame() {}
        override fun raDoFrame() { events += "evaluate" }
        override fun raIdle() { events += "idle" }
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
