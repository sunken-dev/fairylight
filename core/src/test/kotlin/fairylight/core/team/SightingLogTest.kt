package fairylight.core.team

import fairylight.core.MessageId
import fairylight.core.ZoneId
import fairylight.core.event.GuestIdentity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SightingLogTest {
    private fun entry(id: Long, who: String?, at: Long, zone: Int = 1) =
        SightingEntry(MessageId(id), who, ZoneId(zone), reporter = "Sam", atMillis = at)

    @Test
    fun newest_first_and_duplicates_once() {
        val log = SightingLog(GuestIdentity.NAME)
        log.add(entry(1, "Alex", at = 10))
        log.add(entry(2, "Kim", at = 20))
        log.add(entry(1, "Alex", at = 10))
        assertEquals(listOf(2L, 1L), log.entries.value.map { it.id.value })
    }

    @Test
    fun names_match_ignoring_case_and_spaces() {
        val log = SightingLog(GuestIdentity.NAME)
        val first = entry(1, "alex  b.", at = 10, zone = 3)
        val second = entry(2, "Alex B.", at = 20)
        log.add(first)
        log.add(second)
        assertEquals(listOf(first), log.history(second))
    }

    @Test
    fun wrist_numbers_match_exactly() {
        val log = SightingLog(GuestIdentity.WRIST_NUMBER)
        log.add(entry(1, "17", at = 10))
        log.add(entry(2, "170", at = 15))
        val latest = entry(3, "17", at = 20)
        log.add(latest)
        assertEquals(listOf(1L), log.history(latest).map { it.id.value })
    }

    @Test
    fun history_lists_only_earlier_sightings_newest_first() {
        val log = SightingLog(GuestIdentity.WRIST_NUMBER)
        listOf(entry(1, "5", 10), entry(2, "5", 20), entry(3, "5", 30)).forEach(log::add)
        val middle = log.entries.value.first { it.id == MessageId(2) }
        assertEquals(listOf(1L), log.history(middle).map { it.id.value })
        assertEquals(listOf(2L, 1L), log.history(log.entries.value.first()).map { it.id.value })
    }

    @Test
    fun unknown_people_have_no_history() {
        val log = SightingLog(GuestIdentity.NAME)
        log.add(entry(1, null, 10))
        log.add(entry(2, null, 20))
        assertTrue(log.history(log.entries.value.first()).isEmpty())
    }
}
