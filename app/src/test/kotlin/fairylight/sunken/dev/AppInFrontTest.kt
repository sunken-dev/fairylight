package fairylight.sunken.dev

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.EventId
import fairylight.core.event.CodeFormat
import fairylight.core.event.EventInfo
import fairylight.sunken.dev.crypto.EventKeys
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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

/** What happens each time the app comes to the front. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class AppInFrontTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<FairylightApp>()
    private val dispatcher = StandardTestDispatcher()
    private val wall = 1_000_000_000_000L
    private val hour = 3_600_000L
    private val boot = 3
    private val entrance = CodeFormat.encodeEntrance(EventKeys.entranceFor(EventKeys.newEvent(EventInfo(EventId(8), "Party", wall - 1_000, wall + hour, 1, listOf("Bar")))))

    private fun withContainer(block: suspend TestScope.(AppContainer) -> Unit) = runTest(dispatcher) {
        val job = Job()
        try {
            block(virtualTimeContainer(app, dispatcher, job, tmp.root, wallStart = wall))
        } finally {
            job.cancel()
        }
    }

    private fun TestScope.comeToTheFront(container: AppContainer, granted: Boolean = true, started: MutableList<Unit> = mutableListOf()) {
        backgroundScope.launch { followAppInFront(container, boot, permissionsGranted = { granted }, startMesh = { started += Unit }) }
        runCurrent()
    }

    @Test
    fun a_long_heartbeat_gap_shows_the_makers_battery_step_again() = withContainer { container ->
        container.settings.setVendorStepConfirmed(true)
        container.settings.heartbeat(wall - 2 * hour, boot, expected = true)

        comeToTheFront(container)

        assertFalse(container.settings.vendorStepConfirmed.first())
    }

    @Test
    fun without_a_heartbeat_gap_the_makers_battery_step_stays_done() = withContainer { container ->
        container.settings.setVendorStepConfirmed(true)
        container.settings.heartbeat(wall - 60_000L, boot, expected = true)

        comeToTheFront(container)

        assertTrue(container.settings.vendorStepConfirmed.first())
    }

    @Test
    fun coming_to_the_front_undoes_the_switch_off() = withContainer { container ->
        container.settings.switchOffUntil(wall + hour)

        comeToTheFront(container)

        assertNull(container.settings.service.first().switchedOffUntil)
    }

    @Test
    fun without_an_event_the_mesh_does_not_start() = withContainer { container ->
        val started = mutableListOf<Unit>()

        comeToTheFront(container, started = started)

        assertEquals(0, started.size)
    }

    @Test
    fun joining_an_event_with_the_app_in_front_starts_the_mesh() = withContainer { container ->
        val started = mutableListOf<Unit>()
        comeToTheFront(container, started = started)

        container.events.applyScanned(entrance, deviceSecure = false)
        runCurrent()

        assertEquals(1, started.size)
    }

    @Test
    fun without_the_bluetooth_permissions_the_mesh_does_not_start() = withContainer { container ->
        val started = mutableListOf<Unit>()
        container.events.applyScanned(entrance, deviceSecure = false)

        comeToTheFront(container, granted = false, started = started)

        assertEquals(0, started.size)
    }
}
