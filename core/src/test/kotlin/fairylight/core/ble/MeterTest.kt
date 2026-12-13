package fairylight.core.ble

import fairylight.core.FakeClock
import kotlin.test.Test
import kotlin.test.assertEquals

class MeterTest {
    private val clock = FakeClock()
    private val meter = Meter(clock)

    private fun feed(rssi: Int, seconds: Int) = repeat(seconds * 2) {
        meter.sample(rssi)
        clock.advance(500)
    }

    @Test
    fun lost_without_samples() {
        assertEquals(Trend.LOST, meter.trend())
        feed(-70, 6)
        clock.advance(5_000)
        assertEquals(Trend.LOST, meter.trend())
    }

    @Test
    fun warmer_when_signal_rises() {
        feed(-80, 3)
        feed(-70, 3)
        assertEquals(Trend.WARMER, meter.trend())
    }

    @Test
    fun colder_when_signal_falls() {
        feed(-60, 3)
        feed(-70, 3)
        assertEquals(Trend.COLDER, meter.trend())
    }

    @Test
    fun steady_within_three_db() {
        feed(-70, 3)
        feed(-68, 3)
        assertEquals(Trend.STEADY, meter.trend())
    }

    @Test
    fun steady_until_two_windows_exist() {
        feed(-70, 2)
        assertEquals(Trend.STEADY, meter.trend())
    }

    @Test
    fun old_samples_are_dropped() {
        feed(-90, 3)
        feed(-60, 10)
        feed(-60, 3)
        assertEquals(Trend.STEADY, meter.trend())
    }
}
