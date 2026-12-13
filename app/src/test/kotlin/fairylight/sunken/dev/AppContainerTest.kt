package fairylight.sunken.dev

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.Envelope
import fairylight.core.GuestAlert
import fairylight.core.GuestPhase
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
