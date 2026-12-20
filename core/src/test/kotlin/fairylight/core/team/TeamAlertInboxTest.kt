package fairylight.core.team

import fairylight.core.EventId
import fairylight.core.FakeClock
import fairylight.core.GuestAlert
import fairylight.core.MessageId
import fairylight.core.ReplyKind
import fairylight.core.ReplyVerifier
import fairylight.core.ZoneId
import fairylight.core.envelope
import fairylight.core.reply
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TeamAlertInboxTest {
    private val clock = FakeClock(100_000)
    private val good = byteArrayOf(1)
    private val inbox = TeamAlertInbox(EventId(42), ReplyVerifier { r, _ -> r.signature.contentEquals(good) }, clock)

    private fun guestAlert(id: Long, eventId: EventId? = EventId(42), age: Long = 0, zone: Int? = 2) =
        envelope(GuestAlert(zone?.let(::ZoneId)), eventId = eventId, ageMillis = age, id = MessageId(id))

    private fun only() = inbox.alerts.value.single()

    private fun call(id: Long, from: String = "Kim", zone: Int = 1, at: Long = 500) = TeamMessage.TeamCall(MessageId(id), at, from, ZoneId(zone), member = 7)

    @Test
    fun a_signed_guest_reply_never_names_who_comes_to_a_teammate_call() {
        inbox.onTeamCall(call(5), origin = fairylight.core.PeerId(9), hops = 1, ageMillis = 0, mine = false)
        inbox.onDelivered(reply(MessageId(5), ReplyKind.COMING, good))
        assertNull(only().comingBy)
    }

    @Test
    fun a_teammate_call_rings_others_with_who_and_where() {
        inbox.onTeamCall(call(5), origin = fairylight.core.PeerId(9), hops = 1, ageMillis = 10_000, mine = false)
        assertEquals("Kim", only().teammate)
        assertNull(only().comingBy)
        assertEquals(ZoneId(1), only().zone)
        assertEquals(90_000, only().heardAtMillis)
        assertEquals(fairylight.core.PeerId(9), only().origin)
        assertTrue(only().heardDirectly)
        assertTrue(inbox.ringing.value)
        assertFalse(inbox.needsReceived(MessageId(5)), "team calls need no receipt")
    }

    @Test
    fun my_own_call_is_listed_but_does_not_ring_me() {
        inbox.onTeamCall(call(5), origin = fairylight.core.PeerId(0), hops = 0, ageMillis = 0, mine = true)
        assertTrue(only().mine)
        assertFalse(inbox.ringing.value)
    }

    @Test
    fun a_teammate_coming_stops_the_ringing_and_names_who_comes() {
        inbox.onTeamCall(call(5), origin = fairylight.core.PeerId(9), hops = 1, ageMillis = 0, mine = false)
        inbox.onTeamMessage(TeamMessage.Coming(MessageId(5), 600, "Sam"))
        assertEquals(TeamAlertPhase.COMING, only().phase)
        assertEquals("Sam", only().comingBy)
        assertFalse(inbox.ringing.value)
    }

    @Test
    fun coming_before_the_call_is_kept_and_a_repeated_call_changes_nothing() {
        inbox.onTeamMessage(TeamMessage.Coming(MessageId(5), 600, "Sam"))
        inbox.onTeamCall(call(5), origin = fairylight.core.PeerId(9), hops = 1, ageMillis = 0, mine = false)
        inbox.onTeamCall(call(5, from = "Other"), origin = fairylight.core.PeerId(9), hops = 1, ageMillis = 0, mine = false)
        assertEquals(TeamAlertPhase.COMING, only().phase)
        assertEquals("Kim", only().teammate)
    }

    @Test
    fun coming_never_targets_a_guest_alert() {
        inbox.onDelivered(guestAlert(1))
        inbox.onTeamMessage(TeamMessage.Coming(MessageId(1), 600, "Sam"))
        assertEquals(TeamAlertPhase.NEW, only().phase, "a guest alert only counts signed replies")
    }

    @Test
    fun alert_of_this_event_is_new_and_rings() {
        inbox.onDelivered(guestAlert(1, age = 30_000))
        assertEquals(TeamAlertPhase.NEW, only().phase)
        assertEquals(ZoneId(2), only().zone)
        assertEquals(70_000, only().heardAtMillis)
        assertTrue(only().hasEventCode)
        assertTrue(inbox.ringing.value)
        assertTrue(inbox.needsReceived(MessageId(1)))
    }

    @Test
    fun alerts_of_other_events_are_ignored() {
        inbox.onDelivered(guestAlert(1, eventId = EventId(7)))
        assertTrue(inbox.alerts.value.isEmpty())
        assertFalse(inbox.ringing.value)
    }

    @Test
    fun an_alert_without_event_code_gets_no_zone_name_of_this_event() {
        inbox.onDelivered(guestAlert(1, eventId = null, zone = 2))
        assertNull(only().zone, "its zone number may belong to another event")
    }

    @Test
    fun alert_without_event_code_is_listed_but_does_not_ring() {
        inbox.onDelivered(guestAlert(1, eventId = null))
        assertFalse(only().hasEventCode)
        assertFalse(inbox.ringing.value)
        assertFalse(inbox.needsReceived(MessageId(1)))
    }

    @Test
    fun verified_received_keeps_ringing_and_stops_the_auto_reply() {
        inbox.onDelivered(guestAlert(1))
        inbox.onDelivered(reply(MessageId(1), ReplyKind.RECEIVED, good))
        assertEquals(TeamAlertPhase.RECEIVED, only().phase)
        assertTrue(inbox.ringing.value)
        assertFalse(inbox.needsReceived(MessageId(1)))
    }

    @Test
    fun unverified_replies_are_ignored() {
        inbox.onDelivered(guestAlert(1))
        inbox.onDelivered(reply(MessageId(1), ReplyKind.COMING, byteArrayOf(9)))
        assertEquals(TeamAlertPhase.NEW, only().phase)
    }

    @Test
    fun someone_coming_stops_ringing() {
        inbox.onDelivered(guestAlert(1))
        inbox.onDelivered(reply(MessageId(1), ReplyKind.COMING, good))
        assertEquals(TeamAlertPhase.COMING, only().phase)
        assertFalse(only().comingIsMe)
        assertFalse(inbox.ringing.value)
    }

    @Test
    fun coming_myself_is_remembered() {
        inbox.onDelivered(guestAlert(1))
        inbox.markComing(MessageId(1))
        assertTrue(only().comingIsMe)
        assertFalse(inbox.ringing.value)
    }

    @Test
    fun resolved_closes_the_alert_with_the_name() {
        inbox.onDelivered(guestAlert(1))
        inbox.onTeamMessage(TeamMessage.AlertResolved(MessageId(1), 0, "Kim"))
        assertEquals(TeamAlertPhase.RESOLVED, only().phase)
        assertEquals("Kim", only().resolvedBy)
        assertFalse(inbox.ringing.value)
    }

    @Test
    fun replies_and_texts_arriving_before_the_alert_are_applied_when_it_arrives() {
        inbox.onDelivered(reply(MessageId(1), ReplyKind.COMING, good))
        inbox.onGuestText(MessageId(1), "17")
        inbox.onDelivered(guestAlert(1))
        assertEquals(TeamAlertPhase.COMING, only().phase)
        assertEquals("17", only().guest)
    }

    @Test
    fun guest_text_is_attached_and_duplicates_are_one_entry() {
        inbox.onDelivered(guestAlert(1))
        inbox.onDelivered(guestAlert(1))
        inbox.onGuestText(MessageId(1), "Alex")
        assertEquals("Alex", only().guest)
        assertNull(inbox.alerts.value.firstOrNull { it.id == MessageId(2) })
    }

    @Test
    fun first_guest_text_stays() {
        inbox.onDelivered(guestAlert(1))
        inbox.onGuestText(MessageId(1), "17")
        inbox.onGuestText(MessageId(1), "99")
        assertEquals("17", only().guest)
    }

    @Test
    fun many_updates_for_an_unknown_alert_stay_small_and_safe() {
        repeat(50_000) {
            inbox.onGuestText(MessageId(1), "x$it")
            inbox.onDelivered(reply(MessageId(1), ReplyKind.RECEIVED, good))
        }
        inbox.onDelivered(guestAlert(1))
        assertEquals("x0", only().guest)
        assertEquals(TeamAlertPhase.RECEIVED, only().phase)
    }

    @Test
    fun updates_for_alerts_never_heard_are_capped() {
        repeat(10_000) { inbox.onGuestText(MessageId(it.toLong() + 1_000), "x") }
        assertTrue(inbox.pendingCount() <= TeamAlertInbox.MAX_PENDING)
    }

    @Test
    fun alerts_without_event_code_are_capped() {
        repeat(500) { inbox.onDelivered(guestAlert(it.toLong() + 1, eventId = null)) }
        assertEquals(TeamAlertInbox.MAX_WITHOUT_CODE, inbox.alerts.value.size)
    }

    @Test
    fun origin_and_direct_hearing_are_recorded() {
        inbox.onDelivered(guestAlert(1).copy(origin = fairylight.core.PeerId(77), hops = 1))
        assertEquals(fairylight.core.PeerId(77), only().origin)
        assertTrue(only().heardDirectly)
        inbox.onDelivered(guestAlert(2).copy(hops = 3))
        assertEquals(false, inbox.alerts.value.first { it.id == MessageId(2) }.heardDirectly)
    }

    @Test
    fun added_zones_resolve_the_same_way_in_any_order() {
        val early = TeamMessage.AlertZone(MessageId(1), atWall = 10, zone = ZoneId(3))
        val late = TeamMessage.AlertZone(MessageId(1), atWall = 20, zone = ZoneId(1))
        val other = TeamAlertInbox(EventId(42), ReplyVerifier { _, _ -> true }, clock)
        inbox.onDelivered(guestAlert(1, zone = null))
        inbox.onTeamMessage(late)
        inbox.onTeamMessage(early)
        other.onTeamMessage(early)
        other.onDelivered(guestAlert(1, zone = null))
        other.onTeamMessage(late)
        assertEquals(ZoneId(3), only().zone)
        assertEquals(ZoneId(3), other.alerts.value.single().zone)
    }

    @Test
    fun the_alert_own_zone_is_never_replaced() {
        inbox.onDelivered(guestAlert(1, zone = 2))
        inbox.onTeamMessage(TeamMessage.AlertZone(MessageId(1), atWall = 1, zone = ZoneId(0)))
        assertEquals(ZoneId(2), only().zone)
    }

    @Test
    fun open_alerts_come_first_then_newest() {
        inbox.onDelivered(guestAlert(1))
        clock.advance(1_000)
        inbox.onDelivered(guestAlert(2))
        inbox.onTeamMessage(TeamMessage.AlertResolved(MessageId(2), 0, "Kim"))
        clock.advance(1_000)
        inbox.onDelivered(guestAlert(3))
        assertEquals(listOf(3L, 1L, 2L), inbox.alerts.value.map { it.id.value })
    }

    private val secret = fairylight.core.CancelProof.newSecret(kotlin.random.Random(3))
    private val proven = fairylight.core.CancelProof.alertIdFor(secret)

    private fun cancel(alertId: MessageId = proven, with: ByteArray = secret, eventId: EventId? = EventId(42)) =
        envelope(fairylight.core.GuestCancel(alertId, with), eventId = eventId)

    @Test
    fun a_proven_cancel_closes_the_alert_and_stops_ringing() {
        inbox.onDelivered(guestAlert(proven.value))
        assertTrue(inbox.ringing.value)
        inbox.onDelivered(cancel())
        assertEquals(TeamAlertPhase.CANCELLED, only().phase)
        assertFalse(only().open)
        assertFalse(inbox.ringing.value)
    }

    @Test
    fun a_cancel_with_a_wrong_secret_or_for_another_event_is_ignored() {
        inbox.onDelivered(guestAlert(proven.value))
        inbox.onDelivered(cancel(with = fairylight.core.CancelProof.newSecret(kotlin.random.Random(4))))
        inbox.onDelivered(cancel(eventId = EventId(43)))
        assertEquals(TeamAlertPhase.NEW, only().phase)
        assertTrue(inbox.ringing.value)
    }

    @Test
    fun a_cancel_arriving_before_its_alert_is_applied_when_the_alert_comes() {
        inbox.onDelivered(cancel())
        inbox.onDelivered(guestAlert(proven.value))
        assertEquals(TeamAlertPhase.CANCELLED, only().phase)
        assertFalse(inbox.ringing.value)
    }

    @Test
    fun a_resolved_alert_stays_resolved_and_a_cancelled_one_cannot_be_taken_on() {
        inbox.onDelivered(guestAlert(proven.value))
        inbox.onTeamMessage(TeamMessage.AlertResolved(proven, 600, "Kim"))
        inbox.onDelivered(cancel())
        assertEquals(TeamAlertPhase.RESOLVED, only().phase)

        val other = fairylight.core.CancelProof.newSecret(kotlin.random.Random(5))
        val otherId = fairylight.core.CancelProof.alertIdFor(other)
        inbox.onDelivered(guestAlert(otherId.value))
        inbox.onDelivered(cancel(otherId, other))
        inbox.markComing(otherId)
        assertEquals(TeamAlertPhase.CANCELLED, inbox.phaseOf(otherId))
    }

    @Test
    fun a_cancel_never_closes_a_teammates_call() {
        inbox.onTeamCall(call(proven.value), origin = fairylight.core.PeerId(9), hops = 1, ageMillis = 0, mine = false)
        inbox.onDelivered(cancel())
        assertEquals(TeamAlertPhase.NEW, only().phase)
    }

    @Test
    fun made_up_cancels_do_not_push_out_updates_kept_for_calls_not_heard_yet() {
        inbox.onTeamMessage(TeamMessage.AlertResolved(proven, 600, "Kim"))
        val random = kotlin.random.Random(9)
        repeat(TeamAlertInbox.MAX_PENDING + 50) {
            val bogus = fairylight.core.CancelProof.newSecret(random)
            inbox.onDelivered(cancel(fairylight.core.CancelProof.alertIdFor(bogus), bogus))
        }
        inbox.onDelivered(guestAlert(proven.value))
        assertEquals(TeamAlertPhase.RESOLVED, only().phase)
    }

    @Test
    fun a_proven_cancel_closes_an_alert_sent_without_an_event_code() {
        inbox.onDelivered(guestAlert(proven.value, eventId = null))
        inbox.onDelivered(cancel(eventId = null))
        assertEquals(TeamAlertPhase.CANCELLED, only().phase)
        assertFalse(only().open)
    }

    @Test
    fun a_proven_cancel_without_an_event_code_closes_an_alert_that_came_later() {
        inbox.onDelivered(cancel(eventId = null))
        inbox.onDelivered(guestAlert(proven.value, eventId = null))
        assertEquals(TeamAlertPhase.CANCELLED, only().phase)
    }

    @Test
    fun a_cancel_without_a_valid_proof_leaves_an_alert_without_an_event_code_open() {
        inbox.onDelivered(guestAlert(proven.value, eventId = null))
        inbox.onDelivered(cancel(with = fairylight.core.CancelProof.newSecret(kotlin.random.Random(4)), eventId = null))
        assertEquals(TeamAlertPhase.NEW, only().phase)
    }
}
