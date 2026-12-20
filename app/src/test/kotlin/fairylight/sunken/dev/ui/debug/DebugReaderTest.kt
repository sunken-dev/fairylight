package fairylight.sunken.dev.ui.debug

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.EventId
import fairylight.core.event.CodeFormat
import fairylight.core.event.EventInfo
import fairylight.sunken.dev.FairylightApp
import fairylight.sunken.dev.crypto.EventKeys
import fairylight.sunken.dev.virtualTimeContainer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.util.ReflectionHelpers
import kotlin.coroutines.CoroutineContext

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class DebugReaderTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<FairylightApp>()
    private val dispatcher = StandardTestDispatcher()
    private val wall = 1_000_000_000_000L
    private val event = EventInfo(EventId(5), "Party", wall - 1_000, wall + 3_600_000L, 1, listOf("Bar"))
    private val teamCode = EventKeys.newEvent(event)

    private fun withReader(block: suspend kotlinx.coroutines.test.TestScope.(fairylight.sunken.dev.AppContainer, DebugReader) -> Unit) = runTest(dispatcher) {
        val job = Job()
        try {
            val container = virtualTimeContainer(app, dispatcher, job, tmp.root, wallStart = wall)
            runCurrent()
            block(container, DebugReader(app, container, dispatcher))
        } finally {
            job.cancel()
        }
    }

    @Test
    fun the_permissions_include_nearby_wifi_devices_where_wifi_aware_exists() {
        val imageSdk = Build.VERSION.SDK_INT
        try {
            ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", Build.VERSION_CODES.TIRAMISU)
            shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_WIFI_AWARE, true)
            shadowOf(app).grantPermissions(Manifest.permission.BLUETOOTH_SCAN)
            withReader { _, reader ->
                val permissions = reader.read().setup.permissions

                assertEquals(false, permissions[Manifest.permission.NEARBY_WIFI_DEVICES])
                assertEquals(true, permissions[Manifest.permission.BLUETOOTH_SCAN])
            }
        } finally {
            ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", imageSdk)
        }
    }

    @Test
    fun it_reads_on_its_own_dispatcher_not_on_the_callers() = runTest(dispatcher) {
        val job = Job()
        try {
            val container = virtualTimeContainer(app, dispatcher, job, tmp.root, wallStart = wall)
            runCurrent()
            var dispatched = 0
            val reading = object : CoroutineDispatcher() {
                override fun dispatch(context: CoroutineContext, block: Runnable) {
                    dispatched++
                    dispatcher.dispatch(context, block)
                }
            }

            DebugReader(app, container, reading).read()

            assertTrue(dispatched > 0)
        } finally {
            job.cancel()
        }
    }

    @Test
    fun only_a_team_phone_reads_team_state() = withReader { container, reader ->
        container.events.applyScanned(CodeFormat.encodeEntrance(EventKeys.entranceFor(teamCode)), deviceSecure = false)
        runCurrent()
        assertNull(reader.read().team)

        container.events.applyScanned(CodeFormat.encodeTeam(teamCode), deviceSecure = true)
        runCurrent()
        val facts = reader.read()
        assertNotNull(facts.team)
        assertEquals(wall + dispatcher.scheduler.currentTime, facts.wallNow)
    }
}
