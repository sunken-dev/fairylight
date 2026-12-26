package fairylight.core.event

import fairylight.core.Fixtures
import fairylight.core.ZoneId
import fairylight.core.WireSamples.entrance
import fairylight.core.WireSamples.event
import fairylight.core.WireSamples.strictEvent
import fairylight.core.WireSamples.team
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Event codes as printed on posters and shown at meeting points, fixed in resources/fixtures. */
class CodeFixturesTest {
    private val current = Fixtures.load("current/event-codes.txt")
    private val v010 = Fixtures.load("v0.1.0/event-codes.txt")
    private val v020 = Fixtures.load("v0.2.0/event-codes.txt")

    private val currentCodes: Map<String, DecodedCode> = mapOf(
        "entrance" to DecodedCode.Entrance(entrance(event)),
        "entrance-strict" to DecodedCode.Entrance(entrance(strictEvent)),
        "team" to DecodedCode.Team(team(event)),
        "team-strict" to DecodedCode.Team(team(strictEvent)),
        "team-heartbeat-2-minutes" to DecodedCode.Team(team(event.copy(heartbeatMinutes = 2))),
        "team-loud-alarms" to DecodedCode.Team(team(event.copy(loudAlarms = true))),
        "team-loud-alarms-heartbeat-7-minutes" to DecodedCode.Team(team(event.copy(loudAlarms = true, heartbeatMinutes = 7))),
        "entrance-help-point" to DecodedCode.Entrance(entrance(event.copy(helpPoint = ZoneId(0)))),
        "team-help-point" to DecodedCode.Team(team(event.copy(helpPoint = ZoneId(0)))),
        "team-help-point-loud-alarms-heartbeat-7-minutes" to DecodedCode.Team(team(event.copy(helpPoint = ZoneId(2), loudAlarms = true, heartbeatMinutes = 7))),
        "team-no-missing-persons" to DecodedCode.Team(team(event.copy(missingPersons = false))),
        "team-no-missing-persons-help-point" to DecodedCode.Team(team(event.copy(missingPersons = false, helpPoint = ZoneId(0)))),
        "team-no-missing-persons-loud-alarms-heartbeat-7-minutes" to DecodedCode.Team(team(event.copy(missingPersons = false, loudAlarms = true, heartbeatMinutes = 7))),
        "team-always-vibrate" to DecodedCode.Team(team(event.copy(alwaysVibrate = true))),
    )

    private fun encode(code: DecodedCode): String = when (code) {
        is DecodedCode.Entrance -> CodeFormat.encodeEntrance(code.code)
        is DecodedCode.Team -> CodeFormat.encodeTeam(code.code)
        is DecodedCode.Invalid -> error("not a code")
    }

    private fun formatOf(text: String): Int = Base64.getUrlDecoder().decode(text.substringAfter('#').substringAfter("FLT1:"))[0].toInt()

    @Test
    fun every_current_code_decodes_to_its_event_and_keys() {
        val decoded = current.mapValues { (_, text) -> CodeFormat.decode(text) }

        assertEquals(currentCodes, decoded)
    }

    @Test
    fun the_current_app_writes_every_code_byte_for_byte_as_fixed() {
        val written = currentCodes.mapValues { (_, code) -> encode(code) }

        assertEquals(current, written)
    }

    @Test
    fun guest_codes_have_a_format_of_their_own_and_team_codes_use_the_lowest_that_fits() {
        val formats = current.mapValues { (_, text) -> formatOf(text) }

        assertEquals(
            mapOf(
                "entrance" to 8, "entrance-strict" to 8, "team" to 3, "team-strict" to 3,
                "team-heartbeat-2-minutes" to 4, "team-loud-alarms" to 5, "team-loud-alarms-heartbeat-7-minutes" to 5,
                "entrance-help-point" to 8, "team-help-point" to 6, "team-help-point-loud-alarms-heartbeat-7-minutes" to 6,
                "team-no-missing-persons" to 7, "team-no-missing-persons-help-point" to 7, "team-no-missing-persons-loud-alarms-heartbeat-7-minutes" to 7,
                "team-always-vibrate" to 9,
            ),
            formats,
        )
    }

    @Test
    fun codes_written_by_v0_1_0_still_decode() {
        val decoded = v010.mapValues { (_, text) -> CodeFormat.decode(text) }

        assertEquals(
            mapOf(
                "entrance" to DecodedCode.Entrance(entrance(event)),
                "entrance-strict" to DecodedCode.Entrance(entrance(strictEvent)),
                "team" to DecodedCode.Team(team(event)),
                "team-strict" to DecodedCode.Team(team(strictEvent)),
            ),
            decoded,
        )
    }

    @Test
    fun codes_written_by_v0_2_0_still_decode_without_a_help_point() {
        val decoded = v020.mapValues { (_, text) -> CodeFormat.decode(text) }

        assertEquals(currentCodes.filterKeys { it in v020 }, decoded)
        assertTrue(decoded.values.all { (it as? DecodedCode.Team)?.code?.event?.missingPersons ?: true })
    }

    @Test
    fun team_codes_without_a_help_point_stay_byte_for_byte_what_v0_2_0_wrote() {
        val teamCodes = v020.filterKeys { it.startsWith("team") }
        val written = currentCodes.filterKeys { it in teamCodes }.mapValues { (_, code) -> encode(code) }

        assertEquals(teamCodes, written)
    }

    @Test
    fun what_only_the_team_needs_stays_out_of_guest_codes() {
        val written = CodeFormat.encodeEntrance(EntranceCode(event.copy(version = 9, createdAtMillis = 1, loudAlarms = true, heartbeatMinutes = 2), entrance(event).verifyKey, entrance(event).wristKey))

        assertEquals(current.getValue("entrance"), written)
    }

    @Test
    fun team_codes_with_the_usual_interval_and_no_loud_alarms_stay_what_v0_1_0_wrote() {
        val written = CodeFormat.encodeTeam(team(event))
        val strict = CodeFormat.encodeTeam(team(strictEvent))

        assertEquals(v010.getValue("team"), written)
        assertEquals(v010.getValue("team-strict"), strict)
    }

    @Test
    fun format_1_codes_mean_wrist_numbers_with_reporters_picking_the_zone_and_public_alerts() {
        val format1 = Fixtures.load("format-1/event-codes.txt")

        val decoded = format1.mapValues { (_, text) -> CodeFormat.decode(text) }

        assertEquals(mapOf("entrance" to DecodedCode.Entrance(entrance(event)), "team" to DecodedCode.Team(team(event))), decoded)
    }

    @Test
    fun format_2_codes_keep_their_guest_identity_with_reporters_picking_the_zone_and_public_alerts() {
        val format2 = Fixtures.load("format-2/event-codes.txt")

        val decoded = format2.mapValues { (_, text) -> CodeFormat.decode(text) }

        assertEquals(
            mapOf(
                "entrance" to DecodedCode.Entrance(entrance(event)),
                "entrance-by-name" to DecodedCode.Entrance(entrance(event.copy(identity = GuestIdentity.NAME))),
                "team" to DecodedCode.Team(team(event)),
            ),
            decoded,
        )
    }

    @Test
    fun a_format_6_guest_code_keeps_its_help_point() {
        val format6 = Fixtures.load("format-6/event-codes.txt")

        val decoded = format6.mapValues { (_, text) -> CodeFormat.decode(text) }

        assertEquals(mapOf("entrance-help-point" to DecodedCode.Entrance(entrance(event.copy(helpPoint = ZoneId(0))))), decoded)
    }
}
