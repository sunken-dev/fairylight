package fairylight.core.event

import fairylight.core.EventId
import fairylight.core.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class BeaconCodeTest {
    private fun bytes(size: Int, seed: Int) = ByteArray(size) { (it * 7 + seed).toByte() }
    private val keys = BeaconKeys(bytes(32, 1), bytes(32, 2))
    private val setup = BeaconSetup(
        eventId = EventId(123_456), name = "Kellerparty ✨", expiresAtMillis = 1_765_000_000_000, heartbeatMinutes = 3,
        zone = ZoneId(2), zoneName = "Dance floor", atWall = 1_764_000_000_000,
        verifyKey = bytes(44, 3), wristKey = bytes(36, 4), beacon = keys, pass = bytes(64, 5), signature = bytes(64, 6),
    )
    private val beacon = Beacon(setup, BeaconPrivateKeys(keys, bytes(32, 7), bytes(32, 8)))

    @Test
    fun the_printed_code_is_just_the_two_public_keys() {
        val text = BeaconCode.encode(keys)

        assertEquals("FLB2:".length + 86, text.length)
        assertEquals(keys, BeaconCode.decode(" $text\n"))
    }

    @Test
    fun other_texts_are_no_beacon_codes() {
        val good = BeaconCode.encode(keys)
        listOf("", "FLB2:", "FLB2:abc", good.dropLast(4), good + "AAAA", good.replace("FLB2:", "FLT1:"), "FLB2:" + "*".repeat(86), "FLB1:0000000000000001").forEach {
            assertNull(BeaconCode.decode(it), it)
        }
    }

    @Test
    fun the_id_follows_from_both_keys() {
        assertEquals(keys.id, BeaconKeys(bytes(32, 1), bytes(32, 2)).id)
        assertNotEquals(keys.id, BeaconKeys(bytes(32, 1), bytes(32, 9)).id)
        assertNotEquals(keys.id, BeaconKeys(bytes(32, 9), bytes(32, 2)).id)
        assertFailsWith<IllegalArgumentException> { BeaconKeys(bytes(31, 1), bytes(32, 2)) }
    }

    @Test
    fun a_setup_round_trips_and_everything_but_its_signature_is_signed() {
        assertEquals(setup, BeaconSetup.decode(setup.encode()))
        val moved = setup.copy(zone = ZoneId(1))
        assertEquals(false, setup.signedBytes().contentEquals(moved.signedBytes()))
        assertEquals(true, setup.signedBytes().contentEquals(setup.copy(signature = bytes(64, 9)).signedBytes()))
    }

    @Test
    fun a_setup_with_impossible_content_is_refused_and_never_throws() {
        listOf(
            setup.copy(name = " "), setup.copy(name = "x".repeat(61)), setup.copy(zoneName = ""), setup.copy(zoneName = "x".repeat(25)),
            setup.copy(heartbeatMinutes = 0), setup.copy(zone = ZoneId(32)), setup.copy(expiresAtMillis = 0),
        ).forEach { bad -> assertFailsWith<IllegalArgumentException>("$bad") { bad.encode() } }
        val good = setup.encode()
        good.indices.forEach { BeaconSetup.decode(good.copyOf(it)) }
        assertNull(BeaconSetup.decode(good + 0))
        assertNull(BeaconSetup.decode(good.copyOf(good.size - 1)))
        assertNull(BeaconSetup.decode(good.copyOf().also { it[0] = 9 }))
    }

    @Test
    fun the_largest_setup_fits_into_one_message() {
        val largest = setup.copy(name = "✨".repeat(60), zoneName = "✨".repeat(24)).encode()

        // Sealing adds 48 bytes, the envelope at most 33.
        assertEquals(true, largest.size + 48 + 33 <= fairylight.core.wire.EnvelopeCodec.MAX_BYTES, "${largest.size}")
    }

    @Test
    fun the_secret_setup_code_carries_setup_and_private_keys() {
        val text = BeaconCode.encodeSecret(beacon)

        assertEquals("FLBS:", text.take(5))
        assertEquals(beacon, BeaconCode.decodeSecret(text))
        assertNull(BeaconCode.decodeSecret(text.dropLast(4)))
        assertNull(BeaconCode.decodeSecret(BeaconCode.encode(keys)))
        assertNull(BeaconCode.decode(text))
    }

    @Test
    fun a_beacons_event_has_no_zone_list_and_nothing_only_the_team_knows() {
        assertEquals(EventInfo(EventId(123_456), "Kellerparty ✨", 0, 1_765_000_000_000, 1, emptyList(), publicAlerts = false, heartbeatMinutes = 3), setup.event)
    }

    @Test
    fun a_report_carries_the_pass_a_signature_and_the_message() {
        val report = BeaconReportContent(keys, bytes(64, 5), bytes(64, 6), bytes(20, 7))

        assertEquals(report, BeaconReportContent.decode(report.encode()))
        assertNull(BeaconReportContent.decode(report.encode().copyOf(191)))
    }
}
