package fairylight.core.event

import fairylight.core.EventId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EventRulesTest {
    private val hour = 3_600_000L
    private val info = EventInfo(EventId(1), "Party", createdAtMillis = 100 * hour, expiresAtMillis = 110 * hour, version = 1, zones = listOf("Bar"))

    private fun team(version: Int, key: Byte, event: Int = 1) =
        TeamCode(info.copy(eventId = EventId(event), version = version), teamKey = byteArrayOf(key), signingKey = byteArrayOf(9), wristPrivateKey = byteArrayOf(8))

    @Test
    fun default_expiry_is_four_hours_after_the_end() {
        assertEquals(14 * hour, EventRules.defaultExpiry(10 * hour))
    }

    @Test
    fun clock_check_boundaries() {
        assertFalse(EventRules.clockLooksWrong(99 * hour, info))
        assertTrue(EventRules.clockLooksWrong(99 * hour - 1, info))
        assertFalse(EventRules.clockLooksWrong(110 * hour, info))
        assertTrue(EventRules.clockLooksWrong(110 * hour + 1, info))
    }

    @Test
    fun wipe_at_expiry() {
        assertFalse(EventRules.shouldWipe(110 * hour - 1, info, somethingOpen = false))
        assertTrue(EventRules.shouldWipe(110 * hour, info, somethingOpen = false))
    }

    @Test
    fun open_item_delays_wipe_by_at_most_an_hour() {
        assertFalse(EventRules.shouldWipe(110 * hour, info, somethingOpen = true))
        assertFalse(EventRules.shouldWipe(111 * hour - 1, info, somethingOpen = true))
        assertTrue(EventRules.shouldWipe(111 * hour, info, somethingOpen = true))
    }

    @Test
    fun rules_do_not_overflow_on_extreme_times() {
        val far = info.copy(expiresAtMillis = Long.MAX_VALUE)
        assertFalse(EventRules.shouldWipe(info.createdAtMillis, far, somethingOpen = true))
        assertFalse(EventRules.shouldWipe(info.createdAtMillis, far, somethingOpen = false))
        assertFalse(EventRules.clockLooksWrong(100 * hour, far))
    }

    @Test
    fun conflict_with_equal_team_keys_still_has_one_winner() {
        val a = TeamCode(info.copy(version = 2), teamKey = byteArrayOf(1), signingKey = byteArrayOf(1), wristPrivateKey = byteArrayOf(8))
        val b = TeamCode(info.copy(version = 2, zones = listOf("Bar", "Garden")), teamKey = byteArrayOf(1), signingKey = byteArrayOf(1), wristPrivateKey = byteArrayOf(8))
        val ab = EventRules.compareTeamCodes(a, b)
        val ba = EventRules.compareTeamCodes(b, a)
        val winnerAb = if (ab == TeamCodeDecision.CONFLICT_TAKE_SCANNED) b else a
        val winnerBa = if (ba == TeamCodeDecision.CONFLICT_TAKE_SCANNED) a else b
        assertEquals(winnerAb, winnerBa)
    }

    @Test
    fun team_code_decisions() {
        assertEquals(TeamCodeDecision.ACCEPT_NEWER, EventRules.compareTeamCodes(team(1, 1), team(2, 5)))
        assertEquals(TeamCodeDecision.REJECT_OLDER, EventRules.compareTeamCodes(team(2, 1), team(1, 5)))
        assertEquals(TeamCodeDecision.SAME, EventRules.compareTeamCodes(team(2, 1), team(2, 1)))
        assertEquals(TeamCodeDecision.OTHER_EVENT, EventRules.compareTeamCodes(team(2, 1), team(3, 1, event = 2)))
        val changedSigning = TeamCode(info.copy(version = 3), teamKey = byteArrayOf(5), signingKey = byteArrayOf(1), wristPrivateKey = byteArrayOf(8))
        assertEquals(TeamCodeDecision.KEYS_CHANGED, EventRules.compareTeamCodes(team(2, 1), changedSigning))
    }

    @Test
    fun conflicting_codes_have_one_deterministic_winner() {
        val a = team(2, 1)
        val b = team(2, 2)
        val ab = EventRules.compareTeamCodes(a, b)
        val ba = EventRules.compareTeamCodes(b, a)
        assertTrue(ab in setOf(TeamCodeDecision.CONFLICT_KEEP_CURRENT, TeamCodeDecision.CONFLICT_TAKE_SCANNED))
        val winnerAb = if (ab == TeamCodeDecision.CONFLICT_TAKE_SCANNED) b else a
        val winnerBa = if (ba == TeamCodeDecision.CONFLICT_TAKE_SCANNED) a else b
        assertEquals(winnerAb, winnerBa)
    }
}
