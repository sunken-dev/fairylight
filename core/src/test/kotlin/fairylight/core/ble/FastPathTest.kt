package fairylight.core.ble

import fairylight.core.AlertReply
import fairylight.core.CancelProof
import fairylight.core.EventId
import fairylight.core.GuestCancel
import fairylight.core.ReplyKind
import fairylight.core.ReplyVerifier
import fairylight.core.FakeClock
import fairylight.core.GuestAlert
import fairylight.core.MeshStore
import fairylight.core.MessageId
import fairylight.core.ZoneId
import fairylight.core.envelope
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FastPathTest {
    private val clock = FakeClock()

    @Test
    fun alert_is_relayed_for_five_minutes() {
        val fast = FastPath(clock) { EventId(7) }
        fast.relay(envelope(GuestAlert(ZoneId(2)), hops = 1, eventId = EventId(7), id = MessageId(1)))
        assertEquals(listOf(AlertAdvert(MessageId(1), ZoneId(2), 1, eventTag(EventId(7)))), fast.current())
        clock.advance(MeshTiming.ALERT_RELAY_MILLIS - 1)
        assertEquals(1, fast.current().size)
        clock.advance(1)
        assertTrue(fast.current().isEmpty())
    }

    @Test
    fun only_guest_alerts_are_relayed_and_newest_first() {
        val fast = FastPath(clock) { null }
        fast.relay(envelope(fairylight.core.WristNumber(MessageId(9), byteArrayOf(1))))
        fast.relay(envelope(GuestAlert(null), id = MessageId(1)))
        clock.advance(10)
        fast.relay(envelope(GuestAlert(null), id = MessageId(2)))
        assertEquals(listOf(MessageId(2), MessageId(1)), fast.current().map { it.alertId })
    }

    @Test
    fun relay_list_is_capped_and_keeps_the_newest() {
        val fast = FastPath(clock) { null }
        repeat(100) {
            fast.relay(envelope(GuestAlert(null), id = MessageId(it.toLong())))
            clock.advance(1)
        }
        val current = fast.current()
        assertEquals(FastPath.MAX_RELAYED, current.size)
        assertEquals(MessageId(99), current.first().alertId)
    }

    private val alertId = MessageId(1)
    private fun alert() = envelope(GuestAlert(null), id = alertId, eventId = EventId(7))
    private fun coming() = envelope(AlertReply(alertId, ReplyKind.COMING, ByteArray(64)), eventId = EventId(7))
    private fun pathTrusting(signed: Boolean?) = FastPath(clock, replyVerifier = { signed?.let { ok -> ReplyVerifier { _, _ -> ok } } }) { EventId(7) }

    @Test
    fun a_signed_coming_reply_ends_the_relay_of_its_alert() {
        val fast = pathTrusting(signed = true)
        fast.relay(alert())

        fast.relay(coming())

        assertTrue(fast.current().isEmpty())
    }

    @Test
    fun a_coming_reply_that_cannot_be_verified_keeps_the_relay() {
        val forged = pathTrusting(signed = false)
        val withoutEventCode = pathTrusting(signed = null)
        listOf(forged, withoutEventCode).forEach { it.relay(alert()) }

        listOf(forged, withoutEventCode).forEach { it.relay(coming()) }

        assertEquals(listOf(alertId), forged.current().map { it.alertId })
        assertEquals(listOf(alertId), withoutEventCode.current().map { it.alertId })
    }

    @Test
    fun a_received_reply_keeps_the_relay() {
        val fast = pathTrusting(signed = true)
        fast.relay(alert())

        fast.relay(envelope(AlertReply(alertId, ReplyKind.RECEIVED, ByteArray(64)), eventId = EventId(7)))

        assertEquals(1, fast.current().size)
    }

    @Test
    fun the_guests_own_cancel_ends_the_relay_and_a_forged_one_does_not() {
        val secret = CancelProof.newSecret(kotlin.random.Random(1))
        val call = CancelProof.alertIdFor(secret)
        val fast = FastPath(clock) { null }
        fast.relay(envelope(GuestAlert(null), id = call))

        fast.relay(envelope(GuestCancel(call, ByteArray(CancelProof.SECRET_BYTES))))
        val afterForged = fast.current().size
        fast.relay(envelope(GuestCancel(call, secret)))

        assertEquals(1, afterForged)
        assertTrue(fast.current().isEmpty())
    }

    @Test
    fun a_settled_alert_heard_again_is_not_relayed() {
        val fast = FastPath(clock) { EventId(7) }
        fast.settle(alertId)

        fast.relay(alert())

        assertTrue(fast.current().isEmpty())
    }

    @Test
    fun heard_alert_becomes_an_envelope_for_our_event() {
        val fast = FastPath(clock) { EventId(7) }
        val env = fast.toEnvelope(AlertAdvert(MessageId(3), ZoneId(1), hops = 2, eventTag = eventTag(EventId(7))))!!
        assertEquals(MessageId(3), env.id)
        assertEquals(EventId(7), env.eventId)
        assertEquals(GuestAlert(ZoneId(1)), env.body)
        assertEquals(2, env.hops)
    }

    private val foreign = AlertAdvert(MessageId(3), ZoneId(1), hops = 1, eventTag = eventTag(EventId(8)))

    @Test
    fun an_alert_of_another_event_is_no_message_of_this_event() {
        assertNull(FastPath(clock) { EventId(7) }.toEnvelope(foreign))
        assertNull(FastPath(clock) { null }.toEnvelope(foreign))
    }

    @Test
    fun an_alert_of_another_event_is_passed_on_for_that_event() {
        val fast = FastPath(clock) { EventId(7) }

        assertTrue(fast.passOn(foreign))

        assertEquals(listOf(foreign.copy(hops = 2)), fast.current())
        assertFalse(fast.passOn(foreign), "it is already passed on")
    }

    @Test
    fun an_alert_of_another_event_is_not_passed_on_again_after_five_minutes() {
        val fast = FastPath(clock) { EventId(7) }
        fast.passOn(foreign)
        clock.advance(MeshTiming.ALERT_RELAY_MILLIS)
        fast.current()

        assertFalse(fast.passOn(foreign), "two phones would keep it going between them forever")
        assertTrue(fast.current().isEmpty())
    }

    @Test
    fun an_alert_that_travelled_too_far_or_names_no_event_is_not_passed_on() {
        val fast = FastPath(clock) { EventId(7) }

        assertFalse(fast.passOn(foreign.copy(hops = MeshStore.MAX_HOPS)))
        assertFalse(fast.passOn(foreign.copy(eventTag = eventTag(null))))
        assertTrue(fast.current().isEmpty())
    }

    @Test
    fun alerts_of_other_events_never_push_out_one_of_this_event() {
        val fast = FastPath(clock) { EventId(7) }
        fast.relay(alert())

        repeat(100) { fast.passOn(foreign.copy(alertId = MessageId(100L + it))) }

        assertEquals(FastPath.MAX_RELAYED, fast.current().size)
        assertTrue(alertId in fast.current().map { it.alertId })
    }

    @Test
    fun a_signed_resolved_reply_ends_the_relay_of_its_alert() {
        val fast = pathTrusting(signed = true)
        fast.relay(alert())

        fast.relay(envelope(AlertReply(alertId, ReplyKind.RESOLVED, ByteArray(64)), eventId = EventId(7)))

        assertTrue(fast.current().isEmpty())
    }
}
