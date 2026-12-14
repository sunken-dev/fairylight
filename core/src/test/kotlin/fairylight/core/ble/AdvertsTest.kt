package fairylight.core.ble

import fairylight.core.EventId
import fairylight.core.MessageId
import fairylight.core.PeerId
import fairylight.core.ZoneId
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class AdvertsTest {
    @Test
    fun presence_round_trip_is_13_bytes() {
        val p = PresenceAdvert(PeerId(-5), eventTag = 1234, digest = -99, ownAlertOpen = true)
        val bytes = Adverts.encode(p)
        assertEquals(13, bytes.size)
        assertEquals(p, Adverts.decode(bytes))
    }

    @Test
    fun anchor_zone_round_trips_in_the_presence_advert() {
        val anchor = PresenceAdvert(PeerId(7), eventTag = 1, digest = 2, ownAlertOpen = false, anchorZone = ZoneId(4))
        assertEquals(anchor, Adverts.decode(Adverts.encode(anchor)))
        val plain = PresenceAdvert(PeerId(7), eventTag = 1, digest = 2, ownAlertOpen = false)
        assertEquals(plain, Adverts.decode(Adverts.encode(plain)))
    }

    @Test
    fun alert_round_trip_is_13_bytes() {
        listOf(ZoneId(3), null).forEach { zone ->
            val a = AlertAdvert(MessageId(Long.MIN_VALUE + 7), zone, hops = 4, eventTag = -2)
            val bytes = Adverts.encode(a)
            assertEquals(13, bytes.size)
            assertEquals(a, Adverts.decode(bytes))
        }
    }

    @Test
    fun foreign_or_wrong_size_payloads_are_ignored() {
        assertNull(Adverts.decode(ByteArray(12)))
        assertNull(Adverts.decode(ByteArray(14)))
        assertNull(Adverts.decode(ByteArray(13) { 9 }))
        val random = Random(1)
        repeat(5_000) { Adverts.decode(random.nextBytes(random.nextInt(0, 30))) }
    }

    @Test
    fun event_tag_is_zero_only_without_event() {
        assertEquals(0, eventTag(null).toInt())
        assertNotEquals(0, eventTag(EventId(0)).toInt())
        assertNotEquals(0, eventTag(EventId(65_536)).toInt())
    }

    @Test
    fun digest_is_order_independent_and_sensitive() {
        val a = listOf(MessageId(1), MessageId(2), MessageId(3))
        assertEquals(digestOf(a), digestOf(a.reversed()))
        assertNotEquals(digestOf(a), digestOf(a + MessageId(4)))
        assertNotEquals(digestOf(emptyList()), digestOf(a))
    }
}
