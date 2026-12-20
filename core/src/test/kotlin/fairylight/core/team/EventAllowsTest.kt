package fairylight.core.team

import fairylight.core.EventId
import fairylight.core.MessageId
import fairylight.core.ZoneId
import fairylight.core.event.EventInfo
import kotlin.test.Test
import kotlin.test.assertEquals

class EventAllowsTest {
    private val event = EventInfo(EventId(1), "Party", 1_000, 2_000, 1, listOf("Bar"))
    private val missing = TeamMessage.Missing(MessageId(1), 1_500, "17", "", "Kim")
    private val found = TeamMessage.Found(MessageId(1), 1_500, "Sam")
    private val others = listOf(
        TeamMessage.Sighting(MessageId(2), 1_500, "17", ZoneId(0), "Kim"),
        TeamMessage.Broadcast(MessageId(3), 1_500, "Hi", "Kim"),
        TeamMessage.AlertResolved(MessageId(4), 1_500, "Kim"),
    )

    @Test
    fun every_message_is_allowed_while_missing_persons_are_on() {
        assertEquals(true, (others + missing + found).all(event::allows))
    }

    @Test
    fun only_missing_persons_and_their_finds_are_left_out_while_they_are_off() {
        val off = event.copy(missingPersons = false)

        assertEquals(listOf(false, false), listOf(missing, found).map(off::allows))
        assertEquals(true, others.all(off::allows))
    }
}
