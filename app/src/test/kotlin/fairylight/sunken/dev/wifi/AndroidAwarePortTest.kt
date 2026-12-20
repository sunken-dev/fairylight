package fairylight.sunken.dev.wifi

import android.app.Application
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
import org.junit.Assert.assertTrue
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

    @Test
    fun an_ended_subscription_starts_again_even_when_the_publication_update_fails() = runTest {
        val port = AndroidAwarePort(context) { logs += it }
        publishing(port, byteArrayOf(1))
        val startedBefore = logs.count { it == "wifi subscription started" }

        port.subscriptionTerminated()
        publishing(port, byteArrayOf(2))

        assertEquals(1, startedBefore)
        assertEquals("logs " + logs, 2, logs.count { it == "wifi subscription started" })
    }

    @Test
    fun the_sessions_show_what_is_live() = runTest {
        val port = AndroidAwarePort(context) { logs += it }
        assertEquals(AwareSessions(attached = false, publishing = false, subscribing = false), port.sessions)

        publishing(port, byteArrayOf(1))
        assertEquals(AwareSessions(attached = true, publishing = true, subscribing = true), port.sessions)

        port.subscriptionTerminated()
        assertEquals(AwareSessions(attached = true, publishing = true, subscribing = false), port.sessions)

        backgroundScope.launch { port.stop() }
        runCurrent()
        assertEquals(AwareSessions(attached = false, publishing = false, subscribing = false), port.sessions)
    }

    @Test
    fun publishing_the_same_service_info_again_leaves_the_sessions_alone() = runTest {
        val port = AndroidAwarePort(context) { logs += it }
        publishing(port, byteArrayOf(1))
        val before = logs.toList()

        val again = backgroundScope.launch { port.publish(byteArrayOf(1), TAG) }
        runCurrent()

        assertTrue(again.isCompleted)
        assertEquals(before, logs)
    }

    @Test
    fun the_publication_starts_even_when_the_subscription_does_not_and_the_failure_follows() = runTest {
        val port = AndroidAwarePort(context) { logs += it }
        publishing(port, byteArrayOf(1))
        port.subscriptionTerminated()
        port.publicationTerminated()
        val before = logs.size

        // The subscription is asked while Aware does not answer, the publication after it answers again.
        shadowOf(manager).setAvailable(false)
        var failure: Throwable? = null
        val call = backgroundScope.launch { failure = runCatching { port.publish(byteArrayOf(2), TAG) }.exceptionOrNull() }
        runCurrent()
        shadowOf(manager).setAvailable(true)
        repeat(20) {
            if (!call.isCompleted) {
                advanceTimeBy(1_000)
                shadowOf(Looper.getMainLooper()).idle()
                runCurrent()
            }
        }

        assertEquals(listOf("wifi subscribe did not start", "wifi publication started"), logs.drop(before))
        assertEquals("wifi subscribe did not start", failure?.message)
    }

    private companion object {
        const val TAG: Short = 0x1234
    }
}
