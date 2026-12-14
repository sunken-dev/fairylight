package fairylight.core.team

import fairylight.core.EventId
import fairylight.core.event.EventInfo
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TeamTimeTest {
    private val hour = 3_600_000L
    private val event = EventInfo(EventId(1), "Party", createdAtMillis = 100 * hour, expiresAtMillis = 110 * hour, version = 1, zones = listOf("Bar"))

    @Test
    fun times_within_the_event_are_accepted() {
        assertTrue(TeamTime.plausible(105 * hour, event, nowWall = 105 * hour))
        assertTrue(TeamTime.plausible(100 * hour - hour, event, nowWall = 105 * hour))
    }

    @Test
    fun times_outside_the_event_or_in_the_future_are_refused() {
        assertFalse(TeamTime.plausible(100 * hour - hour - 1, event, nowWall = 105 * hour))
        assertFalse(TeamTime.plausible(110 * hour + hour + 1, event, nowWall = 112 * hour))
        assertFalse(TeamTime.plausible(105 * hour + 11 * 60_000, event, nowWall = 105 * hour))
    }
}
