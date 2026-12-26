package fairylight.core.team

import fairylight.core.Fixtures
import fairylight.core.WireSamples
import kotlin.test.Test
import kotlin.test.assertEquals

/** Team messages as sealed inside team envelopes, fixed in resources/fixtures. */
class TeamMessageFixturesTest {
    private val current = Fixtures.load("current/team-messages.txt")
    private val v010 = Fixtures.load("v0.1.0/team-messages.txt")

    /** Kinds v0.1.0 did not know at all: the off-duty status and chat replies, edits, deletes, reactions and pins. */
    private val unknownToV010 = setOf(
        "status-off-duty", "broadcast-reply", "broadcast-edit", "broadcast-delete",
        "broadcast-reaction", "broadcast-reaction-taken-back", "broadcast-pin", "broadcast-unpin",
    )

    /** v0.1.0 gave a beacon its zone in a team message; beacons have no team key to read one, they get a BeaconSetup. */
    private val droppedSinceV010 = setOf("beacon-zone")

    /** Heartbeats carry the battery since v0.2.0; v0.1.0 wrote them without. */
    private val newerThanV010 = setOf("neighbors", "neighbors-without-battery") + unknownToV010

    @Test
    fun every_current_team_message_decodes_to_its_content() {
        val decoded = current.mapValues { (_, hex) -> TeamCodec.decode(Fixtures.hex(hex)) }

        assertEquals(WireSamples.teamMessages, decoded)
    }

    @Test
    fun the_current_app_writes_every_team_message_byte_for_byte_as_fixed() {
        val written = WireSamples.teamMessages.mapValues { (_, message) -> Fixtures.hex(TeamCodec.encode(message)) }

        assertEquals(current, written)
    }

    @Test
    fun team_messages_of_v0_1_0_still_decode_and_its_heartbeats_without_battery() {
        val decoded = v010.mapValues { (_, hex) -> TeamCodec.decode(Fixtures.hex(hex)) }

        val withoutBattery = (WireSamples.teamMessages.getValue("neighbors") as TeamMessage.Neighbors).copy(battery = null, charging = false)
        assertEquals(WireSamples.teamMessages - unknownToV010 + ("neighbors" to withoutBattery) + droppedSinceV010.associateWith { null }, decoded)
    }

    @Test
    fun every_other_kind_v0_1_0_knows_is_written_byte_for_byte_as_v0_1_0_wrote_it() {
        val kinds = v010.keys - newerThanV010 - droppedSinceV010

        val written = kinds.associateWith { Fixtures.hex(TeamCodec.encode(WireSamples.teamMessages.getValue(it))) }

        assertEquals(v010 - newerThanV010 - droppedSinceV010, written)
    }
}
