package fairylight.core

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class GuestWiringTest {
    private val clock = FakeClock()
    private val sig = byteArrayOf(7)

    @Test
    fun replies_reach_tracker_without_any_ui_collecting() = runTest {
        val air = InMemoryAir()
        val guest = MeshNode(PeerId(1), air.radioFor(PeerId(1)), MeshStore(clock), backgroundScope)
        val team = MeshNode(PeerId(2), air.radioFor(PeerId(2)), MeshStore(clock), backgroundScope)
        air.link(PeerId(1), PeerId(2))
        val tracker = GuestAlertTracker(clock) { r, _ -> r.signature.contentEquals(sig) }
        backgroundScope.followNode(tracker, guest)
        runCurrent()

        val alert = guest.send(GuestAlert(null), null)
        tracker.onSent(alert)
        team.send(AlertReply(alert.id, ReplyKind.COMING, sig), null)
        runCurrent()

        assertEquals(GuestPhase.COMING, tracker.state.value.phase)
    }

    @Test
    fun peers_and_ticks_reach_tracker() = runTest {
        val air = InMemoryAir()
        val guest = MeshNode(PeerId(1), air.radioFor(PeerId(1)), MeshStore(clock), backgroundScope)
        val tracker = GuestAlertTracker(clock) { _, _ -> true }
        backgroundScope.followNode(tracker, guest, tickMillis = 1_000)
        runCurrent()
        assertTrue(tracker.state.value.noPeersNearby)

        tracker.onSent(guest.send(GuestAlert(null), null))
        clock.advance(GuestAlertTracker.RECEIVE_TIMEOUT_MILLIS)
        advanceTimeBy(1_001)
        assertTrue(tracker.state.value.showFallback)
    }
}
