package fairylight.core.event

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BeaconCodeTest {
    @Test
    fun round_trips_any_id() {
        listOf(0L, 1L, -1L, Long.MAX_VALUE, Long.MIN_VALUE, 0x1234_5678_9ABC_DEF0L).forEach {
            assertEquals(it, BeaconCode.decode(BeaconCode.encode(it)))
        }
    }

    @Test
    fun other_texts_are_no_beacon_codes() {
        listOf("", "FLB1:", "FLB1:123", "FLB1:zzzzzzzzzzzzzzzz", "FLT1:0000000000000000", "https://fairylight.sunken.dev/e#abc", "FLB1:00000000000000000").forEach {
            assertNull(BeaconCode.decode(it), it)
        }
    }
}
