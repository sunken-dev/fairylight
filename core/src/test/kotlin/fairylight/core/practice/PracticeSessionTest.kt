package fairylight.core.practice

import fairylight.core.Envelope
import fairylight.core.GuestAlert
import fairylight.core.GuestPhase
import fairylight.core.InMemoryAir
import fairylight.core.MeshNode
import fairylight.core.MeshStore
import fairylight.core.MessageId
import fairylight.core.MonotonicClock
import fairylight.core.PeerId
import fairylight.core.ReplyKind
import fairylight.core.AlertReply
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PracticeSessionTest {
    private fun TestScope.clock() = MonotonicClock { testScheduler.currentTime }

    private suspend fun PracticeSession.alert() {
        tracker.onSent(guestNode.send(GuestAlert(zone = null), eventId = null))
    }

    @Test
    fun guest_sees_received_then_coming_from_simulated_team() = runTest {
        val session = PracticeSession(backgroundScope, clock())
        runCurrent()
        session.alert()
        advanceTimeBy(1_499)
        assertEquals(GuestPhase.SENT, session.tracker.state.value.phase)
        advanceTimeBy(2)
        assertEquals(GuestPhase.RECEIVED, session.tracker.state.value.phase)
        advanceTimeBy(4_500)
        assertEquals(GuestPhase.COMING, session.tracker.state.value.phase)
        assertFalse(session.tracker.state.value.noPeersNearby)
    }

    @Test
    fun repeated_practice_alerts_are_all_answered() = runTest {
        val session = PracticeSession(backgroundScope, clock())
        runCurrent()
        repeat(5) {
            session.alert()
            advanceTimeBy(8_000)
            assertEquals(GuestPhase.COMING, session.tracker.state.value.phase, "alert ${it + 1}")
        }
    }

    @Test
    fun practice_traffic_never_reaches_real_node() = runTest {
        val realAir = InMemoryAir()
        val real = MeshNode(PeerId(1), realAir.radioFor(PeerId(1)), MeshStore(clock()), backgroundScope)
        val other = MeshNode(PeerId(2), realAir.radioFor(PeerId(2)), MeshStore(clock()), backgroundScope)
        realAir.link(PeerId(1), PeerId(2))
        val heard = mutableListOf<Envelope>()
        backgroundScope.launch { real.delivered.collect { heard += it } }
        backgroundScope.launch { other.delivered.collect { heard += it } }
        val session = PracticeSession(backgroundScope, clock())
        runCurrent()

        session.alert()
        advanceTimeBy(10_000)

        assertTrue(heard.isEmpty())
    }

    @Test
    fun close_stops_simulation() = runTest {
        val session = PracticeSession(backgroundScope, clock())
        runCurrent()
        session.close()
        session.alert()
        advanceTimeBy(10_000)
        assertEquals(GuestPhase.SENT, session.tracker.state.value.phase)
    }

    @Test
    fun practice_signatures_verify_only_for_their_alert_and_kind() {
        val sig = PracticeKeys.sign(MessageId(1), ReplyKind.COMING)
        assertTrue(PracticeKeys.verifier.verify(AlertReply(MessageId(1), ReplyKind.COMING, sig), null))
        assertFalse(PracticeKeys.verifier.verify(AlertReply(MessageId(2), ReplyKind.COMING, sig), null))
        assertFalse(PracticeKeys.verifier.verify(AlertReply(MessageId(1), ReplyKind.RECEIVED, sig), null))
    }
}
