package fairylight.sunken.dev.team

import fairylight.core.MessageId
import fairylight.core.ZoneId
import fairylight.core.team.TeamAlert
import fairylight.core.team.TeamAlertPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EscalationTest {
    private fun alert(id: Long, heardAt: Long, phase: TeamAlertPhase = TeamAlertPhase.NEW) =
        TeamAlert(MessageId(id), ZoneId(0), heardAt, phase, comingIsMe = false, guest = null, hasEventCode = true, resolvedBy = null)

    @Test
    fun a_new_call_rings_a_free_member_but_not_a_busy_one() {
        val call = alert(1, heardAt = 0)
        assertEquals(RingPlan(call, escalated = false), ringPlan(listOf(call), monoNow = 60_000, busy = false))
        assertNull(ringPlan(listOf(call), monoNow = 60_000, busy = true))
    }

    @Test
    fun after_two_minutes_without_anyone_coming_everyone_is_rung_again_louder() {
        val call = alert(1, heardAt = 0, phase = TeamAlertPhase.RECEIVED)
        assertEquals(RingPlan(call, escalated = false), ringPlan(listOf(call), monoNow = ESCALATE_AFTER_MILLIS - 1, busy = false))
        assertEquals(RingPlan(call, escalated = true), ringPlan(listOf(call), monoNow = ESCALATE_AFTER_MILLIS, busy = false))
        assertEquals(RingPlan(call, escalated = true), ringPlan(listOf(call), monoNow = ESCALATE_AFTER_MILLIS, busy = true))
    }

    @Test
    fun a_call_someone_is_coming_to_never_escalates() {
        assertNull(ringPlan(listOf(alert(1, heardAt = 0, phase = TeamAlertPhase.COMING)), monoNow = 10 * ESCALATE_AFTER_MILLIS, busy = false))
    }

    @Test
    fun cancelled_and_resolved_calls_never_ring() {
        val closed = listOf(alert(1, 0, TeamAlertPhase.CANCELLED), alert(2, 0, TeamAlertPhase.RESOLVED))
        assertNull(ringPlan(closed, monoNow = 10 * ESCALATE_AFTER_MILLIS, busy = false))
    }

    @Test
    fun the_oldest_unanswered_call_escalates_before_a_newer_one_rings() {
        val older = alert(1, heardAt = 0)
        val newer = alert(2, heardAt = 100_000)
        assertEquals(RingPlan(older, escalated = true), ringPlan(listOf(newer, older), monoNow = ESCALATE_AFTER_MILLIS + 10_000, busy = false))
    }
}
