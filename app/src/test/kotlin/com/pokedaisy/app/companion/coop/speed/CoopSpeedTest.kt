package com.pokedaisy.app.companion.coop.speed

import com.pokedaisy.app.companion.coop.CoopLink
import com.pokedaisy.app.companion.coop.CoopMessage
import com.pokedaisy.app.companion.coop.CoopPartner
import com.pokedaisy.app.companion.coop.CoopPeerId
import com.pokedaisy.app.companion.coop.CoopSaveId
import com.pokedaisy.app.companion.coop.CoopState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoopSpeedTest {
    private val partner = CoopPartner(CoopPeerId("0".repeat(64)), "P", 1, false, CoopSaveId(1, 2, ByteArray(8) { 1 }))

    private class FakeLink : CoopLink {
        val st = MutableStateFlow<CoopState>(CoopState.Off())
        /** Everything sent while Connected, raw (to hand to the other side) ... */
        val raw = mutableListOf<CoopMessage>()
        override val state: StateFlow<CoopState> = st
        override val messages: SharedFlow<CoopMessage> = MutableSharedFlow()
        override fun send(type: Int, payload: ByteArray): Boolean {
            if (st.value !is CoopState.Connected) return false
            raw += CoopMessage(type, payload)
            return true
        }
        /** ... and decoded. */
        val sent: List<SpeedMsg> get() = raw.mapNotNull { CoopSpeedWire.decode(it.type, it.payload) }
    }

    private var now = 0L
    private var battle = false

    private fun speed(link: FakeLink, own: String = "a", other: String = "b") =
        CoopSpeed(link, own, other, { now }, { battle })

    private fun FakeLink.connect() { st.value = CoopState.Connected(partner, true) }
    private fun FakeLink.drop() { st.value = CoopState.Off() }
    private fun CoopSpeed.msg(m: SpeedMsg) { val (t, p) = CoopSpeedWire.encode(m); onMessage(CoopMessage(t, p)) }

    /** Two linked sides: [pump] hands each side's new messages to the other until both are quiet. */
    private inner class Linked(ownA: String = "a", ownB: String = "b") {
        val la = FakeLink().also { it.connect() }
        val lb = FakeLink().also { it.connect() }
        val a = speed(la, ownA, ownB)
        val b = speed(lb, ownB, ownA)
        private var seenA = 0
        private var seenB = 0

        fun frame() { a.onFrame(false); b.onFrame(false) }

        fun pump(maxRounds: Int = 20): Int {
            var rounds = 0
            frame()
            while (seenA < la.raw.size || seenB < lb.raw.size) {
                check(++rounds <= maxRounds) { "the two sides never went quiet" }
                while (seenA < la.raw.size) b.onMessage(la.raw[seenA++])
                while (seenB < lb.raw.size) a.onMessage(lb.raw[seenB++])
                frame()
            }
            return rounds
        }

        /** Both at [s] through a request from A that B accepts. */
        fun shareAt(s: Int) {
            pump(); a.request(s); pump(); b.accept(); pump()
            assertEquals(s / 100f, a.engineSpeed!!, 0f); assertEquals(s / 100f, b.engineSpeed!!, 0f)
        }
    }

    @Test fun requestSendsAndWaits() {
        val link = FakeLink(); val s = speed(link); link.connect(); s.onFrame(false)
        s.request(300); s.onFrame(false)
        val req = link.sent.filterIsInstance<SpeedMsg.Request>().single()
        assertEquals(300, req.speed)
        assertEquals(300, s.ui.value.waitingFor)
        assertEquals(100, s.ui.value.shared)
        assertEquals(1f, s.engineSpeed!!, 0f)   // nothing changes while it waits
    }

    @Test fun eachRequestHasAFreshId() {
        val link = FakeLink(); val s = speed(link); link.connect(); s.onFrame(false)
        s.request(300); s.onFrame(false)
        val first = link.sent.filterIsInstance<SpeedMsg.Request>().last()
        s.msg(SpeedMsg.Answer(first.id, false)); s.onFrame(false)
        s.request(300); s.onFrame(false)
        assertNotEquals(first.id, link.sent.filterIsInstance<SpeedMsg.Request>().last().id)
    }

    @Test fun stateSentOnEachConnect() {
        val link = FakeLink(); val s = speed(link)
        s.onFrame(false)
        assertTrue(link.sent.isEmpty())
        link.connect(); s.onFrame(false)
        assertEquals(listOf<SpeedMsg>(SpeedMsg.State(100)), link.sent)
        s.onFrame(false)
        assertEquals(1, link.sent.size)
        link.drop(); s.onFrame(false); link.connect(); s.onFrame(false)
        assertEquals(listOf<SpeedMsg>(SpeedMsg.State(100), SpeedMsg.State(100)), link.sent)
    }

    @Test fun acceptAppliesOnBothSides() {
        val p = Linked()
        p.pump()
        p.a.request(300); p.pump()
        assertEquals(300, p.b.ui.value.asked)
        p.b.accept(); p.b.onFrame(false)
        assertEquals(300, p.b.ui.value.shared)   // the approver applies it when it says YES
        assertNull(p.b.ui.value.asked)
        p.pump()
        assertEquals(3f, p.a.engineSpeed!!, 0f)
        assertEquals(3f, p.b.engineSpeed!!, 0f)
        assertNull(p.a.ui.value.waitingFor)
        assertTrue(p.lb.sent.contains(SpeedMsg.State(300)))   // a STATE after the change
        assertTrue(p.la.sent.contains(SpeedMsg.State(300)))
    }

    @Test fun stopNeedsApprovalToo() {
        val p = Linked(); p.shareAt(300)
        p.a.request(100); p.pump()
        assertEquals(3f, p.a.engineSpeed!!, 0f)
        assertEquals(3f, p.b.engineSpeed!!, 0f)
        assertEquals(100, p.a.ui.value.waitingFor)
        assertEquals(100, p.b.ui.value.asked)
        p.b.accept(); p.pump()
        assertEquals(1f, p.a.engineSpeed!!, 0f)
        assertEquals(1f, p.b.engineSpeed!!, 0f)
    }

    @Test fun declinePostsNotice() {
        val p = Linked(); p.pump()
        p.a.request(400); p.pump()
        p.b.decline(); p.pump()
        assertEquals(SpeedNotice.DECLINED, p.a.ui.value.notice)
        assertNull(p.a.ui.value.waitingFor)
        assertNull(p.b.ui.value.asked)
        assertEquals(1f, p.a.engineSpeed!!, 0f)
        assertEquals(1f, p.b.engineSpeed!!, 0f)
        p.a.clearNotice(); p.a.onFrame(false)
        assertNull(p.a.ui.value.notice)
    }

    @Test fun noAnswerAfterTenSeconds() {
        val link = FakeLink(); val s = speed(link); link.connect(); s.onFrame(false)
        s.request(200); s.onFrame(false)
        now += 9_000; s.onFrame(false)
        assertEquals(200, s.ui.value.waitingFor)
        now += 1_001; s.onFrame(false)
        assertNull(s.ui.value.waitingFor)
        assertEquals(SpeedNotice.NO_ANSWER, s.ui.value.notice)
        assertEquals(1f, s.engineSpeed!!, 0f)
    }

    @Test fun lateYesIsIgnored() {
        val link = FakeLink(); val s = speed(link); link.connect(); s.onFrame(false)
        s.request(200); s.onFrame(false)
        val id = link.sent.filterIsInstance<SpeedMsg.Request>().single().id
        now += 10_001
        s.msg(SpeedMsg.Answer(id, true))   // arrived after the 10 s: too late, even in the frame that times it out
        s.onFrame(false)
        assertEquals(SpeedNotice.NO_ANSWER, s.ui.value.notice)
        assertEquals(100, s.ui.value.shared)
        s.msg(SpeedMsg.Answer(id, true)); s.onFrame(false)
        assertEquals(100, s.ui.value.shared)
        assertEquals(1f, s.engineSpeed!!, 0f)
    }

    @Test fun askedRequestExpiresToo() {
        val link = FakeLink(); val s = speed(link); link.connect(); s.onFrame(false)
        s.msg(SpeedMsg.Request(7, 300)); s.onFrame(false)
        assertEquals(300, s.ui.value.asked)
        now += 10_001; s.onFrame(false)
        assertNull(s.ui.value.asked)
        link.raw.clear()
        s.accept(); s.onFrame(false)   // too late: nothing to say YES to
        assertTrue(link.sent.isEmpty())
        assertEquals(100, s.ui.value.shared)
    }

    @Test fun oldIdIsIgnored() {
        val link = FakeLink(); val s = speed(link); link.connect(); s.onFrame(false)
        s.request(300); s.onFrame(false)
        val first = link.sent.filterIsInstance<SpeedMsg.Request>().single().id
        s.msg(SpeedMsg.Answer(first, false)); s.onFrame(false)
        s.clearNotice()
        s.request(500); s.onFrame(false)
        val second = link.sent.filterIsInstance<SpeedMsg.Request>().last().id
        s.msg(SpeedMsg.Answer(first, true)); s.onFrame(false)                 // the old request's id
        s.msg(SpeedMsg.Answer((second + 1) and 0xFF, true)); s.onFrame(false)  // an id never sent
        assertEquals(500, s.ui.value.waitingFor)
        assertEquals(100, s.ui.value.shared)
        assertNull(s.ui.value.notice)
        s.msg(SpeedMsg.Answer(second, true)); s.onFrame(false)
        assertEquals(500, s.ui.value.shared)
    }

    @Test fun incomingRequestClosesPicker() {
        val link = FakeLink(); val s = speed(link); link.connect(); s.onFrame(false)
        s.openPicker(); s.onFrame(false)
        assertTrue(s.ui.value.picking)
        s.msg(SpeedMsg.Request(3, 600)); s.onFrame(false)
        assertFalse(s.ui.value.picking)
        assertEquals(600, s.ui.value.asked)
        s.openPicker(); s.onFrame(false)   // the YES / NO stays up
        assertFalse(s.ui.value.picking)
    }

    @Test fun pickerOpensAndCloses() {
        val link = FakeLink(); val s = speed(link)
        s.openPicker(); s.onFrame(false)
        assertFalse(s.ui.value.picking)   // not linked: no picker
        link.connect(); s.onFrame(false)
        s.openPicker(); s.onFrame(false)
        assertTrue(s.ui.value.picking)
        s.closePicker(); s.onFrame(false)
        assertFalse(s.ui.value.picking)
        s.openPicker(); s.onFrame(false)
        s.request(200); s.onFrame(false)
        assertFalse(s.ui.value.picking)
        assertEquals(200, s.ui.value.waitingFor)
    }

    @Test fun collisionLowerKeyWins() {
        val p = Linked("a-key", "b-key"); p.pump()
        p.a.request(300); p.b.request(500)
        p.pump()
        assertEquals(300, p.a.ui.value.waitingFor)
        assertNull(p.a.ui.value.asked)
        assertNull(p.b.ui.value.waitingFor)
        assertEquals(300, p.b.ui.value.asked)
        assertNull(p.b.ui.value.notice)   // no notice for the dropped one
        p.b.accept(); p.pump()
        assertEquals(3f, p.a.engineSpeed!!, 0f)
        assertEquals(3f, p.b.engineSpeed!!, 0f)
        assertNull(p.a.ui.value.waitingFor)
    }

    @Test fun linkDropClearsEverything() {
        val p = Linked(); p.shareAt(300)
        p.a.request(600); p.pump()
        assertEquals(600, p.a.ui.value.waitingFor); assertEquals(600, p.b.ui.value.asked)
        val q = Linked(); q.shareAt(200)          // a second pair, idle, with its picker open
        q.a.openPicker(); q.frame()
        assertTrue(q.a.ui.value.picking)
        p.la.drop(); p.lb.drop(); p.frame()
        q.la.drop(); q.frame()
        for (s in listOf(p.a, p.b, q.a)) {
            assertNull(s.ui.value.waitingFor)
            assertNull(s.ui.value.asked)
            assertFalse(s.ui.value.picking)
            assertEquals(100, s.ui.value.shared)
            assertNull(s.engineSpeed)
            assertFalse(s.partnerSlowed)
        }
    }

    /** Hands every message [from] sent since the last call to [to] (a manual pump, for races). */
    private class Wire(private val from: FakeLink, private val to: CoopSpeed) {
        private var seen = from.raw.size
        fun deliver() { while (seen < from.raw.size) to.onMessage(from.raw[seen++]) }
    }

    @Test fun declineAfterAMismatchStillEndsTogether() {
        val p = Linked(); p.pump()
        val ab = Wire(p.la, p.b); val ba = Wire(p.lb, p.a)
        p.a.request(300); p.a.onFrame(false)
        now = 5_000; ab.deliver(); p.b.onFrame(false)          // B hears it late
        assertEquals(300, p.b.ui.value.asked)
        now = 10_001; p.a.onFrame(false)                      // A gives up ...
        assertEquals(SpeedNotice.NO_ANSWER, p.a.ui.value.notice)
        p.b.accept(); p.b.onFrame(false)                      // ... while B's YES is on its way: B at 300, A at 1x
        assertEquals(300, p.b.ui.value.shared)
        p.a.request(200); p.a.onFrame(false)                  // A asks again before B's STATE arrives
        ba.deliver(); p.a.onFrame(false)                      // the late YES and B's STATE: ignored, A waits
        assertEquals(100, p.a.ui.value.shared)
        ab.deliver(); p.b.onFrame(false)
        p.b.decline(); p.b.onFrame(false)
        repeat(4) { ab.deliver(); ba.deliver(); p.frame() }
        assertEquals(p.a.ui.value.shared, p.b.ui.value.shared)
        assertEquals(p.a.engineSpeed!!, p.b.engineSpeed!!, 0f)
    }

    @Test fun everyEndOfAWaitSaysTheState() {
        fun side(): Pair<FakeLink, CoopSpeed> { val l = FakeLink(); val s = speed(l, "b", "a"); l.connect(); s.onFrame(false); l.raw.clear(); return l to s }
        fun FakeLink.saidState() = sent.contains(SpeedMsg.State(100))
        // we decline
        side().let { (l, s) -> s.msg(SpeedMsg.Request(1, 300)); s.onFrame(false); s.decline(); s.onFrame(false); assertTrue(l.saidState()) }
        // DECLINED received
        side().let { (l, s) ->
            s.request(300); s.onFrame(false); val id = l.sent.filterIsInstance<SpeedMsg.Request>().single().id; l.raw.clear()
            s.msg(SpeedMsg.Answer(id, false)); s.onFrame(false); assertTrue(l.saidState())
        }
        // a lost collision ("b" > "a": ours goes)
        side().let { (l, s) ->
            s.request(300); s.onFrame(false); l.raw.clear()
            s.msg(SpeedMsg.Request(1, 500)); s.onFrame(false)
            assertNull(s.ui.value.waitingFor); assertTrue(l.saidState())
        }
        // NO_ANSWER and an expired ask
        now = 0
        side().let { (l, s) -> s.request(300); s.onFrame(false); l.raw.clear(); now = 10_001; s.onFrame(false); assertTrue(l.saidState()) }
        now = 0
        side().let { (l, s) -> s.msg(SpeedMsg.Request(1, 300)); s.onFrame(false); now = 10_001; s.onFrame(false); assertTrue(l.saidState()) }
    }

    @Test fun stateHeartbeatWhileNothingWaits() {
        val link = FakeLink(); val s = speed(link); link.connect(); s.onFrame(false)
        fun states() = link.sent.count { it is SpeedMsg.State }
        assertEquals(1, states())                             // the connect's
        now = 4_999; s.onFrame(false)
        assertEquals(1, states())
        now = 5_000; s.onFrame(false)
        assertEquals(2, states())
        now = 5_100; s.request(300); s.onFrame(false)         // a wait: no heartbeat ...
        now = 9_999; s.onFrame(false)
        assertEquals(2, states())
        s.msg(SpeedMsg.Answer(link.sent.filterIsInstance<SpeedMsg.Request>().single().id, true)); s.onFrame(false)
        assertEquals(3, states())                             // ... the YES's STATE, then every 5 s again
        now = 14_999; s.onFrame(false)
        assertEquals(4, states())
    }

    @Test fun heartbeatSettlesAMissedState() {
        val p = Linked(); p.pump()
        // A goes to 300 alone and every message about it is lost.
        p.a.msg(SpeedMsg.Request(9, 300)); p.a.onFrame(false); p.a.accept(); p.a.onFrame(false)
        p.la.raw.clear()
        val ab = Wire(p.la, p.b); val ba = Wire(p.lb, p.a)
        now = 5_000; p.frame()                                // both heartbeats
        repeat(3) { ab.deliver(); ba.deliver(); p.frame() }
        assertEquals(1f, p.a.engineSpeed!!, 0f)
        assertEquals(1f, p.b.engineSpeed!!, 0f)
    }

    @Test fun dropDuringJoinedBattleHoldsOneX() {
        val p = Linked(); p.shareAt(400)
        battle = true
        p.la.drop(); p.frame()
        assertEquals(1f, p.a.engineSpeed!!, 0f)
        battle = false; p.frame()
        assertNull(p.a.engineSpeed)
    }

    @Test fun noSpeedBeforeAnyLink() {
        val link = FakeLink(); val s = speed(link)
        assertNull(s.engineSpeed)
        s.onFrame(false)
        assertNull(s.engineSpeed)
    }

    @Test fun stateMismatchSettlesLow() {
        val p = Linked(); p.pump()
        // A goes to 300 on its own (its YES never reached B), as after a reconnect that missed a message.
        p.a.msg(SpeedMsg.Request(9, 300)); p.a.onFrame(false); p.a.accept(); p.a.onFrame(false)
        p.la.raw.removeAll { it.type == CoopSpeedWire.ANSWER }
        assertEquals(300, p.a.ui.value.shared)
        assertEquals(100, p.b.ui.value.shared)
        val rounds = p.pump()
        assertEquals(1f, p.a.engineSpeed!!, 0f)
        assertEquals(1f, p.b.engineSpeed!!, 0f)
        assertTrue("settled in $rounds rounds", rounds <= 3)
    }

    @Test fun stateLowerThanOursTakesIt() {
        val link = FakeLink(); val s = speed(link); link.connect(); s.onFrame(false)
        s.msg(SpeedMsg.Request(1, 500)); s.onFrame(false); s.accept(); s.onFrame(false)
        link.raw.clear()
        s.msg(SpeedMsg.State(200)); s.onFrame(false)
        assertEquals(200, s.ui.value.shared)
        assertEquals(listOf<SpeedMsg>(SpeedMsg.State(200)), link.sent)
        link.raw.clear()
        s.msg(SpeedMsg.State(200)); s.onFrame(false)   // the same: nothing to say
        assertTrue(link.sent.isEmpty())
    }

    @Test fun stateIgnoredWhileARequestWaits() {
        val link = FakeLink(); val s = speed(link); link.connect(); s.onFrame(false)
        s.msg(SpeedMsg.Request(1, 500)); s.onFrame(false); s.accept(); s.onFrame(false)
        s.request(800); s.onFrame(false)
        s.msg(SpeedMsg.State(200)); s.onFrame(false)
        assertEquals(500, s.ui.value.shared)
    }

    @Test fun slowedSentOnChangeAndRepeated() {
        val link = FakeLink(); val s = speed(link); link.connect(); s.onFrame(false)
        fun slowed() = link.sent.filterIsInstance<SpeedMsg.Slowed>()
        s.onFrame(false)
        assertTrue(slowed().isEmpty())
        s.onFrame(true)
        assertEquals(listOf(SpeedMsg.Slowed(true)), slowed())
        now += 500; s.onFrame(true)
        assertEquals(1, slowed().size)
        now += 500; s.onFrame(true)
        assertEquals(listOf(SpeedMsg.Slowed(true), SpeedMsg.Slowed(true)), slowed())
        now += 100; s.onFrame(false)
        assertEquals(SpeedMsg.Slowed(false), slowed().last())
        val n = slowed().size
        now += 5_000; s.onFrame(false)
        assertEquals(n, slowed().size)   // off is said once
    }

    @Test fun slowedResentAfterReconnect() {
        val link = FakeLink(); val s = speed(link); link.connect(); s.onFrame(true)
        link.drop(); s.onFrame(true)
        link.raw.clear()
        link.connect(); s.onFrame(true)
        assertTrue(link.sent.contains(SpeedMsg.Slowed(true)))
    }

    @Test fun slowedExpiresAfterThreeSeconds() {
        val link = FakeLink(); val s = speed(link); link.connect(); s.onFrame(false)
        s.msg(SpeedMsg.Slowed(true)); s.onFrame(false)
        assertTrue(s.partnerSlowed)
        now += 2_000; s.onFrame(false)
        assertTrue(s.partnerSlowed)
        s.msg(SpeedMsg.Slowed(true)); s.onFrame(false)   // refreshed
        now += 2_500; s.onFrame(false)
        assertTrue(s.partnerSlowed)
        now += 501; s.onFrame(false)
        assertFalse(s.partnerSlowed)
        s.msg(SpeedMsg.Slowed(true)); s.onFrame(false)
        s.msg(SpeedMsg.Slowed(false)); s.onFrame(false)
        assertFalse(s.partnerSlowed)
    }

    @Test fun onlyOneRequestAtATime() {
        val link = FakeLink(); val s = speed(link); link.connect(); s.onFrame(false)
        s.request(300); s.onFrame(false)
        s.request(500); s.onFrame(false)
        assertEquals(1, link.sent.filterIsInstance<SpeedMsg.Request>().size)
        assertEquals(300, s.ui.value.waitingFor)

        val link2 = FakeLink(); val t = speed(link2); link2.connect(); t.onFrame(false)
        t.msg(SpeedMsg.Request(4, 200)); t.onFrame(false)
        t.request(500); t.onFrame(false)
        assertTrue(link2.sent.none { it is SpeedMsg.Request })
        assertNull(t.ui.value.waitingFor)
    }

    @Test fun ignoresOtherMessageTypes() {
        val link = FakeLink(); val s = speed(link); link.connect(); s.onFrame(false)
        val (_, payload) = CoopSpeedWire.encode(SpeedMsg.Request(1, 300))
        s.onMessage(CoopMessage(0x0301, payload))   // the lock's range
        s.onMessage(CoopMessage(0x0201, payload))   // a battle's
        s.onMessage(CoopMessage(0x0100, payload))   // presence
        s.onMessage(CoopMessage(0x0405, payload))   // ours, but no such message
        s.onMessage(CoopMessage(CoopSpeedWire.REQUEST, byteArrayOf(1, 1, 0x2C)))   // short
        s.onFrame(false)
        assertNull(s.ui.value.asked)
        assertEquals(100, s.ui.value.shared)
    }

    @Test fun closeStopsEverything() {
        val p = Linked(); p.shareAt(200)
        p.a.close()
        assertNull(p.a.engineSpeed)
        p.la.raw.clear()
        p.a.request(300); p.a.msg(SpeedMsg.Request(5, 400)); p.a.onFrame(true)
        assertTrue(p.la.sent.isEmpty())
        assertNull(p.a.ui.value.asked)
    }
}
