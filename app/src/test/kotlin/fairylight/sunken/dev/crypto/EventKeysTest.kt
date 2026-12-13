package fairylight.sunken.dev.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import fairylight.core.event.EntranceCode
import fairylight.core.event.TeamCode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EventKeysTest {
    @Test
    fun next_team_version_keeps_signing_and_wrist_keys_but_changes_team_key() {
        val v1 = EventKeys.newEvent(eventInfo())
        val v2 = EventKeys.nextTeamVersion(v1)
        assertEquals(2, v2.event.version)
        assertArrayEquals(v1.signingKey, v2.signingKey)
        assertArrayEquals(v1.wristPrivateKey, v2.wristPrivateKey)
        assertFalse(v1.teamKey.contentEquals(v2.teamKey))
    }

    @Test
    fun entrance_code_holds_public_keys_only() {
        val team = EventKeys.newEvent(eventInfo())
        val entrance = EventKeys.entranceFor(team)
        assertEquals(team.event, entrance.event)
        assertFalse(entrance.verifyKey.contentEquals(team.signingKey))
        assertFalse(entrance.wristKey.contentEquals(team.wristPrivateKey))
        assertArrayEquals(entrance.verifyKey, EventKeys.entranceFor(team).verifyKey)
        EventKeys.public(entrance.verifyKey)
        EventKeys.public(entrance.wristKey)
    }

    @Test
    fun usable_only_with_working_keys_of_the_right_type() {
        val team = EventKeys.newEvent(eventInfo())
        val entrance = EventKeys.entranceFor(team)
        assertTrue(EventKeys.isUsable(team))
        assertTrue(EventKeys.isUsable(entrance))
        assertFalse(EventKeys.isUsable(EntranceCode(entrance.event, byteArrayOf(1, 2, 3), entrance.wristKey)))
        assertFalse(EventKeys.isUsable(EntranceCode(entrance.event, team.signingKey, entrance.wristKey)))
        assertFalse(EventKeys.isUsable(EntranceCode(entrance.event, entrance.wristKey, entrance.verifyKey)))
        assertFalse(EventKeys.isUsable(TeamCode(team.event, team.teamKey, team.wristPrivateKey, team.signingKey)))
        assertFalse(EventKeys.isUsable(TeamCode(team.event, team.signingKey, team.signingKey, team.wristPrivateKey)))
        val random = kotlin.random.Random(1)
        repeat(200) {
            assertFalse(EventKeys.isUsable(EntranceCode(entrance.event, random.nextBytes(random.nextInt(1, 120)), entrance.wristKey)))
        }
    }
}
