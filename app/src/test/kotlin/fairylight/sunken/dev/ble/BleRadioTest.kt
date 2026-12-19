package fairylight.sunken.dev.ble

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import fairylight.core.MeshNode
import fairylight.core.MessageId
import fairylight.core.MeshStore
import fairylight.core.PeerId
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.MonotonicClock
import fairylight.core.ble.SyncProtocol
import fairylight.core.find.UwbHandshake
import fairylight.core.find.UwbRequest
import android.bluetooth.BluetoothDevice
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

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

    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()

    private fun TestScope.startedRadio(): BleRadio {
        shadowOf(context.getSystemService(BluetoothManager::class.java).adapter).setState(BluetoothAdapter.STATE_ON)
        return radio().also { radio ->
            radio.attach(MeshNode(PeerId(1), radio, MeshStore(MonotonicClock { testScheduler.currentTime }), backgroundScope))
            radio.start()
        }
    }

    private fun bluetooth(state: Int) {
        context.sendBroadcast(Intent(BluetoothAdapter.ACTION_STATE_CHANGED).putExtra(BluetoothAdapter.EXTRA_STATE, state))
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun the_radio_halts_when_bluetooth_goes_off() = runTest {
        val radio = startedRadio()
        val runningBefore = radio.state.value.running

        bluetooth(BluetoothAdapter.STATE_OFF)

        assertTrue(runningBefore)
        assertFalse(radio.state.value.running)
        assertFalse(radio.state.value.bluetoothOn)
    }

    @Test
    fun a_wanted_radio_starts_again_when_bluetooth_comes_back_on() = runTest {
        val radio = startedRadio()
        bluetooth(BluetoothAdapter.STATE_OFF)

        bluetooth(BluetoothAdapter.STATE_ON)

        assertTrue(radio.state.value.running)
    }

    @Test
    fun a_stopped_radio_stays_off_when_bluetooth_comes_back_on() = runTest {
        val radio = startedRadio()
        radio.stop()
        bluetooth(BluetoothAdapter.STATE_OFF)

        bluetooth(BluetoothAdapter.STATE_ON)

        assertFalse(radio.state.value.running)
    }

    @Test
    fun a_uwb_handshake_goes_to_the_uwb_answer_and_a_pull_to_the_mesh() = runTest {
        val uwbAnswer = byteArrayOf(UwbHandshake.FORMAT, 9)
        val radio = BleRadio(
            context = context,
            clock = MonotonicClock { testScheduler.currentTime },
            scope = backgroundScope,
            log = {},
            ownEvent = { null },
            ownAlertOpen = { false },
            answerUwb = { uwbAnswer },
        )
        val node = MeshNode(PeerId(1), radio, MeshStore(MonotonicClock { testScheduler.currentTime }), backgroundScope).also(radio::attach)
        val handshake = UwbHandshake.request(UwbRequest(MessageId(1), byteArrayOf(1, 2), 9, 11, 5, ByteArray(8), ByteArray(64)))
        val pull = SyncProtocol.request(listOf(MessageId(2)), salt = 3)

        val answers = listOf(radio.answer(handshake), radio.answer(pull))

        assertArrayEquals(uwbAnswer, answers[0])
        assertArrayEquals(node.answerSync(pull), answers[1])
    }

    /** A sync server that answers each request only when the test says so. */
    private class SlowSync {
        val started = mutableListOf<ByteArray>()
        private val answers = mutableListOf<CompletableDeferred<ByteArray?>>()

        suspend fun send(device: BluetoothDevice, request: ByteArray): ByteArray? {
            started += request
            return CompletableDeferred<ByteArray?>().also { answers += it }.await()
        }

        fun answer(index: Int) = answers[index].complete(byteArrayOf(1))
    }

    private fun TestScope.radioWith(sync: SlowSync) = BleRadio(
        context = context,
        clock = MonotonicClock { testScheduler.currentTime },
        scope = backgroundScope,
        log = {},
        ownEvent = { null },
        ownAlertOpen = { false },
        sync = sync::send,
    ).also { radio -> radio.attach(MeshNode(PeerId(1), radio, MeshStore(MonotonicClock { testScheduler.currentTime }), backgroundScope)) }

    private val guestPhone: BluetoothDevice get() = context.getSystemService(BluetoothManager::class.java).adapter.getRemoteDevice("00:11:22:33:44:55")

    private val handshake = UwbHandshake.request(UwbRequest(MessageId(1), byteArrayOf(1, 2), 9, 11, 5, ByteArray(8), ByteArray(64)))

    @Test
    fun a_uwb_handshake_waits_for_a_running_pull() = runTest {
        val sync = SlowSync()
        val radio = radioWith(sync)
        backgroundScope.launch { radio.pull(guestPhone) }
        runCurrent()
        backgroundScope.launch { radio.exchange(guestPhone, handshake) }
        runCurrent()
        val whileThePullRuns = sync.started.size

        sync.answer(0)
        runCurrent()

        assertEquals(1, whileThePullRuns)
        assertEquals(2, sync.started.size)
        assertArrayEquals(handshake, sync.started[1])
    }

    @Test
    fun a_pull_waits_for_a_running_uwb_handshake() = runTest {
        val sync = SlowSync()
        val radio = radioWith(sync)
        backgroundScope.launch { radio.exchange(guestPhone, handshake) }
        runCurrent()
        backgroundScope.launch { radio.pull(guestPhone) }
        runCurrent()
        val whileTheHandshakeRuns = sync.started.size

        sync.answer(0)
        runCurrent()

        assertEquals(1, whileTheHandshakeRuns)
        assertEquals(2, sync.started.size)
        assertArrayEquals(handshake, sync.started[0])
    }

    @Test
    fun an_exchange_with_a_phone_not_heard_directly_gets_no_answer() = runTest {
        val radio = startedRadio()

        val answer = radio.exchange(PeerId(9), UwbHandshake.request(UwbRequest(MessageId(1), byteArrayOf(1, 2), 9, 11, 5, ByteArray(8), ByteArray(64))))

        assertNull(answer)
    }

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
