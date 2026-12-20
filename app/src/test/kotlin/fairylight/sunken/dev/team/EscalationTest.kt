package fairylight.sunken.dev.team

import fairylight.core.MessageId
import fairylight.core.ZoneId
import fairylight.core.team.TeamAlert
import fairylight.core.team.TeamAlertPhase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EscalationTest {
    private fun alert(id: Long, heardAt: Long, phase: TeamAlertPhase = TeamAlertPhase.NEW, arrivedAt: Long = heardAt) =
        TeamAlert(MessageId(id), ZoneId(0), heardAt, phase, comingIsMe = false, guest = null, hasEventCode = true, resolvedBy = null, arrivedAtMillis = arrivedAt)

    @Test
    fun the_muted_alert_shown_is_the_newest_one_that_still_needs_someone() {
        val older = alert(1, heardAt = 0)
        val newer = alert(2, heardAt = 1_000)
        val coming = alert(3, heardAt = 2_000, phase = TeamAlertPhase.COMING)
        val resolvedHere = alert(4, heardAt = 3_000)
        val all = listOf(older, newer, coming, resolvedHere)
        val muted = all.map { it.id }.toSet()

        assertEquals(newer, mutedAlert(all, muted, silenced = setOf(resolvedHere.id)))
        assertEquals(older, mutedAlert(all, setOf(older.id), silenced = emptySet()))
        assertNull(mutedAlert(all, emptySet(), silenced = emptySet()))
    }

    @Test
    fun a_new_call_rings_a_free_member_but_not_a_busy_one() {
        val call = alert(1, heardAt = 0)
        assertEquals(RingPlan(call, escalated = false, loud = false), ringPlan(listOf(call), monoNow = 60_000, busy = false))
        assertNull(ringPlan(listOf(call), monoNow = 60_000, busy = true))
    }

    @Test
    fun after_two_minutes_without_anyone_coming_everyone_is_rung_again_louder() {
        val call = alert(1, heardAt = 0, phase = TeamAlertPhase.RECEIVED)
        assertEquals(RingPlan(call, escalated = false, loud = false), ringPlan(listOf(call), monoNow = ESCALATE_AFTER_MILLIS - 1, busy = false))
        assertEquals(RingPlan(call, escalated = true, loud = true), ringPlan(listOf(call), monoNow = ESCALATE_AFTER_MILLIS, busy = false))
        assertEquals(RingPlan(call, escalated = true, loud = true), ringPlan(listOf(call), monoNow = ESCALATE_AFTER_MILLIS, busy = true))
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
    fun a_new_call_rings_while_an_older_one_is_escalated_and_stays_loud() {
        val older = alert(1, heardAt = 0)
        val newer = alert(2, heardAt = 150_000)
        assertEquals(RingPlan(newer, escalated = false, loud = true), ringPlan(listOf(newer, older), monoNow = 150_000, busy = false))
        assertEquals("a busy member is only rung for escalations", RingPlan(older, escalated = true, loud = true), ringPlan(listOf(newer, older), monoNow = 150_000, busy = true))
    }

    @Test
    fun a_newer_call_escalating_rings_again() {
        val older = alert(1, heardAt = 0)
        val newer = alert(2, heardAt = 150_000)
        assertEquals(RingPlan(newer, escalated = true, loud = true), ringPlan(listOf(newer, older), monoNow = 150_000 + ESCALATE_AFTER_MILLIS, busy = true))
    }

    @Test
    fun a_call_that_arrives_already_old_rings_normally_first() {
        val late = alert(1, heardAt = 0, arrivedAt = 200_000)
        assertEquals(RingPlan(late, escalated = false, loud = false), ringPlan(listOf(late), monoNow = 200_000, busy = false))
        assertEquals(RingPlan(late, escalated = true, loud = true), ringPlan(listOf(late), monoNow = 200_000 + MIN_RING_BEFORE_ESCALATION_MILLIS, busy = false))
    }

    @Test
    fun plans_follow_the_calls_and_escalate_right_on_time() = runTest {
        val alerts = MutableStateFlow(listOf(alert(1, heardAt = 0)))
        val busy = MutableStateFlow(true)
        val plans = mutableListOf<RingPlan?>()
        backgroundScope.launch { ringPlans(alerts, busy, MutableStateFlow(emptySet()), now = { testScheduler.currentTime }).collect { plans += it } }
        testScheduler.runCurrent()
        assertEquals(listOf<RingPlan?>(null), plans)
        testScheduler.advanceTimeBy(ESCALATE_AFTER_MILLIS - 1)
        testScheduler.runCurrent()
        assertEquals("busy: nothing before the escalation", listOf<RingPlan?>(null), plans)
        testScheduler.advanceTimeBy(1)
        testScheduler.runCurrent()
        assertEquals(true, plans.last()?.escalated)
        alerts.value = listOf(alert(1, heardAt = 0, phase = TeamAlertPhase.COMING))
        testScheduler.runCurrent()
        assertNull(plans.last())
    }

    @Test
    fun a_silenced_call_stops_ringing_at_once_while_other_calls_ring_on() = runTest {
        val older = alert(1, heardAt = 0)
        val newer = alert(2, heardAt = 1_000)
        val silenced = MutableStateFlow(emptySet<MessageId>())
        val plans = mutableListOf<RingPlan?>()
        backgroundScope.launch { ringPlans(MutableStateFlow(listOf(older, newer)), MutableStateFlow(false), silenced, now = { testScheduler.currentTime }).collect { plans += it } }
        testScheduler.runCurrent()
        assertEquals(newer, plans.last()?.alert)

        silenced.value = setOf(newer.id)
        testScheduler.runCurrent()
        assertEquals("the other open call rings on", older, plans.last()?.alert)

        silenced.value = setOf(newer.id, older.id)
        testScheduler.runCurrent()
        assertNull(plans.last())

        silenced.value = setOf(older.id)
        testScheduler.runCurrent()
        assertEquals("rings again once no longer silenced", newer, plans.last()?.alert)
    }

    @Test
    fun deep_sleep_delays_an_escalation_by_at_most_ten_seconds() = runTest {
        // The monotonic clock keeps counting while the phone sleeps; coroutine delays do not.
        var slept = 0L
        val alerts = MutableStateFlow(listOf(alert(1, heardAt = 0)))
        val plans = mutableListOf<RingPlan?>()
        backgroundScope.launch { ringPlans(alerts, MutableStateFlow(true), MutableStateFlow(emptySet()), now = { testScheduler.currentTime + slept }).collect { plans += it } }
        testScheduler.runCurrent()
        slept = ESCALATE_AFTER_MILLIS
        testScheduler.advanceTimeBy(ESCALATION_RECHECK_MILLIS)
        testScheduler.runCurrent()
        assertEquals(true, plans.last()?.escalated)
    }
}
