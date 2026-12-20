package fairylight.sunken.dev.service

import android.app.Notification
import android.app.NotificationManager
import android.content.pm.PackageManager
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.EventId
import fairylight.core.event.CodeFormat
import fairylight.core.event.EventInfo
import fairylight.sunken.dev.AppContainer
import fairylight.sunken.dev.FairylightApp
import fairylight.sunken.dev.R
import fairylight.sunken.dev.crypto.EventKeys
import fairylight.sunken.dev.virtualTimeContainer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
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
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.util.ReflectionHelpers

/** The background mesh service on the app's container, on virtual time. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class MeshServiceTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<FairylightApp>()
    private val dispatcher = StandardTestDispatcher()
    private val wall = 1_000_000_000_000L
    private val hour = 3_600_000L
    private val event = EventInfo(EventId(5), "Party", wall - 1_000, wall + hour, 1, listOf("Bar"))
    private val teamCode = EventKeys.newEvent(event)
    private val switchOff = app.getString(R.string.service_switch_off)

    private fun withService(block: suspend TestScope.(AppContainer, ServiceController<MeshService>) -> Unit) = runTest(dispatcher) {
        val job = Job()
        try {
            val container = virtualTimeContainer(app, dispatcher, job, tmp.root, wallStart = wall)
            app.container = container
            runCurrent()
            block(container, Robolectric.buildService(MeshService::class.java))
        } finally {
            job.cancel()
        }
    }

    private suspend fun AppContainer.joinAsGuest() {
        events.applyScanned(CodeFormat.encodeEntrance(EventKeys.entranceFor(teamCode)), deviceSecure = false)
    }

    private suspend fun AppContainer.joinAsTeam() {
        events.applyScanned(CodeFormat.encodeTeam(teamCode), deviceSecure = true)
    }

    private fun ServiceController<MeshService>.notification(): Notification =
        shadowOf(app.getSystemService(NotificationManager::class.java)).getNotification(NOTIFICATION_ID)

    private fun Notification.actionTitles(): List<String> = actions.orEmpty().map { it.title.toString() }

    private fun ServiceController<MeshService>.stopped(): Boolean = shadowOf(get()).isStoppedBySelf

    @Test
    fun a_guest_can_switch_the_mesh_off_from_the_notification() = withService { container, service ->
        container.joinAsGuest()

        service.create().startCommand(0, 1)
        runCurrent()

        assertEquals(listOf(switchOff), service.notification().actionTitles())
    }

    @Test
    fun a_team_phone_cannot_switch_the_mesh_off() = withService { container, service ->
        container.joinAsTeam()

        service.create().startCommand(0, 1)
        runCurrent()

        assertEquals(emptyList<String>(), service.notification().actionTitles())
    }

    @Test
    fun a_guest_who_joins_the_team_loses_the_switch_off_action() = withService { container, service ->
        container.joinAsGuest()
        service.create().startCommand(0, 1)
        runCurrent()

        container.joinAsTeam()
        runCurrent()

        assertEquals(emptyList<String>(), service.notification().actionTitles())
    }

    @Test
    fun switching_off_keeps_the_mesh_off_until_the_event_ends() = withService { container, service ->
        container.joinAsGuest()
        service.create().startCommand(0, 1)
        runCurrent()
        val tap = shadowOf(service.notification().actions.single().actionIntent).savedIntent

        service.withIntent(tap).startCommand(0, 2)
        runCurrent()

        assertEquals(event.expiresAtMillis, container.settings.service.first().switchedOffUntil)
        assertTrue(service.stopped())
    }

    @Test
    fun the_container_knows_while_the_service_runs() = withService { container, service ->
        container.joinAsGuest()
        assertFalse(container.serviceRunning.value)

        service.create().startCommand(0, 1)
        assertTrue(container.serviceRunning.value)

        service.destroy()
        assertFalse(container.serviceRunning.value)
    }

    @Test
    fun leaving_the_event_stops_the_mesh() = withService { container, service ->
        container.joinAsGuest()
        service.create().startCommand(0, 1)
        runCurrent()

        container.leaveEvent()
        runCurrent()

        assertTrue(service.stopped())
    }

    @Test
    fun a_leaving_team_phone_keeps_the_mesh_on_until_its_goodbye_went_out() = withService { container, service ->
        container.joinAsTeam()
        service.create().startCommand(0, 1)
        runCurrent()

        container.leaveEvent()
        advanceTimeBy(Farewell.GRACE_MILLIS - 1)
        runCurrent()
        val stoppedDuringGoodbye = service.stopped()
        advanceTimeBy(2)
        runCurrent()

        assertFalse(stoppedDuringGoodbye)
        assertTrue(service.stopped())
    }

    @Test
    fun the_mesh_stops_once_the_event_is_over() = withService { container, service ->
        container.joinAsGuest()
        service.create().startCommand(0, 1)
        runCurrent()

        advanceTimeBy(hour + CHECK_MILLIS)
        runCurrent()

        assertTrue(service.stopped())
        assertNull(container.currentEvent.value)
    }

    /** Runs [test] as on a phone with Android 13 and Wi-Fi Aware, where the Wi-Fi runner has work to do. */
    private fun onWifiAwarePhone(test: () -> Unit) {
        val imageSdk = Build.VERSION.SDK_INT
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", Build.VERSION_CODES.TIRAMISU)
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_WIFI_AWARE, true)
        try {
            test()
        } finally {
            ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", imageSdk)
        }
    }

    @Test
    fun the_wifi_runner_starts_with_the_mesh_and_stops_when_it_ends() = onWifiAwarePhone {
        withService { container, service ->
            container.joinAsGuest()
            val beforeStart = container.wifiRunner.state.value

            service.create().startCommand(0, 1)
            runCurrent()
            val whileRunning = container.wifiRunner.state.value
            service.destroy()
            runCurrent()

            assertEquals("off", beforeStart)
            assertEquals("no permission", whileRunning)
            assertEquals("off", container.wifiRunner.state.value)
        }
    }

    @Test
    fun the_mesh_keeps_running_while_the_event_lasts() = withService { container, service ->
        container.joinAsGuest()
        service.create().startCommand(0, 1)
        runCurrent()

        advanceTimeBy(hour - CHECK_MILLIS)
        runCurrent()

        assertFalse(service.stopped())
    }

    private companion object {
        const val NOTIFICATION_ID = 1
        const val CHECK_MILLIS = 60_000L
    }
}
