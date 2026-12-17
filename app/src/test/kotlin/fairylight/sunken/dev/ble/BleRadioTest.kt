package fairylight.sunken.dev.ble

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.MonotonicClock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class BleRadioTest {
    private fun TestScope.radio(ownAlertOpen: Boolean = false) = BleRadio(
        context = ApplicationProvider.getApplicationContext(),
        clock = MonotonicClock { testScheduler.currentTime },
        scope = backgroundScope,
        log = {},
        ownEvent = { null },
        ownAlertOpen = { ownAlertOpen },
    )

    @Test
    fun scans_in_balanced_mode_while_nothing_needs_fast_readings() = runTest {
        val radio = radio()

        val lowLatency = radio.wantsLowLatencyScan()

        assertFalse(lowLatency)
    }

    @Test
    fun scans_in_low_latency_mode_while_its_own_call_is_open() = runTest {
        val radio = radio(ownAlertOpen = true)

        val lowLatency = radio.wantsLowLatencyScan()

        assertTrue(lowLatency)
    }

    @Test
    fun scans_in_low_latency_mode_while_someone_follows_the_signal_strength() = runTest {
        val radio = radio()
        backgroundScope.launch { radio.samples.collect {} }
        runCurrent()

        val lowLatency = radio.wantsLowLatencyScan()

        assertTrue(lowLatency)
    }

    @Test
    fun returns_to_balanced_mode_once_nobody_follows_the_signal_strength() = runTest {
        val radio = radio()
        val follower = backgroundScope.launch { radio.samples.collect {} }
        runCurrent()
        follower.cancel()
        runCurrent()

        val lowLatency = radio.wantsLowLatencyScan()

        assertFalse(lowLatency)
    }
}
