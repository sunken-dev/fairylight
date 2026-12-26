package fairylight.sunken.dev.guest

import fairylight.core.AlertReply
import fairylight.core.GuestAlertTracker
import fairylight.core.GuestPhase
import fairylight.core.MessageId
import fairylight.core.MonotonicClock
import fairylight.core.PeerId
import fairylight.core.ReplyKind
import fairylight.core.Envelope
import fairylight.core.GuestAlert
import fairylight.sunken.dev.haptics.ReplyHaptics
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReplyFeedbackTest {
    private class Recorder : ReplyHaptics {
        val events = mutableListOf<String>()
        override fun received() {
            events += "vibrate-received"
        }
        override fun coming() {
            events += "vibrate-coming"
        }
        override fun resolved() {
            events += "vibrate-resolved"
        }
    }

    private val tracker = GuestAlertTracker(MonotonicClock { 0 }) { _, _ -> true }
    private val alert = Envelope(MessageId(1), null, PeerId(1), 0, 0, GuestAlert(null))

    private fun reply(kind: ReplyKind) = Envelope(MessageId(kind.ordinal + 10L), null, PeerId(2), 0, 0, AlertReply(MessageId(1), kind, byteArrayOf(1)))

    @Test
    fun one_vibration_and_notification_per_transition() = runTest {
        val haptics = Recorder()
        ReplyFeedback(tracker, haptics, notify = { haptics.events += "notify-$it" }).start(backgroundScope)
        runCurrent()
        tracker.onSent(alert)
        runCurrent()
        tracker.onReceived(reply(ReplyKind.RECEIVED))
        runCurrent()
        tracker.onReceived(reply(ReplyKind.RECEIVED))
        runCurrent()
        tracker.onReceived(reply(ReplyKind.COMING))
        runCurrent()
        tracker.onReceived(reply(ReplyKind.RESOLVED))
        runCurrent()
        assertEquals(listOf("vibrate-received", "notify-RECEIVED", "vibrate-coming", "notify-COMING", "vibrate-resolved", "notify-RESOLVED"), haptics.events)
    }

    @Test
    fun restored_state_gives_no_feedback() = runTest {
        tracker.restore(MessageId(1), GuestPhase.RECEIVED, sentAtMillis = 0, receivedAtMillis = 0)
        val haptics = Recorder()
        ReplyFeedback(tracker, haptics, notify = { haptics.events += "notify-$it" }).start(backgroundScope)
        runCurrent()
        assertEquals(emptyList<String>(), haptics.events)
    }
}
