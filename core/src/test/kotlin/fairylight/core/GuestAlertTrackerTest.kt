package fairylight.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GuestAlertTrackerTest {
    private val clock = FakeClock()
    private val validSignature = byteArrayOf(7)
    private val verifier = ReplyVerifier { reply, _ -> reply.signature.contentEquals(validSignature) }
    private val tracker = GuestAlertTracker(clock, verifier)

    private fun sentAlert(): Envelope = alert().also(tracker::onSent)

    private fun phase() = tracker.state.value.phase

    @Test
    fun a_restored_coming_call_gets_a_fresh_time_and_a_new_call_clears_it() {
        val clock = FakeClock(500)
        val tracker = GuestAlertTracker(clock) { _, _ -> true }
        tracker.restore(MessageId(1), GuestPhase.COMING, sentAtMillis = 100, receivedAtMillis = 200)
        kotlin.test.assertEquals(500L, tracker.state.value.comingAtMillis)
        tracker.onSent(alert())
        kotlin.test.assertEquals(null, tracker.state.value.comingAtMillis)
    }

    @Test
    fun coming_time_is_recorded() {
        val clock = FakeClock(100)
        val tracker = GuestAlertTracker(clock) { _, _ -> true }
        val sent = alert()
        tracker.onSent(sent)
        clock.advance(50)
        tracker.onReceived(reply(sent.id, ReplyKind.COMING))
        kotlin.test.assertEquals(150L, tracker.state.value.comingAtMillis)
    }

    @Test
    fun starts_idle() {
        assertEquals(GuestPhase.IDLE, phase())
        assertNull(tracker.state.value.alertId)
    }

    @Test
    fun sent_then_valid_received_then_coming() {
        val a = sentAlert()
        assertEquals(GuestPhase.SENT, phase())
        tracker.onReceived(reply(a.id, ReplyKind.RECEIVED, validSignature))
        assertEquals(GuestPhase.RECEIVED, phase())
        tracker.onReceived(reply(a.id, ReplyKind.COMING, validSignature))
        assertEquals(GuestPhase.COMING, phase())
    }

    @Test
    fun reply_for_other_alert_is_ignored() {
        sentAlert()
        tracker.onReceived(reply(MessageId(-1), ReplyKind.RECEIVED, validSignature))
        assertEquals(GuestPhase.SENT, phase())
    }

    @Test
    fun reply_failing_verification_is_ignored() {
        val a = sentAlert()
        tracker.onReceived(reply(a.id, ReplyKind.COMING, byteArrayOf(0)))
        assertEquals(GuestPhase.SENT, phase())
    }

    @Test
    fun coming_without_received_goes_straight_to_coming() {
        val a = sentAlert()
        tracker.onReceived(reply(a.id, ReplyKind.COMING, validSignature))
        assertEquals(GuestPhase.COMING, phase())
    }

    @Test
    fun late_received_does_not_undo_coming() {
        val a = sentAlert()
        tracker.onReceived(reply(a.id, ReplyKind.COMING, validSignature))
        tracker.onReceived(reply(a.id, ReplyKind.RECEIVED, validSignature))
        assertEquals(GuestPhase.COMING, phase())
    }

    @Test
    fun reply_without_open_alert_is_ignored() {
        tracker.onReceived(reply(MessageId(1), ReplyKind.RECEIVED, validSignature))
        assertEquals(GuestPhase.IDLE, phase())
    }

    @Test
    fun without_verifier_stays_sent_and_reports_no_event_code() {
        val noCode = GuestAlertTracker(clock, verifier = null)
        val a = alert().also(noCode::onSent)
        noCode.onReceived(reply(a.id, ReplyKind.COMING, validSignature))
        assertEquals(GuestPhase.SENT, noCode.state.value.phase)
        assertFalse(noCode.state.value.hasEventCode)
        assertTrue(tracker.state.value.hasEventCode)
    }

    @Test
    fun fallback_after_two_minutes_without_received() {
        sentAlert()
        clock.advance(119_999)
        tracker.tick()
        assertFalse(tracker.state.value.showFallback)
        clock.advance(1)
        tracker.tick()
        assertTrue(tracker.state.value.showFallback)
    }

    @Test
    fun fallback_five_minutes_after_received_without_coming() {
        val a = sentAlert()
        clock.advance(130_000)
        tracker.tick()
        tracker.onReceived(reply(a.id, ReplyKind.RECEIVED, validSignature))
        assertFalse(tracker.state.value.showFallback, "a late receipt restarts the wait")
        clock.advance(299_999)
        tracker.tick()
        assertFalse(tracker.state.value.showFallback)
        clock.advance(1)
        tracker.tick()
        assertTrue(tracker.state.value.showFallback)
    }

    @Test
    fun fallback_cleared_by_coming() {
        val a = sentAlert()
        clock.advance(120_000)
        tracker.tick()
        tracker.onReceived(reply(a.id, ReplyKind.COMING, validSignature))
        tracker.tick()
        assertFalse(tracker.state.value.showFallback)
    }

    @Test
    fun no_peers_flag_follows_peer_count() {
        tracker.onPeersChanged(0)
        assertTrue(tracker.state.value.noPeersNearby)
        tracker.onPeersChanged(2)
        assertFalse(tracker.state.value.noPeersNearby)
    }

    @Test
    fun restore_resumes_phase_and_timers() {
        clock.now = 1_000_000
        tracker.restore(MessageId(5), GuestPhase.RECEIVED, sentAtMillis = 700_000, receivedAtMillis = 800_000)
        assertEquals(GuestPhase.RECEIVED, phase())
        assertEquals(MessageId(5), tracker.state.value.alertId)
        tracker.tick()
        assertFalse(tracker.state.value.showFallback)
        clock.now = 1_100_000
        tracker.tick()
        assertTrue(tracker.state.value.showFallback)
        tracker.onReceived(reply(MessageId(5), ReplyKind.COMING, validSignature))
        assertEquals(GuestPhase.COMING, phase())
    }

    @Test
    fun restore_received_without_receipt_time_uses_send_time() {
        clock.now = 400_000
        tracker.restore(MessageId(5), GuestPhase.RECEIVED, sentAtMillis = 100_000, receivedAtMillis = null)
        assertTrue(tracker.state.value.showFallback)
    }

    @Test
    fun restore_after_reboot_shows_fallback() {
        clock.now = 5_000
        tracker.restore(MessageId(5), GuestPhase.SENT, sentAtMillis = 9_000_000, receivedAtMillis = null)
        assertTrue(tracker.state.value.showFallback, "monotonic clock went backwards: the wait is unknown, so be safe")
    }

    @Test
    fun new_alert_ignores_replies_to_the_previous_one() {
        val first = sentAlert()
        sentAlert()
        tracker.onReceived(reply(first.id, ReplyKind.COMING, validSignature))
        assertEquals(GuestPhase.SENT, phase())
    }

    @Test
    fun scanning_code_while_alert_open_lets_later_replies_advance() {
        val noCode = GuestAlertTracker(clock, verifier = null)
        val a = alert().also(noCode::onSent)
        noCode.onReceived(reply(a.id, ReplyKind.RECEIVED, validSignature))
        assertEquals(GuestPhase.SENT, noCode.state.value.phase)
        noCode.useVerifier(verifier)
        assertTrue(noCode.state.value.hasEventCode)
        noCode.onReceived(reply(a.id, ReplyKind.COMING, validSignature))
        assertEquals(GuestPhase.COMING, noCode.state.value.phase)
    }

    @Test
    fun removing_verifier_reports_no_event_code() {
        tracker.useVerifier(null)
        assertFalse(tracker.state.value.hasEventCode)
        val a = sentAlert()
        tracker.onReceived(reply(a.id, ReplyKind.COMING, validSignature))
        assertEquals(GuestPhase.SENT, phase())
    }

    @Test
    fun reset_returns_to_idle_and_ignores_later_replies() {
        val a = sentAlert()
        tracker.reset()
        assertEquals(GuestPhase.IDLE, phase())
        assertNull(tracker.state.value.alertId)
        tracker.onReceived(reply(a.id, ReplyKind.COMING, validSignature))
        assertEquals(GuestPhase.IDLE, phase())
    }

    @Test
    fun state_exposes_timestamps_for_saving() {
        clock.now = 10
        val a = sentAlert()
        clock.now = 20
        tracker.onReceived(reply(a.id, ReplyKind.RECEIVED, validSignature))
        assertEquals(10, tracker.state.value.sentAtMillis)
        assertEquals(20, tracker.state.value.receivedAtMillis)
    }

    @Test
    fun cancelling_returns_to_idle_and_keeps_a_note() {
        val secret = CancelProof.newSecret(kotlin.random.Random(1))
        val sent = envelope(GuestAlert(zone = null), id = CancelProof.alertIdFor(secret))
        tracker.onSent(sent, secret)
        clock.advance(30)
        val cancel = tracker.cancel().single()
        assertEquals(sent.id, cancel.alertId)
        assertTrue(CancelProof.proves(cancel.alertId, cancel.secret))
        assertEquals(GuestPhase.IDLE, phase())
        assertEquals(clock.nowMillis(), tracker.state.value.cancelledAtMillis)
        tracker.onReceived(reply(sent.id, ReplyKind.COMING, validSignature))
        assertEquals(GuestPhase.IDLE, phase(), "a late reply does not reopen it")
        tracker.onSent(alert())
        assertNull(tracker.state.value.cancelledAtMillis)
    }

    @Test
    fun nothing_to_cancel_without_an_open_call_or_its_secret() {
        assertTrue(tracker.cancel().isEmpty())
        sentAlert()
        assertFalse(tracker.state.value.canCancel)
        assertTrue(tracker.cancel().isEmpty())
        assertEquals(GuestPhase.SENT, phase())
    }

    private fun provenCall(seed: Int): Pair<Envelope, ByteArray> {
        val secret = CancelProof.newSecret(kotlin.random.Random(seed))
        return envelope(GuestAlert(zone = null), id = CancelProof.alertIdFor(secret)) to secret
    }

    @Test
    fun calling_again_and_then_cancelling_takes_back_every_call() {
        val (first, s1) = provenCall(1)
        val (second, s2) = provenCall(2)
        tracker.onSent(first, s1)
        clock.advance(GuestAlertTracker.RECEIVE_TIMEOUT_MILLIS)
        tracker.onSent(second, s2)
        assertTrue(tracker.state.value.canCancel)
        assertEquals(setOf(first.id, second.id), tracker.cancel().map { it.alertId }.toSet())
        assertEquals(setOf(first.id, second.id), tracker.state.value.sentCancels.map { it.alertId }.toSet())
    }

    @Test
    fun the_taken_back_note_goes_after_ten_seconds() {
        val (call, secret) = provenCall(3)
        tracker.onSent(call, secret)
        tracker.cancel()
        clock.advance(GuestAlertTracker.TAKEN_BACK_NOTE_MILLIS - 1)
        tracker.tick()
        assertTrue(tracker.state.value.cancelledAtMillis != null)
        clock.advance(1)
        tracker.tick()
        assertNull(tracker.state.value.cancelledAtMillis)
    }

    @Test
    fun a_signed_resolved_reply_ends_the_alert_from_any_open_phase() {
        for (before in listOf(emptyList(), listOf(ReplyKind.RECEIVED), listOf(ReplyKind.RECEIVED, ReplyKind.COMING))) {
            val tracker = GuestAlertTracker(clock, verifier)
            val a = alert().also { tracker.onSent(it, CancelProof.newSecret(kotlin.random.Random(1))) }
            before.forEach { tracker.onReceived(reply(a.id, it, validSignature)) }

            tracker.onReceived(reply(a.id, ReplyKind.RESOLVED, validSignature))

            assertEquals(GuestPhase.RESOLVED, tracker.state.value.phase)
            assertFalse(tracker.state.value.canCancel, "there is nothing left to take back")
        }
    }

    @Test
    fun a_resolved_reply_for_another_alert_or_without_a_valid_signature_changes_nothing() {
        val a = sentAlert()

        tracker.onReceived(reply(MessageId(999), ReplyKind.RESOLVED, validSignature))
        tracker.onReceived(reply(a.id, ReplyKind.RESOLVED, byteArrayOf(0)))

        assertEquals(GuestPhase.SENT, phase())
    }

    @Test
    fun a_reply_that_comes_after_resolved_does_not_open_the_alert_again() {
        val a = sentAlert()
        tracker.onReceived(reply(a.id, ReplyKind.RESOLVED, validSignature))

        tracker.onReceived(reply(a.id, ReplyKind.RECEIVED, validSignature))
        tracker.onReceived(reply(a.id, ReplyKind.COMING, validSignature))

        assertEquals(GuestPhase.RESOLVED, phase())
    }

    @Test
    fun a_resolved_alert_never_asks_to_go_to_the_help_point() {
        val a = sentAlert()
        clock.advance(GuestAlertTracker.RECEIVE_TIMEOUT_MILLIS)
        tracker.tick()
        tracker.onReceived(reply(a.id, ReplyKind.RESOLVED, validSignature))
        assertFalse(tracker.state.value.showFallback)

        clock.advance(GuestAlertTracker.COMING_TIMEOUT_MILLIS)
        tracker.tick()

        assertFalse(tracker.state.value.showFallback)
    }

    @Test
    fun the_resolved_note_goes_when_the_guest_has_read_it_and_an_open_alert_stays() {
        val a = sentAlert()
        tracker.dismissResolved()
        assertEquals(GuestPhase.SENT, phase())
        tracker.onReceived(reply(a.id, ReplyKind.RESOLVED, validSignature))

        tracker.dismissResolved()

        assertEquals(GuestPhase.IDLE, phase())
        assertNull(tracker.state.value.alertId)
    }

    @Test
    fun a_new_alert_after_a_resolved_one_starts_over_and_only_it_can_be_taken_back() {
        val first = alert().also { tracker.onSent(it, CancelProof.newSecret(kotlin.random.Random(1))) }
        tracker.onReceived(reply(first.id, ReplyKind.RESOLVED, validSignature))

        val second = alert().also { tracker.onSent(it, CancelProof.newSecret(kotlin.random.Random(2))) }

        assertEquals(GuestPhase.SENT, phase())
        assertEquals(listOf(second.id), tracker.state.value.calls.map { it.id })
    }
}
