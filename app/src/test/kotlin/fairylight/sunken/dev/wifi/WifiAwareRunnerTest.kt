package fairylight.sunken.dev.wifi

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.net.wifi.aware.WifiAwareManager
import android.os.Build
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.MeshNode
import fairylight.core.MeshStore
import fairylight.core.MonotonicClock
import fairylight.core.PeerId
import fairylight.core.aware.AwareEvent
import fairylight.core.aware.AwareLink
import fairylight.core.aware.AwarePort
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.util.ReflectionHelpers

/**
 * The runner reads Build.VERSION.SDK_INT, so each test sets the version it means on the default
 * Robolectric image. The link runs over a port that hears nobody; whether it runs shows in its stats.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class WifiAwareRunnerTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val imageSdk = Build.VERSION.SDK_INT

    @After
    fun restoreSdk() = runningOn(imageSdk)

    private fun runningOn(sdk: Int) = ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", sdk)

    private fun withWifiAware(present: Boolean = true) =
        shadowOf(context.packageManager).setSystemFeature(PackageManager.FEATURE_WIFI_AWARE, present)

    private fun withNearbyWifiPermission() = shadowOf(context).grantPermissions(Manifest.permission.NEARBY_WIFI_DEVICES)

    private fun awareStateChanged() {
        context.sendBroadcast(Intent(WifiAwareManager.ACTION_WIFI_AWARE_STATE_CHANGED))
        shadowOf(Looper.getMainLooper()).idle()
    }

    /** Hears nobody; counts how often the link stopped its sessions. */
    private class SilentPort : AwarePort<AwareRef> {
        var stops = 0
        override val maxMessageBytes = 255
        override val events: Flow<AwareEvent<AwareRef>> = MutableSharedFlow()

        override suspend fun publish(serviceInfo: ByteArray, eventTag: Short) = Unit

        override suspend fun send(to: AwareRef, message: ByteArray) = false

        override suspend fun stop() {
            stops++
        }
    }

    private class Phone(val runner: WifiAwareRunner<AwareRef>, val link: AwareLink<AwareRef>, val port: SilentPort, val setting: MutableStateFlow<Boolean>) {
        val linkRunning: Boolean get() = link.stats.value.running
        val state: String get() = runner.state.value
    }

    private fun TestScope.phone(available: () -> Boolean = { true }): Phone {
        val clock = MonotonicClock { testScheduler.currentTime }
        val port = SilentPort()
        val link = AwareLink(clock, backgroundScope, port, ownEvent = { null }, ownAlertOpen = { false })
        MeshNode(PeerId(1), link, MeshStore(clock), backgroundScope).also(link::attach)
        val setting = MutableStateFlow(true)
        val runner = WifiAwareRunner(context, link, setting, backgroundScope, log = {}, available = available)
        return Phone(runner, link, port, setting)
    }

    @Test
    fun wifi_aware_needs_android_13_hardware_permission_and_the_setting() {
        for (sdk in listOf(Build.VERSION_CODES.S_V2, Build.VERSION_CODES.TIRAMISU, Build.VERSION_CODES.UPSIDE_DOWN_CAKE)) {
            for (hasFeature in listOf(false, true)) {
                for (permissionGranted in listOf(false, true)) {
                    for (settingOn in listOf(false, true)) {
                        val expected = sdk >= Build.VERSION_CODES.TIRAMISU && hasFeature && permissionGranted && settingOn
                        assertEquals(
                            "sdk $sdk, feature $hasFeature, permission $permissionGranted, setting $settingOn",
                            expected,
                            wifiAwareUsable(sdk, hasFeature, permissionGranted, settingOn),
                        )
                    }
                }
            }
        }
    }

    @Test
    fun the_runner_stays_off_without_the_feature_or_below_android_13() = runTest {
        withNearbyWifiPermission()
        runningOn(Build.VERSION_CODES.S_V2)
        withWifiAware()
        val olderPhone = phone()
        olderPhone.runner.start()
        runCurrent()
        val olderState = olderPhone.state
        val olderLinkRan = olderPhone.linkRunning
        olderPhone.runner.stop()

        runningOn(Build.VERSION_CODES.TIRAMISU)
        withWifiAware(present = false)
        val plainPhone = phone()
        plainPhone.runner.start()
        runCurrent()

        assertEquals("not supported", olderState)
        assertFalse(olderLinkRan)
        assertEquals("not supported", plainPhone.state)
        assertFalse(plainPhone.linkRunning)
    }

    private fun awareReceivers() = shadowOf(context).getReceiversForIntent(Intent(WifiAwareManager.ACTION_WIFI_AWARE_STATE_CHANGED))

    @Test
    fun below_android_13_the_runner_registers_no_receiver() = runTest {
        withNearbyWifiPermission()
        withWifiAware()
        runningOn(Build.VERSION_CODES.S_V2)
        val olderPhone = phone()
        olderPhone.runner.start()
        runCurrent()
        val olderReceivers = awareReceivers().size
        olderPhone.runner.stop()

        runningOn(Build.VERSION_CODES.TIRAMISU)
        val newerPhone = phone()
        newerPhone.runner.start()
        runCurrent()

        assertEquals(0, olderReceivers)
        assertEquals(1, awareReceivers().size)
        newerPhone.runner.stop()
    }

    @Test
    fun the_runner_stops_the_link_when_the_setting_turns_off() = runTest {
        runningOn(Build.VERSION_CODES.TIRAMISU)
        withWifiAware()
        withNearbyWifiPermission()
        val phone = phone()
        phone.runner.start()
        runCurrent()
        val before = phone.state to phone.linkRunning

        phone.setting.value = false
        runCurrent()

        assertEquals("running" to true, before)
        assertEquals("off", phone.state)
        assertFalse(phone.linkRunning)
        assertEquals(1, phone.port.stops)
    }

    @Test
    fun the_runner_restarts_the_link_when_aware_becomes_available_again() = runTest {
        runningOn(Build.VERSION_CODES.TIRAMISU)
        withWifiAware()
        withNearbyWifiPermission()
        var available = true
        val phone = phone(available = { available })
        phone.runner.start()
        runCurrent()

        available = false
        awareStateChanged()
        runCurrent()
        val whileUnavailable = phone.state to phone.linkRunning
        available = true
        awareStateChanged()
        runCurrent()

        assertEquals("unavailable" to false, whileUnavailable)
        assertEquals("running", phone.state)
        assertTrue(phone.linkRunning)
    }

    @Test
    fun a_state_change_while_aware_stays_available_starts_the_link_afresh() = runTest {
        runningOn(Build.VERSION_CODES.TIRAMISU)
        withWifiAware()
        withNearbyWifiPermission()
        val phone = phone()
        phone.runner.start()
        runCurrent()

        awareStateChanged()
        runCurrent()

        assertEquals(1, phone.port.stops)
        assertEquals("running", phone.state)
        assertTrue(phone.linkRunning)
    }

    @Test
    fun the_runner_waits_for_the_permission_and_starts_once_it_is_granted() = runTest {
        runningOn(Build.VERSION_CODES.TIRAMISU)
        withWifiAware()
        val phone = phone()
        phone.runner.start()
        runCurrent()
        val before = phone.state to phone.linkRunning

        withNearbyWifiPermission()
        advanceTimeBy(60_000)
        runCurrent()

        assertEquals("no permission" to false, before)
        assertEquals("running", phone.state)
        assertTrue(phone.linkRunning)
    }

    @Test
    fun a_stopped_runner_stops_the_link_and_ignores_aware_coming_back() = runTest {
        runningOn(Build.VERSION_CODES.TIRAMISU)
        withWifiAware()
        withNearbyWifiPermission()
        var available = true
        val phone = phone(available = { available })
        phone.runner.start()
        runCurrent()

        phone.runner.stop()
        runCurrent()
        val afterStop = phone.state to phone.linkRunning
        available = false
        awareStateChanged()
        available = true
        awareStateChanged()
        runCurrent()

        assertEquals("off" to false, afterStop)
        assertEquals("off", phone.state)
        assertFalse(phone.linkRunning)
    }
}
