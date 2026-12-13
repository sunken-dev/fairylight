package fairylight.core.ble

import fairylight.core.MonotonicClock

enum class Trend { WARMER, COLDER, STEADY, LOST }

/**
 * Warmer/colder from signal strength (plan: "show the trend, not a distance"). Compares the
 * mean of the last 3 s with the 3 s before, with 3 dB hysteresis; LOST after 5 s of silence.
 */
class Meter(private val clock: MonotonicClock) {
    private val samples = ArrayDeque<Pair<Long, Int>>()

    @Synchronized
    fun sample(rssi: Int) {
        val now = clock.nowMillis()
        samples.addLast(now to rssi)
        while (samples.isNotEmpty() && samples.first().first < now - 2 * WINDOW) samples.removeFirst()
    }

    @Synchronized
    fun trend(): Trend {
        val now = clock.nowMillis()
        val last = samples.lastOrNull() ?: return Trend.LOST
        if (now - last.first >= LOST_AFTER) return Trend.LOST
        val recent = samples.filter { it.first >= now - WINDOW }.map { it.second }
        val before = samples.filter { it.first in (now - 2 * WINDOW) until (now - WINDOW) }.map { it.second }
        if (recent.isEmpty() || before.isEmpty()) return Trend.STEADY
        val change = recent.average() - before.average()
        return when {
            change >= HYSTERESIS_DB -> Trend.WARMER
            change <= -HYSTERESIS_DB -> Trend.COLDER
            else -> Trend.STEADY
        }
    }

    private companion object {
        const val WINDOW = 3_000L
        const val LOST_AFTER = 5_000L
        const val HYSTERESIS_DB = 3.0
    }
}
