package fairylight.sunken.dev.wifi

import fairylight.core.aware.AwareFrames
import org.junit.Assert.assertEquals
import org.junit.Test

class AwareMessageBytesTest {
    @Test
    fun messages_are_as_large_as_aware_reports_up_to_255_bytes() {
        assertEquals(AwareFrames.HEADER + 1, awareMessageBytes(AwareFrames.HEADER + 1))
        assertEquals(200, awareMessageBytes(200))
        assertEquals(255, awareMessageBytes(255))
        assertEquals(255, awareMessageBytes(1_024))
    }

    @Test
    fun a_size_aware_does_not_report_or_that_leaves_no_room_for_data_counts_as_255_bytes() {
        assertEquals(255, awareMessageBytes(null))
        assertEquals(255, awareMessageBytes(0))
        assertEquals(255, awareMessageBytes(AwareFrames.HEADER))
    }
}
