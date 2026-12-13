package fairylight.sunken.dev

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.Envelope
import fairylight.core.GuestAlert
import fairylight.core.EventId
import fairylight.core.GuestPhase
import fairylight.core.event.CodeFormat
import fairylight.core.event.EventInfo
import fairylight.sunken.dev.crypto.EventKeys
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppContainerTest {
    private val container = ApplicationProvider.getApplicationContext<FairylightApp>().container

    @Test
    fun scanning_entrance_code_lets_the_real_tracker_verify_replies() = runBlocking {
        val now = System.currentTimeMillis()
        val team = EventKeys.newEvent(EventInfo(EventId(3), "Party", now - 1_000, now + 3_600_000, 1, listOf("Bar")))
        container.events.applyScanned(CodeFormat.encodeEntrance(EventKeys.entranceFor(team)), deviceSecure = false)
        withTimeout(5_000) { container.realTracker.state.first { it.hasEventCode } }
        assertEquals(EventId(3), container.currentEventId.value)
        container.events.leave()
        withTimeout(5_000) { container.realTracker.state.first { !it.hasEventCode } }
        Unit
    }

    @Test
    fun open_alert_is_restored_before_the_first_wipe_check() {
        val context = ApplicationProvider.getApplicationContext<FairylightApp>()
        fairylight.sunken.dev.guest.OpenAlertStore(java.io.File(context.filesDir, "open-alert"))
            .save(fairylight.sunken.dev.guest.OpenAlert(fairylight.core.MessageId(42), GuestPhase.SENT, sentAt = 1, receivedAt = null, boot = 0, eventId = null))
        val fresh = AppContainer(context, storageAead = null)
        assertEquals(GuestPhase.SENT, fresh.realTracker.state.value.phase)
        assertEquals(fairylight.core.MessageId(42), fresh.realTracker.state.value.alertId)
    }

    @Test
    fun leaving_the_event_clears_the_open_alert() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<FairylightApp>()
        val now = System.currentTimeMillis()
        val team = EventKeys.newEvent(EventInfo(EventId(4), "Party", now - 1_000, now + 3_600_000, 1, listOf("Bar")))
        container.events.applyScanned(CodeFormat.encodeEntrance(EventKeys.entranceFor(team)), deviceSecure = false)
        container.realTracker.onSent(fairylight.core.Envelope(fairylight.core.MessageId(77), EventId(4), fairylight.core.PeerId(1), 0, 0, fairylight.core.GuestAlert(null)))
        withTimeout(5_000) { while (!java.io.File(context.filesDir, "open-alert").exists()) kotlinx.coroutines.delay(10) }
        container.events.leave()
        withTimeout(5_000) { container.realTracker.state.first { it.phase == GuestPhase.IDLE } }
        withTimeout(5_000) { while (java.io.File(context.filesDir, "open-alert").exists()) kotlinx.coroutines.delay(10) }
        Unit
    }

    @Test
    fun practice_never_reaches_the_real_node() = runBlocking {
        val heard = mutableListOf<Envelope>()
        val listening = container.appScope.launch(start = CoroutineStart.UNDISPATCHED) {
            container.realNode.delivered.collect { heard += it }
        }
        container.newPracticeSession().use { session ->
            session.tracker.onSent(session.guestNode.send(GuestAlert(zone = null), eventId = null))
            withTimeout(5_000) { session.tracker.state.first { it.phase == GuestPhase.RECEIVED } }
        }
        listening.cancel()

        assertTrue(heard.isEmpty())
        assertTrue(container.realNode.peers.value.isEmpty())
        assertEquals(GuestPhase.IDLE, container.realTracker.state.value.phase)
    }
}
