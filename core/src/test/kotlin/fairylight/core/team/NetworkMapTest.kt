package fairylight.core.team

import fairylight.core.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NetworkMapTest {
    private val map = NetworkMap()

    private fun report(member: Long, peer: Int, at: Long, vararg heard: Pair<Int, Int>, role: TeamMessage.DeviceRole = TeamMessage.DeviceRole.ANCHOR) =
        TeamMessage.Neighbors(member, at, peer, role, zone = ZoneId(member.toInt()), name = null, othersInRange = 3, heard = heard.map { TeamMessage.Heard(it.first, it.second) })

    @Test
    fun the_newest_report_of_each_device_wins() {
        map.onReport(report(1, peer = 10, at = 200, 20 to -60))
        map.onReport(report(1, peer = 10, at = 100))
        assertEquals(1, map.devices.value.single().heard.size)
        assertEquals(200, map.devices.value.single().atWall)
    }

    @Test
    fun heard_peers_are_resolved_to_the_devices_that_reported_them() {
        map.onReport(report(1, peer = 10, at = 100, 20 to -60, 99 to -70))
        map.onReport(report(2, peer = 20, at = 100, 10 to -58))
        val first = map.devices.value.single { it.member == 1L }
        assertEquals(2L, first.heard.single { it.peer == 20 }.member)
        assertNull(first.heard.single { it.peer == 99 }.member)
    }

    @Test
    fun a_restarted_device_is_found_under_its_new_radio_id() {
        map.onReport(report(1, peer = 10, at = 100))
        map.onReport(report(1, peer = 11, at = 200))
        assertEquals(setOf(11), map.knownPeers())
    }

    @Test
    fun the_map_stays_bounded() {
        repeat(NetworkMap.MAX_DEVICES + 10) { map.onReport(report(it.toLong(), peer = it, at = 100L + it)) }
        assertEquals(NetworkMap.MAX_DEVICES, map.devices.value.size)
        assertTrue(map.devices.value.none { it.member < 10 }, "the oldest reports go first")
    }

    @Test
    fun the_newest_report_carries_the_battery() {
        map.onReport(report(1, peer = 10, at = 100).copy(battery = 80))
        map.onReport(report(1, peer = 10, at = 200).copy(battery = 15, charging = true))
        assertEquals(15, map.devices.value.single().battery)
        assertTrue(map.devices.value.single().charging)
    }
}
