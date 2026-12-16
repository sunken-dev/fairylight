package fairylight.sunken.dev.service

import org.junit.Assert.assertEquals
import org.junit.Test

class FarewellTest {
    private var now = 10_000L
    private val farewell = Farewell { now }

    @Test
    fun nothing_to_wait_for_without_a_goodbye() {
        assertEquals(0L, farewell.remainingMillis())
    }

    @Test
    fun a_goodbye_keeps_the_radio_for_three_seconds() {
        farewell.start()
        assertEquals(3_000L, farewell.remainingMillis())
        now += 1_000
        assertEquals(2_000L, farewell.remainingMillis())
        now += 5_000
        assertEquals(0L, farewell.remainingMillis())
    }
}
