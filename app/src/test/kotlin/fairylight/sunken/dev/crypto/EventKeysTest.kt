package fairylight.sunken.dev.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    }
}
