package fairylight.core.team

import fairylight.core.MessageId
import fairylight.core.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TeamCodecTest {
    @Test
    fun sighting_round_trips() {
        val sighting = TeamMessage.Sighting(MessageId(77), who = "Alex B. ✨", zone = ZoneId(3), reporter = "Sam")
        assertEquals(sighting, TeamCodec.decode(TeamCodec.encode(sighting)))
    }

    @Test
    fun unknown_person_round_trips() {
        val sighting = TeamMessage.Sighting(MessageId(78), who = null, zone = ZoneId(0), reporter = "Sam")
        assertEquals(sighting, TeamCodec.decode(TeamCodec.encode(sighting)))
    }

    @Test
    fun resolved_round_trips() {
        val resolved = TeamMessage.AlertResolved(MessageId(-42), by = "Kim")
        assertEquals(resolved, TeamCodec.decode(TeamCodec.encode(resolved)))
    }

    @Test
    fun malformed_input_is_null_and_never_throws() {
        val bytes = TeamCodec.encode(TeamMessage.Sighting(MessageId(1), "12", ZoneId(1), "Sam"))
        for (len in 0 until bytes.size) assertNull(TeamCodec.decode(bytes.copyOf(len)), "length $len")
        assertNull(TeamCodec.decode(byteArrayOf(99)))
        assertNull(TeamCodec.decode(bytes + byteArrayOf(0)))
        val random = kotlin.random.Random(7)
        repeat(2_000) { TeamCodec.decode(random.nextBytes(random.nextInt(0, 80))) }
    }

    @Test
    fun reporter_names_with_pronouns_fit() {
        val sighting = TeamMessage.Sighting(MessageId(5), "12", ZoneId(1), "Alexandra Kim (they/them)")
        assertEquals(sighting, TeamCodec.decode(TeamCodec.encode(sighting)))
    }

    @Test
    fun overlong_or_empty_texts_are_rejected() {
        assertNull(TeamCodec.encodeOrNull(TeamMessage.Sighting(MessageId(1), "x".repeat(41), ZoneId(1), "Sam")))
        assertNull(TeamCodec.encodeOrNull(TeamMessage.Sighting(MessageId(1), "12", ZoneId(1), "")))
        assertNull(TeamCodec.encodeOrNull(TeamMessage.Sighting(MessageId(1), "12", ZoneId(1), "y".repeat(41))))
    }
}
