package fairylight.sunken.dev.crypto

import fairylight.core.event.EntranceCode
import fairylight.core.event.TeamCode
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class EventKeysTest {
    private val team = EventKeys.newEvent(eventInfo())
    private val entrance = EventKeys.entranceFor(team)

    @Test
    fun a_new_team_version_leaves_the_guest_code_as_it_was() {
        val before = fairylight.core.event.CodeFormat.encodeEntrance(EventKeys.entranceFor(team))

        val after = fairylight.core.event.CodeFormat.encodeEntrance(EventKeys.entranceFor(EventKeys.nextTeamVersion(team)))

        assertEquals(before, after)
    }

    @Test
    fun next_team_version_counts_up() {
        val next = EventKeys.nextTeamVersion(team)

        assertEquals(2, next.event.version)
    }

    @Test
    fun next_team_version_keeps_signing_and_wrist_keys() {
        val next = EventKeys.nextTeamVersion(team)

        assertArrayEquals(team.signingKey, next.signingKey)
        assertArrayEquals(team.wristPrivateKey, next.wristPrivateKey)
    }

    @Test
    fun next_team_version_changes_the_team_key() {
        val next = EventKeys.nextTeamVersion(team)

        assertFalse(team.teamKey.contentEquals(next.teamKey))
    }

    @Test
    fun entrance_code_is_for_the_same_event() {
        val derived = EventKeys.entranceFor(team)

        assertEquals(team.event.forGuests(), derived.event)
    }

    @Test
    fun entrance_code_holds_no_private_key() {
        val derived = EventKeys.entranceFor(team)

        assertFalse(derived.verifyKey.contentEquals(team.signingKey))
        assertFalse(derived.wristKey.contentEquals(team.wristPrivateKey))
    }

    @Test
    fun entrance_code_holds_public_keys_only() {
        val derived = EventKeys.entranceFor(team)

        EventKeys.public(derived.verifyKey)
        EventKeys.public(derived.wristKey)
    }

    @Test
    fun the_same_team_code_always_gives_the_same_entrance_code() {
        val again = EventKeys.entranceFor(team)

        assertArrayEquals(entrance.verifyKey, again.verifyKey)
    }

    @Test
    fun codes_with_working_keys_are_usable() {
        assertTrue(EventKeys.isUsable(team))
        assertTrue(EventKeys.isUsable(entrance))
    }

    @Test
    fun an_entrance_code_with_a_broken_key_is_not_usable() {
        val broken = EntranceCode(entrance.event, byteArrayOf(1, 2, 3), entrance.wristKey)

        assertFalse(EventKeys.isUsable(broken))
    }

    @Test
    fun an_entrance_code_with_a_private_key_is_not_usable() {
        val leaking = EntranceCode(entrance.event, team.signingKey, entrance.wristKey)

        assertFalse(EventKeys.isUsable(leaking))
    }

    @Test
    fun an_entrance_code_with_swapped_keys_is_not_usable() {
        val swapped = EntranceCode(entrance.event, entrance.wristKey, entrance.verifyKey)

        assertFalse(EventKeys.isUsable(swapped))
    }

    @Test
    fun a_team_code_with_swapped_signing_and_wrist_keys_is_not_usable() {
        val swapped = TeamCode(team.event, team.teamKey, team.wristPrivateKey, team.signingKey)

        assertFalse(EventKeys.isUsable(swapped))
    }

    @Test
    fun a_team_code_with_a_signing_key_as_team_key_is_not_usable() {
        val wrong = TeamCode(team.event, team.signingKey, team.signingKey, team.wristPrivateKey)

        assertFalse(EventKeys.isUsable(wrong))
    }

    @Test
    fun random_bytes_as_verify_key_are_never_usable() {
        val random = Random(1)

        val usable = List(200) { EntranceCode(entrance.event, random.nextBytes(random.nextInt(1, 120)), entrance.wristKey) }.filter(EventKeys::isUsable)

        assertEquals(emptyList<EntranceCode>(), usable)
    }
}
