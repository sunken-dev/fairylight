package fairylight.sunken.dev.guest

import fairylight.core.CancelProof
import fairylight.core.EventId
import fairylight.core.GuestAlert
import fairylight.core.GuestAlertTracker
import fairylight.core.GuestPhase
import fairylight.core.MeshNode
import fairylight.core.MeshStore
import fairylight.core.MonotonicClock
import fairylight.core.PeerId
import fairylight.core.ZoneId
import fairylight.core.InMemoryAir
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GuestCallerTest {
    private var now = 0L
    private val clock = MonotonicClock { now }

    @Test
    fun a_call_goes_out_once_with_an_id_the_guest_can_prove_and_waits_while_open() = runTest {
        val air = InMemoryAir()
        val guest = MeshNode(PeerId(1), air.radioFor(PeerId(1)), MeshStore(clock), backgroundScope)
        val team = MeshNode(PeerId(2), air.radioFor(PeerId(2)), MeshStore(clock), backgroundScope)
        air.link(PeerId(1), PeerId(2))
        val atTeam = mutableListOf<fairylight.core.Envelope>()
        backgroundScope.launch { team.delivered.collect { atTeam += it } }
        val tracker = GuestAlertTracker(clock) { _, _ -> true }
        val caller = GuestCaller(guest, tracker, eventId = { EventId(7) }, zoneHint = { ZoneId(2) })
        testScheduler.runCurrent()

        val first = async { caller.call() }
        val second = async { caller.call() }
        assertTrue(first.await())
        assertFalse("one call at a time", second.await())
        testScheduler.runCurrent()
        val call = atTeam.single { it.body is GuestAlert }
        assertEquals(ZoneId(2), (call.body as GuestAlert).zone)
        assertEquals(GuestPhase.SENT, tracker.state.value.phase)
        assertTrue(tracker.state.value.calls.single().let { CancelProof.proves(call.id, it.secret) })
        assertFalse(caller.canCall())

        now += GuestAlertTracker.RECEIVE_TIMEOUT_MILLIS
        tracker.tick()
        assertTrue("no answer: the guest may call again", caller.canCall())
    }
}
