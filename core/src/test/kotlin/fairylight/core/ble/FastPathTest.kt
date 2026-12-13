package fairylight.core.ble

import fairylight.core.EventId
import fairylight.core.FakeClock
import fairylight.core.GuestAlert
import fairylight.core.MessageId
import fairylight.core.PeerId
import fairylight.core.ZoneId
import fairylight.core.envelope
import kotlin.test.Test
import kotlin.test.assertEquals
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

    @Test
    fun heard_alert_becomes_an_envelope_for_our_event() {
        val fast = FastPath(clock) { EventId(7) }
        val env = fast.toEnvelope(AlertAdvert(MessageId(3), ZoneId(1), hops = 2, eventTag = eventTag(EventId(7))))!!
        assertEquals(MessageId(3), env.id)
        assertEquals(EventId(7), env.eventId)
        assertEquals(GuestAlert(ZoneId(1)), env.body)
        assertEquals(2, env.hops)
    }

    @Test
    fun alert_of_another_event_keeps_no_event() {
        val fast = FastPath(clock) { EventId(7) }
        val env = fast.toEnvelope(AlertAdvert(MessageId(3), null, 0, eventTag = eventTag(EventId(8))))!!
        assertNull(env.eventId)
        assertEquals(PeerId(0), env.origin)
    }
}
