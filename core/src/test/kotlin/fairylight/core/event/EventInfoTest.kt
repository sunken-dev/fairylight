package fairylight.core.event

import fairylight.core.EventId
import fairylight.core.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class EventInfoTest {
    private val event = EventInfo(EventId(7), "Party", 0, 1, 1, listOf("Garden", "Bar"))

    @Test
    fun the_help_point_name_is_the_zone_it_points_to() {
        assertEquals("Bar", event.copy(helpPoint = ZoneId(1)).helpPointName)
    }

    @Test
    fun there_is_no_help_point_name_without_a_help_point_or_for_a_zone_that_does_not_exist() {
        assertNull(event.helpPointName)
        assertNull(event.copy(helpPoint = ZoneId(5)).helpPointName)
    }
}
