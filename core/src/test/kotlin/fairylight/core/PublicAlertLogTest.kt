package fairylight.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PublicAlertLogTest {
    private val good = byteArrayOf(1)
    private val log = PublicAlertLog(EventId(42)) { _, alert -> alert.signature.contentEquals(good) }

    private fun public(id: Long, text: String, at: Long, signature: ByteArray = good, eventId: EventId? = EventId(42)) =
        envelope(PublicAlert(at, text, signature), eventId = eventId, id = MessageId(id))

    @Test
    fun verified_alerts_of_this_event_show_newest_first_once() {
        log.onDelivered(public(1, "First", at = 10))
        log.onDelivered(public(2, "Second", at = 20))
        log.onDelivered(public(1, "First", at = 10))
        assertEquals(listOf("Second", "First"), log.alerts.value.map { it.text })
    }

    @Test
    fun forged_or_foreign_alerts_never_show() {
        log.onDelivered(public(1, "Fake", at = 10, signature = byteArrayOf(9)))
        log.onDelivered(public(2, "Other event", at = 10, eventId = EventId(7)))
        log.onDelivered(public(3, "No event", at = 10, eventId = null))
        assertTrue(log.alerts.value.isEmpty())
    }

    @Test
    fun signing_bytes_cover_event_message_time_and_text() {
        val base = publicAlertSigningBytes(EventId(1), MessageId(2), 3, "Leave now")
        listOf(
            publicAlertSigningBytes(EventId(9), MessageId(2), 3, "Leave now"),
            publicAlertSigningBytes(EventId(1), MessageId(9), 3, "Leave now"),
            publicAlertSigningBytes(EventId(1), MessageId(2), 9, "Leave now"),
            publicAlertSigningBytes(EventId(1), MessageId(2), 3, "Leave later"),
        ).forEach { assertTrue(!it.contentEquals(base)) }
    }
}
