package fairylight.core.find

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class DirectionSweepTest {
    private fun angularDistance(a: Int, b: Int): Int {
        val d = abs(a - b) % 360
        return if (d > 180) 360 - d else d
    }

    private fun sweepOf(headings: IntProgression, rssiAt: (Int) -> Int) = DirectionSweep().also { sweep ->
        for (h in headings) sweep.sample(h.toFloat(), rssiAt(h))
    }

    private fun peakAt(peak: Int): (Int) -> Int = { h -> -60 - 20 * angularDistance(h, peak) / 180 }

    @Test
    fun a_full_turn_with_the_strongest_signal_east_points_east() {
        val result = sweepOf(0 until 360 step 10, peakAt(90)).result()

        val direction = assertIs<SweepResult.Direction>(result)
        assertTrue(direction.clear)
        assertTrue(abs(relativeBearing(direction.bearingDegrees, 90f)) <= 15f, "bearing ${direction.bearingDegrees}")
    }

    @Test
    fun a_flat_signal_all_round_gives_no_direction() {
        assertEquals(SweepResult.Unclear, sweepOf(0 until 360 step 10) { -70 }.result())
    }

    @Test
    fun half_a_turn_is_too_few() {
        val sweep = sweepOf(0..170 step 10, peakAt(90))

        assertEquals(6, sweep.coveredSectors)
        assertEquals(SweepResult.TooFew, sweep.result())
    }

    @Test
    fun the_bearing_wraps_across_north() {
        val direction = assertIs<SweepResult.Direction>(sweepOf(0 until 360 step 10, peakAt(0)).result())

        assertTrue(abs(relativeBearing(direction.bearingDegrees, 0f)) <= 15f, "bearing ${direction.bearingDegrees}")
    }

    @Test
    fun the_bearing_wraps_across_north_also_when_the_peak_is_off_north() {
        for (peak in listOf(350, 10)) {
            val direction = assertIs<SweepResult.Direction>(sweepOf(0 until 360 step 10, peakAt(peak)).result())

            assertTrue(abs(relativeBearing(direction.bearingDegrees, peak.toFloat())) <= 15f, "peak $peak, bearing ${direction.bearingDegrees}")
        }
    }

    @Test
    fun equally_strong_sectors_on_both_sides_of_north_point_north_not_south() {
        val result = sweepOf(0 until 360 step 10) { h -> if (h >= 330 || h < 30) -60 else -70 }.result()

        val direction = assertIs<SweepResult.Direction>(result)
        assertTrue(abs(relativeBearing(direction.bearingDegrees, 0f)) <= 1f, "bearing ${direction.bearingDegrees}")
    }

    @Test
    fun one_outlier_among_three_samples_does_not_move_its_sector() {
        val sweep = DirectionSweep()
        for (sector in 0 until 12) {
            val rssi = if (sector == 9) -64 else -70
            sweep.sample(sector * 30f + 5f, rssi)
            sweep.sample(sector * 30f + 15f, rssi)
            // An 8 dB outlier in the strongest sector's neighbour would pull a mean, and the bearing, towards it.
            sweep.sample(sector * 30f + 25f, if (sector == 10) rssi + 8 else rssi)
        }

        val direction = assertIs<SweepResult.Direction>(sweep.result())
        assertTrue(direction.clear)
        assertEquals(285f, direction.bearingDegrees, 0.5f)
    }

    @Test
    fun a_margin_of_four_db_is_a_rough_direction() {
        val result = sweepOf(0 until 360 step 10) { h -> if (h in 90..119) -70 else -74 }.result()

        val direction = assertIs<SweepResult.Direction>(result)
        assertEquals(false, direction.clear)
        assertTrue(abs(relativeBearing(direction.bearingDegrees, 105f)) <= 1f)
    }

    @Test
    fun a_margin_below_four_db_is_unclear() {
        assertEquals(SweepResult.Unclear, sweepOf(0 until 360 step 10) { h -> if (h in 90..119) -70 else -73 }.result())
    }

    @Test
    fun nine_covered_sectors_are_enough() {
        val result = sweepOf(0 until 270 step 10, peakAt(90)).result()

        assertIs<SweepResult.Direction>(result)
    }

    @Test
    fun headings_outside_zero_to_360_are_normalised() {
        val sweep = DirectionSweep()
        for (h in 0 until 360 step 10) sweep.sample(h - 360f, peakAt(90)(h))

        assertEquals(12, sweep.coveredSectors)
    }

    @Test
    fun one_sample_per_sector_is_too_few() {
        val sweep = sweepOf(0 until 360 step 30, peakAt(90))

        assertEquals(0, sweep.coveredSectors)
        assertEquals(SweepResult.TooFew, sweep.result())
    }

    @Test
    fun a_single_outlier_sample_does_not_decide_the_direction() {
        val sweep = DirectionSweep()
        for (sector in 0 until 12) {
            sweep.sample(sector * 30f + 5f, -70)
            sweep.sample(sector * 30f + 15f, if (sector == 3) -64 else -70)
        }

        assertEquals(SweepResult.Unclear, sweep.result())
    }

    @Test
    fun relative_bearing_is_minus_180_to_180() {
        assertEquals(20f, relativeBearing(10f, 350f))
        assertEquals(-20f, relativeBearing(350f, 10f))
        assertEquals(90f, relativeBearing(90f, 0f))
        assertEquals(-90f, relativeBearing(0f, 90f))
        assertEquals(180f, relativeBearing(180f, 0f))
        assertEquals(-170f, relativeBearing(10f, 180f))
    }
}
