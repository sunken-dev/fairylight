package fairylight.core.wire

import fairylight.core.Fixtures
import fairylight.core.WireSamples
import kotlin.test.Test
import kotlin.test.assertEquals

/** Envelopes as they travel between phones, fixed in resources/fixtures. */
class EnvelopeFixturesTest {
    private val current = Fixtures.load("current/envelopes.txt")
    private val v010 = Fixtures.load("v0.1.0/envelopes.txt")

    @Test
    fun every_current_envelope_decodes_to_its_message() {
        val decoded = current.mapValues { (_, hex) -> EnvelopeCodec.decode(Fixtures.hex(hex)) }

        assertEquals(WireSamples.envelopes, decoded)
    }

    @Test
    fun the_current_app_writes_every_envelope_byte_for_byte_as_fixed() {
        val written = WireSamples.envelopes.mapValues { (_, env) -> Fixtures.hex(EnvelopeCodec.encode(env)) }

        assertEquals(current, written)
    }

    @Test
    fun envelopes_of_v0_1_0_still_decode() {
        val decoded = v010.mapValues { (_, hex) -> EnvelopeCodec.decode(Fixtures.hex(hex)) }

        assertEquals(WireSamples.envelopes.filterKeys { it in v010 }, decoded)
    }

    @Test
    fun every_kind_v0_1_0_knows_is_sent_byte_for_byte_as_v0_1_0_sent_it() {
        val written = v010.keys.associateWith { Fixtures.hex(EnvelopeCodec.encode(WireSamples.envelopes.getValue(it))) }

        assertEquals(v010, written)
    }
}
