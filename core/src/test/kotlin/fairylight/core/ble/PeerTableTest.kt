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
        assertEquals(ZoneId(2), table.strongestAnchor(maxAgeMillis = 30_000, eventTag = 1))
    }

    @Test
    fun anchors_of_other_events_do_not_count() {
        table.heard(PeerId(1), rssi = -40, presence = PresenceAdvert(PeerId(1), eventTag = 9, digest = 0, ownAlertOpen = false, anchorZone = ZoneId(5)))
        table.heard(PeerId(2), rssi = -70, presence = anchor(2, zone = 2))
        assertEquals(ZoneId(2), table.strongestAnchor(maxAgeMillis = 30_000, eventTag = 1))
    }

    @Test
    fun phones_with_an_open_call_are_known() {
        table.heard(PeerId(1), rssi = -40, presence = PresenceAdvert(PeerId(1), 1, 0, ownAlertOpen = true))
        table.heard(PeerId(2), rssi = -40, presence = PresenceAdvert(PeerId(2), 1, 0, ownAlertOpen = false))
        table.heard(PeerId(3), rssi = -40, presence = PresenceAdvert(PeerId(3), eventTag = 9, digest = 0, ownAlertOpen = true))
        assertEquals(setOf(PeerId(1)), table.openAlertPeers(eventTag = 1))
    }

    @Test
    fun new_and_silent_peers_change_the_published_set() {
        table.heard(PeerId(1), rssi = -60, presence = null)
        clock.advance(MeshTiming.PEER_TIMEOUT_MILLIS - 1)
        table.heard(PeerId(2), rssi = -60, presence = null)
        assertEquals(setOf(PeerId(1), PeerId(2)), table.peers.value)

        clock.advance(1)
        table.tick()

        assertEquals(setOf(PeerId(2)), table.peers.value)
    }

    @Test
    fun anchors_not_heard_recently_do_not_count() {
        table.heard(PeerId(2), rssi = -55, presence = anchor(2, zone = 2))
        clock.advance(31_000)
        assertNull(table.strongestAnchor(maxAgeMillis = 30_000, eventTag = 1))
    }

    @Test
    fun the_anchors_of_this_event_are_known() {
        table.heard(PeerId(1), rssi = -40, presence = anchor(1, zone = 0))
        table.heard(PeerId(2), rssi = -40, presence = PresenceAdvert(PeerId(2), 1, 0, false))
        table.heard(PeerId(3), rssi = -40, presence = PresenceAdvert(PeerId(3), eventTag = 9, digest = 0, ownAlertOpen = false, anchorZone = ZoneId(0)))
        assertEquals(setOf(PeerId(1)), table.anchors(eventTag = 1))
    }
}
