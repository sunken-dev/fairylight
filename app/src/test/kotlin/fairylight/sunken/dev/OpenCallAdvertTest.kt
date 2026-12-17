package fairylight.sunken.dev

import fairylight.core.GuestAlertState
import fairylight.core.GuestPhase
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenCallAdvertTest {
    private val minute = 60_000L

    private fun state(phase: GuestPhase, comingAt: Long? = null) = GuestAlertState(phase = phase, comingAtMillis = comingAt)

    @Test
    fun no_call_is_advertised_without_one() {
        assertFalse(advertisesOpenCall(state(GuestPhase.IDLE), now = 0))
    }

    @Test
    fun a_sent_call_is_advertised() {
        assertTrue(advertisesOpenCall(state(GuestPhase.SENT), now = 0))
    }

    @Test
    fun a_received_call_is_advertised() {
        assertTrue(advertisesOpenCall(state(GuestPhase.RECEIVED), now = 0))
    }

    @Test
    fun a_call_someone_is_coming_to_stays_findable_until_just_before_fifteen_minutes() {
        assertTrue(advertisesOpenCall(state(GuestPhase.COMING, comingAt = 0), now = 15 * minute - 1))
    }

    @Test
    fun a_call_someone_is_coming_to_is_no_longer_advertised_after_fifteen_minutes() {
        assertFalse(advertisesOpenCall(state(GuestPhase.COMING, comingAt = 0), now = 15 * minute))
    }

    @Test
    fun a_coming_reply_of_unknown_time_keeps_the_call_findable() {
        assertTrue(advertisesOpenCall(state(GuestPhase.COMING, comingAt = null), now = 60 * minute))
    }
}
