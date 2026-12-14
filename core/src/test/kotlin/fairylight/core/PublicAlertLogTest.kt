package fairylight.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PublicAlertLogTest {
    private val good = byteArrayOf(1)
    private val log = PublicAlertLog(
        EventId(42),
        verify = { _, alert -> alert.signature.contentEquals(good) },
        verifyWithdrawal = { withdrawal -> withdrawal.signature.contentEquals(good) },
    )

    private fun withdrawal(alertId: Long, signature: ByteArray = good, eventId: EventId? = EventId(42)) =
        envelope(PublicAlertWithdrawal(MessageId(alertId), signature), eventId = eventId, id = MessageId(1_000 + alertId))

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
    fun events_without_public_alerts_show_none_even_when_signed() {
        val closed = PublicAlertLog(EventId(42), verify = { _, _ -> true }, verifyWithdrawal = { true }, allowed = false)
        closed.onDelivered(public(1, "Leave now", at = 10))
        assertTrue(closed.alerts.value.isEmpty())
    }

    @Test
    fun a_signed_withdrawal_removes_the_alert() {
        log.onDelivered(public(1, "First", at = 10))
        log.onDelivered(public(2, "Second", at = 20))
        log.onDelivered(withdrawal(1))
        assertEquals(listOf("Second"), log.alerts.value.map { it.text })
    }

    @Test
    fun a_withdrawal_that_arrives_first_keeps_the_alert_hidden() {
        log.onDelivered(withdrawal(1))
        log.onDelivered(public(1, "First", at = 10))
        assertTrue(log.alerts.value.isEmpty())
    }

    @Test
    fun forged_or_foreign_withdrawals_change_nothing() {
        log.onDelivered(public(1, "First", at = 10))
        log.onDelivered(withdrawal(1, signature = byteArrayOf(9)))
        log.onDelivered(withdrawal(1, eventId = EventId(7)))
        assertEquals(listOf("First"), log.alerts.value.map { it.text })
    }

    @Test
    fun withdrawal_signing_bytes_cover_event_and_alert_and_differ_from_alerts() {
        val base = publicAlertWithdrawalSigningBytes(EventId(1), MessageId(2))
        assertTrue(!publicAlertWithdrawalSigningBytes(EventId(9), MessageId(2)).contentEquals(base))
        assertTrue(!publicAlertWithdrawalSigningBytes(EventId(1), MessageId(9)).contentEquals(base))
        assertTrue(!publicAlertSigningBytes(EventId(1), MessageId(2), 0, "").contentEquals(base))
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
