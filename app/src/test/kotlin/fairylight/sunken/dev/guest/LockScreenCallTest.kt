package fairylight.sunken.dev.guest

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.EventId
import fairylight.core.GuestPhase
import fairylight.core.event.CodeFormat
import fairylight.core.event.EventInfo
import fairylight.sunken.dev.AppContainer
import fairylight.sunken.dev.FairylightApp
import fairylight.sunken.dev.crypto.EventKeys
import fairylight.sunken.dev.service.MeshService
import fairylight.sunken.dev.virtualTimeContainer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/** A call from the lock screen, also after the guest switched the mesh off. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class LockScreenCallTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<FairylightApp>()
    private val dispatcher = StandardTestDispatcher()
    private val wall = 1_000_000_000_000L
    private val event = EventInfo(EventId(6), "Party", wall - 1_000, wall + 3_600_000L, 1, listOf("Bar"))

    private fun withGuest(block: suspend TestScope.(AppContainer) -> Unit) = runTest(dispatcher) {
        val job = Job()
        try {
            val container = virtualTimeContainer(app, dispatcher, job, tmp.root, wallStart = wall)
            container.events.applyScanned(CodeFormat.encodeEntrance(EventKeys.entranceFor(EventKeys.newEvent(event))), deviceSecure = false)
            container.settings.switchOffUntil(event.expiresAtMillis)
            runCurrent()
            block(container)
        } finally {
            job.cancel()
        }
    }

    @Test
    fun a_call_undoes_the_switch_off() = withGuest { container ->
        callFromLockScreen(container, startMesh = {}, onSent = {})

        assertNull(container.settings.service.first().switchedOffUntil)
    }

    @Test
    fun a_call_starts_the_mesh_service() = withGuest { container ->
        callFromLockScreen(container, startMesh = { MeshService.start(app) }, onSent = {})

        assertEquals(MeshService::class.java.name, shadowOf(app).nextStartedService.component?.className)
    }

    @Test
    fun a_call_goes_out_even_when_the_mesh_cannot_be_started() = withGuest { container ->
        callFromLockScreen(container, startMesh = { throw IllegalStateException("not allowed from the background") }, onSent = {})

        assertEquals(GuestPhase.SENT, container.realTracker.state.value.phase)
    }

    @Test
    fun without_a_running_radio_the_call_is_not_felt_as_sent() = withGuest { container ->
        var felt = false

        callFromLockScreen(container, startMesh = {}, onSent = { felt = true })

        assertFalse(felt)
        assertEquals(GuestPhase.SENT, container.realTracker.state.value.phase)
    }

    @Test
    fun a_call_with_the_radio_running_is_felt_as_sent() = withGuest { container ->
        shadowOf(app.getSystemService(BluetoothManager::class.java).adapter).setState(BluetoothAdapter.STATE_ON)
        var felt = false

        callFromLockScreen(container, startMesh = { container.radio.start() }, onSent = { felt = true })

        assertTrue(felt)
    }
}
