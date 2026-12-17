package fairylight.core.ble

import fairylight.core.Fixtures
import fairylight.core.WireSamples
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** One sync exchange as it goes over GATT, fixed in resources/fixtures. */
class SyncFixturesTest {
    private val fixed = Fixtures.load("current/sync.txt")
    private val responseEnvelopes = listOf("guest-alert", "alert-reply", "guest-cancel").map(WireSamples.envelopes::getValue)
    private val frames = fixed.filterKeys { it.startsWith("response-frame-") }.toSortedMap().values.map(Fixtures::hex)

    @Test
    fun a_request_is_written_byte_for_byte_as_fixed() {
        val request = SyncProtocol.request(WireSamples.syncIds, WireSamples.SYNC_SALT)

        assertEquals(fixed.getValue("request"), Fixtures.hex(request))
    }

    @Test
    fun the_fixed_request_holds_every_id_it_was_made_of() {
        val filter = assertNotNull(SyncProtocol.parseRequest(Fixtures.hex(fixed.getValue("request"))))

        assertTrue(WireSamples.syncIds.all(filter::mightHold))
    }

    @Test
    fun a_response_is_written_byte_for_byte_as_fixed() {
        val response = SyncProtocol.response(responseEnvelopes)

        assertEquals(fixed.getValue("response"), Fixtures.hex(response))
    }

    @Test
    fun the_fixed_response_decodes_to_its_envelopes() {
        val envelopes = SyncProtocol.parseResponse(Fixtures.hex(fixed.getValue("response")))

        assertEquals(responseEnvelopes, envelopes)
    }

    @Test
    fun a_response_is_split_into_frames_byte_for_byte_as_fixed() {
        val split = Framing.split(Fixtures.hex(fixed.getValue("response")), 100)

        assertEquals(frames.map(Fixtures::hex), split.map(Fixtures::hex))
    }

    @Test
    fun the_fixed_frames_reassemble_into_the_response() {
        val reassembler = Framing.Reassembler(MeshTiming.SYNC_MAX_RESPONSE_BYTES)

        val payload = frames.map(reassembler::add).last()

        assertEquals(fixed.getValue("response"), payload?.let(Fixtures::hex))
    }
}
