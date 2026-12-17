package fairylight.core.ble

import fairylight.core.Fixtures
import fairylight.core.WireSamples
import kotlin.test.Test
import kotlin.test.assertEquals

/** Advertisement payloads, the event tag and the digest every nearby phone compares, fixed in resources/fixtures. */
class AdvertFixturesTest {
    private val current = Fixtures.load("current/adverts.txt")
    private val v010 = Fixtures.load("v0.1.0/adverts.txt")
    private val adverts = WireSamples.adverts.keys

    private fun encode(advert: Any): String = Fixtures.hex(
        when (advert) {
            is PresenceAdvert -> Adverts.encode(advert)
            is AlertAdvert -> Adverts.encode(advert)
            else -> error("not an advert: $advert")
        },
    )

    @Test
    fun every_current_advert_decodes_to_its_content() {
        val decoded = adverts.associateWith { Adverts.decode(Fixtures.hex(current.getValue(it))) }

        assertEquals(WireSamples.adverts, decoded)
    }

    @Test
    fun adverts_are_sent_byte_for_byte_as_fixed_and_as_v0_1_0_sent_them() {
        val written = WireSamples.adverts.mapValues { (_, advert) -> encode(advert) }

        assertEquals(current.filterKeys { it in adverts }, written)
        assertEquals(v010.filterKeys { it in adverts }, written)
    }

    @Test
    fun the_event_tag_is_the_one_v0_1_0_advertises() {
        val tag = eventTag(WireSamples.event.eventId).toString()

        assertEquals(current.getValue("event-tag"), tag)
        assertEquals(v010.getValue("event-tag"), tag)
    }

    @Test
    fun the_digest_of_held_messages_is_the_one_v0_1_0_advertises() {
        val digest = digestOf(WireSamples.syncIds).toString()

        assertEquals(current.getValue("digest"), digest)
        assertEquals(v010.getValue("digest"), digest)
    }
}
