package fairylight.core.ble

import fairylight.core.FakeClock
import fairylight.core.PeerId
import fairylight.core.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PeerTableTest {
    private val clock = FakeClock(1_000)
    private val table = PeerTable(clock)

    private fun anchor(peer: Int, zone: Int) = PresenceAdvert(PeerId(peer), 1, 0, false, anchorZone = ZoneId(zone))

    @Test
    fun strongest_recent_anchor_gives_the_zone() {
        table.heard(PeerId(1), rssi = -80, presence = anchor(1, zone = 0))
        table.heard(PeerId(2), rssi = -55, presence = anchor(2, zone = 2))
        table.heard(PeerId(3), rssi = -40, presence = PresenceAdvert(PeerId(3), 1, 0, false))
        assertEquals(ZoneId(2), table.strongestAnchor(maxAgeMillis = 30_000))
    }

    @Test
    fun anchors_not_heard_recently_do_not_count() {
        table.heard(PeerId(2), rssi = -55, presence = anchor(2, zone = 2))
        clock.advance(31_000)
        assertNull(table.strongestAnchor(maxAgeMillis = 30_000))
    }
}
