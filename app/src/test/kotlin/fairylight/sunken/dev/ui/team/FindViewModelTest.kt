package fairylight.sunken.dev.ui.team

import fairylight.core.MonotonicClock
import fairylight.core.PeerId
import fairylight.core.ble.Trend
import fairylight.core.find.Distance
import fairylight.core.find.SweepResult
import fairylight.core.find.relativeBearing
import fairylight.core.team.TeamAlertPhase
import fairylight.sunken.dev.find.Heading
import fairylight.sunken.dev.find.UwbState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
        // Measuring goes on for 5 s after the screen is left, so a rotation does not restart it.
        advanceTimeBy(5_000)
        runCurrent()
        val readsUntilStopped = reads

        advanceTimeBy(60_000)
        runCurrent()

        assertEquals(readsUntilStopped, reads)
        vm.viewModelScope.cancel()
    }

    @Test
    fun uwb_follows_the_followed_phone_and_stops_when_the_screen_is_left() = runTest(dispatcher) {
        var caller = PeerId(0)
        val asked = mutableListOf<PeerId>()
        val stopped = mutableListOf<PeerId>()
        val vm = FindViewModel(
            MutableSharedFlow(), rssi = { -60 }, peer = PeerId(0), clock = MonotonicClock { testScheduler.currentTime },
            openCallers = { setOf(PeerId(5)) },
            currentPeer = { caller },
            uwb = { peer ->
                asked += peer
                flow<UwbState?> {
                    emit(UwbState.Ranging(peer.value.toFloat(), null))
                    awaitCancellation()
                }.onCompletion { stopped += peer }
            },
        )
        val watching = backgroundScope.launch { vm.ui.collect {} }
        runCurrent()
        val whileGuessing = vm.ui.value.uwb

        caller = PeerId(7)
        advanceTimeBy(600)
        runCurrent()
        val onceTheCallerIsKnown = vm.ui.value.uwb
        val stoppedBeforeLeaving = stopped.toList()
        watching.cancel()
        advanceTimeBy(5_000)
        runCurrent()

        assertEquals(UwbState.Ranging(5f, null), whileGuessing)
        assertEquals(UwbState.Ranging(7f, null), onceTheCallerIsKnown)
        assertEquals(listOf(PeerId(5), PeerId(7)), asked)
        assertEquals(listOf(PeerId(5)), stoppedBeforeLeaving)
        assertEquals(listOf(PeerId(5), PeerId(7)), stopped)
        vm.viewModelScope.cancel()
    }

    @Test
    fun uwb_keeps_ranging_through_a_gap_of_under_5_seconds_such_as_a_rotation() = runTest(dispatcher) {
        val asked = mutableListOf<PeerId>()
        val stopped = mutableListOf<PeerId>()
        val vm = FindViewModel(
            MutableSharedFlow(), rssi = { -60 }, peer = PeerId(5), clock = MonotonicClock { testScheduler.currentTime },
            uwb = { peer ->
                asked += peer
                flow<UwbState?> {
                    emit(UwbState.Ranging(2f, null))
                    awaitCancellation()
                }.onCompletion { stopped += peer }
            },
        )
        var watching = backgroundScope.launch { vm.ui.collect {} }
        runCurrent()

        watching.cancel()
        advanceTimeBy(4_000)
        watching = backgroundScope.launch { vm.ui.collect {} }
        runCurrent()
        val afterARotation = asked.toList() to stopped.toList()
        watching.cancel()
        advanceTimeBy(5_000)
        runCurrent()

        assertEquals(listOf(PeerId(5)) to emptyList<PeerId>(), afterARotation)
        assertEquals(listOf(PeerId(5)), stopped)
        vm.viewModelScope.cancel()
    }

    private fun TestScope.uwbAfterTheCallEnds(over: TeamAlertPhase): Pair<UwbState?, List<PeerId>> {
        val phase = MutableStateFlow<TeamAlertPhase?>(TeamAlertPhase.COMING)
        val stopped = mutableListOf<PeerId>()
        val vm = FindViewModel(
            MutableSharedFlow(), rssi = { -60 }, peer = PeerId(5), clock = MonotonicClock { testScheduler.currentTime },
            callPhase = phase,
            uwb = { peer ->
                flow<UwbState?> {
                    emit(UwbState.Ranging(2f, null))
                    awaitCancellation()
                }.onCompletion { stopped += peer }
            },
        )
        backgroundScope.launch { vm.ui.collect {} }
        runCurrent()
        assertEquals(UwbState.Ranging(2f, null), vm.ui.value.uwb)

        phase.value = over
        runCurrent()

        val result = vm.ui.value.uwb to stopped.toList()
        vm.viewModelScope.cancel()
        return result
    }

    @Test
    fun a_call_resolved_by_anyone_stops_uwb_at_once() = runTest(dispatcher) {
        assertEquals(UwbState.Unavailable to listOf(PeerId(5)), uwbAfterTheCallEnds(TeamAlertPhase.RESOLVED))
    }

    @Test
    fun a_call_cancelled_by_the_guest_stops_uwb_at_once() = runTest(dispatcher) {
        assertEquals(UwbState.Unavailable to listOf(PeerId(5)), uwbAfterTheCallEnds(TeamAlertPhase.CANCELLED))
    }

    private fun TestScope.uwbHeld(heading: Heading?, ranging: UwbState.Ranging): FindUi {
        val headings = MutableSharedFlow<Heading>(replay = 1)
        val vm = FindViewModel(
            MutableSharedFlow(), rssi = { -60 }, peer = PeerId(5), clock = MonotonicClock { testScheduler.currentTime },
            headings = headings,
            uwb = {
                flow<UwbState?> {
                    emit(ranging)
                    awaitCancellation()
                }
            },
        )
        backgroundScope.launch { vm.ui.collect {} }
        heading?.let { headings.tryEmit(it) }
        runCurrent()
        val ui = vm.ui.value
        vm.viewModelScope.cancel()
        return ui
    }

    @Test
    fun the_uwb_angle_counts_while_the_phone_is_held_upright() = runTest(dispatcher) {
        val ui = uwbHeld(Heading(0f, reliable = true, upright = true, portrait = true), UwbState.Ranging(3f, -30f))

        assertEquals(UwbState.Ranging(3f, -30f), ui.uwb)
        assertEquals(false, ui.holdUpright)
    }

    @Test
    fun held_flat_the_uwb_metres_stay_and_a_line_asks_to_hold_the_phone_upright_for_the_angle() = runTest(dispatcher) {
        val ui = uwbHeld(Heading(0f, reliable = false, upright = false, portrait = true), UwbState.Ranging(3f, -30f))

        assertEquals(UwbState.Ranging(3f, null), ui.uwb)
        assertEquals(true, ui.holdUpright)
    }

    @Test
    fun in_landscape_the_uwb_metres_stay_and_a_line_asks_for_portrait_for_the_angle() = runTest(dispatcher) {
        val ui = uwbHeld(Heading(0f, reliable = true, upright = true, portrait = false), UwbState.Ranging(3f, -30f))

        assertEquals(UwbState.Ranging(3f, null), ui.uwb)
        assertEquals(true, ui.holdUpright)
    }

    @Test
    fun before_the_first_heading_the_uwb_angle_waits_and_nothing_is_asked() = runTest(dispatcher) {
        val ui = uwbHeld(heading = null, UwbState.Ranging(3f, -30f))

        assertEquals(UwbState.Ranging(3f, null), ui.uwb)
        assertEquals(false, ui.holdUpright)
    }

    @Test
    fun without_a_uwb_angle_nothing_asks_to_hold_the_phone_upright() = runTest(dispatcher) {
        val ui = uwbHeld(Heading(0f, reliable = true, upright = false, portrait = true), UwbState.Ranging(3f, null))

        assertEquals(UwbState.Ranging(3f, null), ui.uwb)
        assertEquals(false, ui.holdUpright)
    }

    @Test
    fun held_flat_a_fresh_sweep_still_points_the_way() = runTest(dispatcher) {
        val s = Sweeping()
        with(s) {
            start()
            vm.startSweep()
            runCurrent()
            turnOnce()

            headings.emit(Heading(45f, reliable = true, upright = false, portrait = true))
            runCurrent()

            assertNotNull(vm.ui.value.arrowDegrees)
        }
        s.vm.viewModelScope.cancel()
    }

    private inner class Sweeping(reading: () -> Int = { -60 }) {
        val samples = MutableSharedFlow<Pair<PeerId, Int>>(extraBufferCapacity = 64)
        val headings = MutableSharedFlow<Heading>(replay = 1)
        val vm = FindViewModel(
            samples, rssi = { reading() }, peer = PeerId(5), clock = MonotonicClock { dispatcher.scheduler.currentTime },
            headings = headings,
        )

        suspend fun TestScope.start() {
            backgroundScope.launch { vm.ui.collect {} }
            headings.emit(Heading(0f, reliable = true, upright = true, portrait = true))
            runCurrent()
        }

        suspend fun TestScope.step(degrees: Float, rssi: Int, reliable: Boolean = true) {
            headings.emit(Heading(degrees, reliable, upright = true, portrait = true))
            runCurrent()
            samples.emit(PeerId(5) to rssi)
            advanceTimeBy(100)
        }

        /** One full turn in 15 degree steps, two samples per 30 degree sector, [strong] only in 90..120. */
        suspend fun TestScope.turnOnce(reliable: Boolean = true, strong: Int = -50) {
            for (i in 0 until 24) {
                val degrees = i * 15f
                step(degrees, if (degrees in 90f..119f) strong else -85, reliable)
            }
            runCurrent()
        }
    }

    @Test
    fun a_sweep_turning_once_ends_with_an_arrow_relative_to_the_current_heading() = runTest(dispatcher) {
        val s = Sweeping()
        with(s) {
            start()
            vm.startSweep()
            runCurrent()
            assertTrue(vm.ui.value.sweep is SweepState.Sweeping)

            turnOnce()

            val done = vm.ui.value.sweep as SweepState.Done
            val direction = done.result as SweepResult.Direction
            assertEquals(true, direction.clear)
            headings.emit(Heading(45f, reliable = true, upright = true, portrait = true))
            runCurrent()
            assertEquals(relativeBearing(direction.bearingDegrees, 45f), vm.ui.value.arrowDegrees!!, 0.01f)
            assertEquals(false, vm.ui.value.calibrate)
        }
        s.vm.viewModelScope.cancel()
    }

    @Test
    fun a_rough_sweep_also_ends_with_an_arrow() = runTest(dispatcher) {
        val s = Sweeping()
        with(s) {
            start()
            vm.startSweep()
            runCurrent()

            turnOnce(strong = -80)

            val direction = (vm.ui.value.sweep as SweepState.Done).result as SweepResult.Direction
            assertEquals(false, direction.clear)
            headings.emit(Heading(45f, reliable = true, upright = true, portrait = true))
            runCurrent()
            assertEquals(relativeBearing(direction.bearingDegrees, 45f), vm.ui.value.arrowDegrees!!, 0.01f)
        }
        s.vm.viewModelScope.cancel()
    }

    @Test
    fun an_unreliable_compass_asks_to_calibrate_and_gives_no_arrow() = runTest(dispatcher) {
        val s = Sweeping()
        with(s) {
            start()
            vm.startSweep()
            runCurrent()

            turnOnce(reliable = false)
            assertEquals(true, vm.ui.value.calibrate)
            assertNull(vm.ui.value.arrowDegrees)

            advanceTimeBy(21_000)
            runCurrent()
            assertEquals(SweepResult.TooFew, (vm.ui.value.sweep as SweepState.Done).result)
            assertNull(vm.ui.value.arrowDegrees)
        }
        s.vm.viewModelScope.cancel()
    }

    @Test
    fun a_clear_sweep_hides_its_arrow_and_asks_to_calibrate_while_the_compass_is_unsure() = runTest(dispatcher) {
        val s = Sweeping()
        with(s) {
            start()
            vm.startSweep()
            runCurrent()
            turnOnce()

            headings.emit(Heading(45f, reliable = false, upright = true, portrait = true))
            runCurrent()
            val whileUnsure = vm.ui.value
            headings.emit(Heading(45f, reliable = true, upright = true, portrait = true))
            advanceTimeBy(50)
            runCurrent()

            assertNull(whileUnsure.arrowDegrees)
            assertEquals(true, whileUnsure.calibrate)
            assertNotNull(vm.ui.value.arrowDegrees)
            assertEquals(false, vm.ui.value.calibrate)
        }
        s.vm.viewModelScope.cancel()
    }

    @Test
    fun a_new_caller_mid_sweep_starts_over_from_idle() = runTest(dispatcher) {
        var caller = PeerId(5)
        val samples = MutableSharedFlow<Pair<PeerId, Int>>(extraBufferCapacity = 64)
        val headings = MutableSharedFlow<Heading>(replay = 1)
        val vm = FindViewModel(
            samples, rssi = { -60 }, peer = PeerId(5), clock = MonotonicClock { testScheduler.currentTime },
            currentPeer = { caller },
            headings = headings,
        )
        backgroundScope.launch { vm.ui.collect {} }
        headings.emit(Heading(0f, reliable = true, upright = true, portrait = true))
        runCurrent()
        vm.startSweep()
        runCurrent()
        for (i in 0 until 6) {
            headings.emit(Heading(i * 15f, reliable = true, upright = true, portrait = true))
            runCurrent()
            samples.emit(PeerId(5) to -60)
            advanceTimeBy(100)
        }
        val midSweep = vm.ui.value.sweep

        caller = PeerId(7)
        advanceTimeBy(600)

        assertTrue(midSweep is SweepState.Sweeping)
        assertEquals(PeerId(7), vm.ui.value.following)
        assertEquals(SweepState.Idle, vm.ui.value.sweep)
        vm.viewModelScope.cancel()
    }

    @Test
    fun samples_taken_while_the_compass_is_unsure_mid_sweep_are_not_used_and_calibrate_shows() = runTest(dispatcher) {
        val s = Sweeping()
        with(s) {
            start()
            vm.startSweep()
            runCurrent()

            for (i in 0 until 12) step(i * 15f, -85)
            for (i in 12 until 24) step(i * 15f, if (i in 18..19) -50 else -85, reliable = false)

            assertEquals(SweepState.Sweeping(0.5f), vm.ui.value.sweep)
            assertEquals(true, vm.ui.value.calibrate)
        }
        s.vm.viewModelScope.cancel()
    }

    @Test
    fun a_burst_of_compass_readings_refreshes_at_most_every_50_ms_and_ends_on_the_last() = runTest(dispatcher) {
        var refreshes = 0
        val headings = MutableSharedFlow<Heading>(extraBufferCapacity = 64)
        val vm = FindViewModel(
            MutableSharedFlow(), rssi = { -60 }, peer = PeerId(5), clock = MonotonicClock { testScheduler.currentTime },
            currentPeer = { refreshes++; PeerId(5) },
            headings = headings,
            uwb = {
                flow<UwbState?> {
                    emit(UwbState.Ranging(3f, -30f))
                    awaitCancellation()
                }
            },
        )
        backgroundScope.launch { vm.ui.collect {} }
        runCurrent()
        val before = refreshes

        // 100 ms of readings every 5 ms, upright and flat in turn, ending flat.
        for (i in 0 until 20) {
            headings.emit(Heading(i.toFloat(), reliable = true, upright = i % 2 == 0, portrait = true))
            advanceTimeBy(5)
        }
        runCurrent()
        val duringTheBurst = refreshes - before
        advanceTimeBy(50)
        runCurrent()

        assertTrue("$duringTheBurst refreshes", duringTheBurst in 1..3)
        assertEquals(true, vm.ui.value.holdUpright)
        vm.viewModelScope.cancel()
    }

    @Test
    fun a_sweep_that_does_not_finish_a_turn_within_20_seconds_ends_too_few() = runTest(dispatcher) {
        val s = Sweeping()
        with(s) {
            start()
            vm.startSweep()
            runCurrent()

            repeat(100) { step(10f, -60) }
            assertTrue(vm.ui.value.sweep is SweepState.Sweeping)
            advanceTimeBy(11_000)
            runCurrent()

            assertEquals(SweepResult.TooFew, (vm.ui.value.sweep as SweepState.Done).result)
            assertNull(vm.ui.value.arrowDegrees)
        }
        s.vm.viewModelScope.cancel()
    }

    @Test
    fun the_distance_words_follow_the_signal() = runTest(dispatcher) {
        var reading = -55
        val s = Sweeping { reading }
        with(s) {
            start()
            samples.emit(PeerId(5) to reading)
            advanceTimeBy(600)
            assertEquals(Distance.NEAR, vm.ui.value.distance)
            reading = -72
            samples.emit(PeerId(5) to reading)
            advanceTimeBy(600)
            assertEquals(Distance.NEARBY, vm.ui.value.distance)
            reading = -90
            samples.emit(PeerId(5) to reading)
            advanceTimeBy(600)
            assertEquals(Distance.FAR, vm.ui.value.distance)
        }
        s.vm.viewModelScope.cancel()
    }

    @Test
    fun no_distance_words_while_the_phone_is_not_heard() = runTest(dispatcher) {
        val samples = MutableSharedFlow<Pair<PeerId, Int>>(extraBufferCapacity = 64)
        // The peer table keeps a phone's signal for 30 s, longer than it counts as heard.
        val vm = FindViewModel(samples, rssi = { -55 }, peer = PeerId(5), clock = MonotonicClock { testScheduler.currentTime })
        backgroundScope.launch { vm.ui.collect {} }
        runCurrent()
        val beforeTheFirstSample = vm.ui.value.distance
        samples.emit(PeerId(5) to -55)
        advanceTimeBy(600)
        val whileHeard = vm.ui.value.distance

        advanceTimeBy(5_000)
        runCurrent()

        assertNull(beforeTheFirstSample)
        assertEquals(Distance.NEAR, whileHeard)
        assertEquals(Trend.LOST, vm.ui.value.trend)
        assertNull(vm.ui.value.distance)
        vm.viewModelScope.cancel()
    }

    @Test
    fun a_sweep_older_than_60_seconds_suggests_a_new_one() = runTest(dispatcher) {
        val s = Sweeping()
        with(s) {
            start()
            vm.startSweep()
            runCurrent()
            turnOnce()
            assertNotNull(vm.ui.value.arrowDegrees)
            assertEquals(false, vm.ui.value.sweepStale)

            advanceTimeBy(61_000)
            runCurrent()

            assertEquals(true, vm.ui.value.sweepStale)
            assertNull(vm.ui.value.arrowDegrees)
        }
        s.vm.viewModelScope.cancel()
    }
}
