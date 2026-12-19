package fairylight.sunken.dev.wifi

import android.app.Application
import android.net.wifi.aware.DiscoverySessionCallback
import android.net.wifi.aware.WifiAwareManager
import android.os.Binder
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowWifiAwareManager

/**
 * The port over Robolectric's Wi-Fi Aware: attaching and starting sessions answer at once; an
 * update of the publication gets no answer, as a framework that fails it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class AndroidAwarePortTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val manager = context.getSystemService(WifiAwareManager::class.java)
    private val logs = mutableListOf<String>()

    @Before
    fun awareAnswers() {
        val aware = shadowOf(manager)
        aware.setAvailable(true)
        aware.setSessionDetached(true)
        aware.setWifiAwareSession(ShadowWifiAwareManager.newWifiAwareSession(manager, Binder(), 1))
        aware.setDiscoverySessionToPublish(ShadowWifiAwareManager.newPublishDiscoverySession(manager, 1, 1))
        aware.setDiscoverySessionToSubscribe(ShadowWifiAwareManager.newSubscribeDiscoverySession(manager, 1, 2))
    }

    @After
    fun reset() = ShadowWifiAwareManager.reset()

    /** Runs [publish] to its end, letting the main thread deliver the framework's callbacks meanwhile. */
    private fun TestScope.publishing(port: AndroidAwarePort, serviceInfo: ByteArray) {
        val call = backgroundScope.launch { runCatching { port.publish(serviceInfo, TAG) } }
        repeat(20) {
            shadowOf(Looper.getMainLooper()).idle()
            runCurrent()
            if (call.isCompleted) return
            advanceTimeBy(1_000)
        }
    }

    /** The framework ends the port's subscription, as when Aware drops it. */
    private fun AndroidAwarePort.subscriptionEnds() {
        val field = AndroidAwarePort::class.java.getDeclaredField("subscribing").apply { isAccessible = true }
        (field.get(this) as DiscoverySessionCallback).onSessionTerminated()
    }

    @Test
    fun an_ended_subscription_starts_again_even_when_the_publication_update_fails() = runTest {
        val port = AndroidAwarePort(context) { logs += it }
        publishing(port, byteArrayOf(1))
        val startedBefore = logs.count { it == "wifi sessions started" }

        port.subscriptionEnds()
        publishing(port, byteArrayOf(2))

        assertEquals(1, startedBefore)
        assertEquals("logs " + logs, 2, logs.count { it == "wifi sessions started" })
    }

    private companion object {
        const val TAG: Short = 0x1234
    }
}
