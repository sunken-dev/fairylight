package fairylight.sunken.dev.ui.team

import fairylight.core.MonotonicClock
import fairylight.core.PeerId
import fairylight.core.ble.Trend
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FindViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun unknown_caller_follows_the_nearest_phone_with_an_open_call() = runTest(dispatcher) {
        val samples = MutableSharedFlow<Pair<PeerId, Int>>(extraBufferCapacity = 64)
        val rssi = mapOf(PeerId(5) to -60, PeerId(6) to -85)
        val vm = FindViewModel(
            samples, rssi = { rssi[it] }, peer = PeerId(0), clock = MonotonicClock { testScheduler.currentTime },
            openCallers = { setOf(PeerId(5), PeerId(6)) },
        )
        backgroundScope.launch { vm.ui.collect {} }
        runCurrent()

        repeat(6) { samples.emit(PeerId(5) to -80); samples.emit(PeerId(6) to -50); advanceTimeBy(500) }
        repeat(6) { samples.emit(PeerId(5) to -60); samples.emit(PeerId(6) to -90); advanceTimeBy(500) }
        runCurrent()

        assertEquals(PeerId(5), vm.ui.value.following)
        assertEquals(true, vm.ui.value.guessing)
        assertEquals(Trend.WARMER, vm.ui.value.trend)
        vm.viewModelScope.cancel()
    }

    @Test
    fun getting_closer_reads_warmer_and_silence_reads_lost() = runTest(dispatcher) {
        val samples = MutableSharedFlow<Pair<PeerId, Int>>(extraBufferCapacity = 64)
        val vm = FindViewModel(samples, rssi = { -60 }, peer = PeerId(5), clock = MonotonicClock { testScheduler.currentTime })
        backgroundScope.launch { vm.ui.collect {} }
        runCurrent()
        assertEquals(Trend.LOST, vm.ui.value.trend)

        repeat(6) { samples.emit(PeerId(5) to -80); samples.emit(PeerId(9) to -30); advanceTimeBy(500) }
        repeat(6) { samples.emit(PeerId(5) to -60); advanceTimeBy(500) }
        runCurrent()
        assertEquals(Trend.WARMER, vm.ui.value.trend)

        advanceTimeBy(6_000)
        runCurrent()
        assertEquals(Trend.LOST, vm.ui.value.trend)
        vm.viewModelScope.cancel()
    }

    @Test
    fun nothing_is_measured_while_the_screen_is_not_watched() = runTest(dispatcher) {
        var reads = 0
        val vm = FindViewModel(MutableSharedFlow(), rssi = { reads++; -60 }, peer = PeerId(5), clock = MonotonicClock { testScheduler.currentTime })
        val watching = backgroundScope.launch { vm.ui.collect {} }
        runCurrent()
        watching.cancel()
        runCurrent()
        val readsWhileWatched = reads

        advanceTimeBy(60_000)
        runCurrent()

        assertEquals(readsWhileWatched, reads)
        vm.viewModelScope.cancel()
    }
}
