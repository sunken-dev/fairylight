package fairylight.sunken.dev.ui.team

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.EventId
import fairylight.core.ZoneId
import fairylight.core.event.EventInfo
import fairylight.core.team.HeardLink
import fairylight.core.team.NetworkDevice
import fairylight.core.team.TeamMessage.DeviceRole
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
class NetworkScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val event = EventInfo(EventId(1), "Party", 0, 3_600_000, 1, listOf("Bar", "Garden", "Stage"))
    private val minute = 60_000L
    private val now = 100 * minute

    private fun device(member: Long, role: DeviceRole, zone: Int? = null, name: String? = null, at: Long = now, others: Int = 0, vararg heard: Pair<Long?, Int>) =
        NetworkDevice(member, member.toInt(), role, zone?.let(::ZoneId), name, others, at, heard.map { HeardLink(it.first?.toInt() ?: 999, it.second, it.first) })

    @Test
    fun without_any_report_it_says_so() {
        rule.setContent { FairylightTheme { NetworkScreen(event, emptyList(), now, onBack = {}, onSetUpBeacon = {}, onUseAsBeacon = {}, onChangeZone = { _, _ -> }) } }

        rule.onNodeWithText("No beacon or team phone has reported yet.").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp")
    fun the_overview_graph_comes_before_the_list_of_devices() {
        val devices = listOf(device(1, DeviceRole.ANCHOR, zone = 0, heard = arrayOf(2L to -60)), device(2, DeviceRole.TEAM, name = "Kim", heard = arrayOf(1L to -60)))
        rule.setContent { FairylightTheme { NetworkScreen(event, devices, now, onBack = {}, onSetUpBeacon = {}, onUseAsBeacon = {}, onChangeZone = { _, _ -> }) } }

        val graph = rule.onNodeWithContentDescription("Network graph", substring = true).fetchSemanticsNode().boundsInRoot
        val lowestKim = rule.onAllNodesWithText("Kim", substring = true, useUnmergedTree = true).fetchSemanticsNodes().maxOf { it.boundsInRoot.top }

        org.junit.Assert.assertTrue("graph $graph above Kim's card at $lowestKim", graph.bottom <= lowestKim)
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp")
    fun shows_who_hears_whom_and_flags_cut_off_and_silent_devices() {
        val devices = listOf(
            device(1, DeviceRole.ANCHOR, zone = 0, others = 12, heard = arrayOf(2L to -60)),
            device(2, DeviceRole.TEAM, name = "Kim", heard = arrayOf(1L to -85)),
            device(3, DeviceRole.ANCHOR, zone = 1, at = now - 20 * minute),
        )
        rule.setContent { FairylightTheme { NetworkScreen(event, devices, now, onBack = {}, onSetUpBeacon = {}, onUseAsBeacon = {}, onChangeZone = { _, _ -> }) } }
        rule.onNodeWithText("3 devices report").assertIsDisplayed()
        rule.onNodeWithText("Kim · strong").assertIsDisplayed()
        rule.onNodeWithText("Bar · weak").assertIsDisplayed()
        rule.onNodeWithText("Also hears 12 other phones").assertIsDisplayed()
        rule.onNode(hasText("Beacon · Garden") and hasText("Hears no other beacon or team phone.") and hasText("Gone silent. Check battery and Bluetooth.")).assertIsDisplayed()
        rule.onNodeWithText("1 device hears no other").assertIsDisplayed()
        rule.onNodeWithText("1 device has gone silent").assertIsDisplayed()
        rule.onNodeWithContentDescription("Network graph: 3 devices, 1 link").assertExists()
    }

    @Test
    fun the_graph_counts_devices_and_links_each_in_its_own_number() {
        val devices = listOf(device(1, DeviceRole.ANCHOR, zone = 0))

        rule.setContent { FairylightTheme { NetworkScreen(event, devices, now, onBack = {}, onSetUpBeacon = {}, onUseAsBeacon = {}, onChangeZone = { _, _ -> }) } }

        rule.onNodeWithContentDescription("Network graph: 1 device, 0 links").assertExists()
    }

    @Test
    fun each_pair_of_devices_is_one_link_with_the_better_signal() {
        val devices = listOf(
            device(1, DeviceRole.ANCHOR, zone = 0, heard = arrayOf(2L to -85, null to -50)),
            device(2, DeviceRole.TEAM, name = "Kim", heard = arrayOf(1L to -60)),
        )
        assertEquals(listOf(GraphEdge(1, 2, -60)), graphEdges(devices))
    }

    @Test
    fun a_device_is_silent_after_three_missed_heartbeats_and_its_links_count_as_broken() {
        val devices = listOf(
            device(1, DeviceRole.ANCHOR, at = now - 16 * minute, heard = arrayOf(2L to -60)),
            device(2, DeviceRole.TEAM, at = now - 17 * minute, heard = arrayOf(3L to -60)),
            device(3, DeviceRole.TEAM),
        )
        assertEquals(setOf(2L), silentMembers(devices, now, event))
        val edges = graphEdges(devices)
        assertEquals(listOf(true, true), edges.map { it.brokenBy(setOf(2L)) })
        assertEquals(listOf(false, false), edges.map { it.brokenBy(emptySet()) })
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp")
    fun beacons_and_team_phones_show_their_battery() {
        val devices = listOf(
            device(1, DeviceRole.ANCHOR, zone = 0).copy(battery = 15),
            device(2, DeviceRole.TEAM, name = "Kim").copy(battery = 80, charging = true),
        )
        rule.setContent { FairylightTheme { NetworkScreen(event, devices, now, onBack = {}, onSetUpBeacon = {}, onUseAsBeacon = {}, onChangeZone = { _, _ -> }) } }
        rule.onNodeWithContentDescription("Battery low, 15%", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("80% · charging", useUnmergedTree = true).assertExists()
        assertEquals("Bar · 15%", graphLabel(event, devices[0]) { "$it%" })
        assertEquals("Kim", graphLabel(event, device(3, DeviceRole.TEAM, name = "Kim")) { "$it%" })
    }

    @Test
    fun the_hint_names_the_events_interval() {
        rule.setContent { FairylightTheme { NetworkScreen(event.copy(heartbeatMinutes = 2), emptyList(), now, onBack = {}, onSetUpBeacon = {}, onUseAsBeacon = {}, onChangeZone = { _, _ -> }) } }
        rule.onNodeWithText("report every 2 min", substring = true).assertExists()
    }

    @Test
    fun with_ten_minutes_a_device_is_silent_only_after_three_missed_reports() {
        val ten = event.copy(heartbeatMinutes = 10)
        assertEquals(emptySet<Long>(), silentMembers(listOf(device(1, DeviceRole.ANCHOR, zone = 0, at = now - 31 * minute)), now, ten))
        assertEquals(setOf(1L), silentMembers(listOf(device(1, DeviceRole.ANCHOR, zone = 0, at = now - 32 * minute)), now, ten))
    }

    @Test
    fun a_device_is_silent_after_three_missed_intervals_of_the_event() {
        val quiet = listOf(device(1, DeviceRole.ANCHOR, zone = 0, at = now - 5 * 60_000))
        assertEquals(setOf(1L), silentMembers(quiet, now, event.copy(heartbeatMinutes = 1)))
        assertEquals(emptySet<Long>(), silentMembers(quiet, now, event))
    }

    @Test
    fun the_newest_reports_give_each_members_battery() {
        val devices = listOf(device(1, DeviceRole.ANCHOR, zone = 0).copy(battery = 15), device(2, DeviceRole.TEAM, name = "Kim"))
        assertEquals(mapOf(1L to fairylight.sunken.dev.team.BatteryLevel(15, charging = false)), batteriesOf(devices))
    }

    private fun showNetwork(onSetUpBeacon: () -> Unit = {}, onUseAsBeacon: (Int) -> Unit = {}, onChangeZone: (Long, Int) -> Unit = { _, _ -> }) {
        rule.setContent { FairylightTheme { NetworkScreen(event, listOf(device(1, DeviceRole.ANCHOR, zone = 0)), now, onBack = {}, onSetUpBeacon = onSetUpBeacon, onUseAsBeacon = onUseAsBeacon, onChangeZone = onChangeZone) } }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun both_beacon_actions_stand_above_the_devices() {
        showNetwork()

        rule.onNodeWithText("Beacons and network").assertIsDisplayed()
        val tops = listOf("Set up a beacon", "Use this phone as a beacon", "1 device reports").map { rule.onNodeWithText(it).assertIsDisplayed().getUnclippedBoundsInRoot().top }
        assertEquals(tops.sorted().distinct(), tops)
    }

    @Test
    fun setting_up_a_beacon_leads_to_its_page() {
        var opened = 0
        showNetwork(onSetUpBeacon = { opened++ })

        rule.onNodeWithText("Set up a beacon").performClick()

        assertEquals(1, opened)
    }

    @Test
    fun this_phone_becomes_a_beacon_once_its_zone_is_picked_and_leaving_the_event_is_confirmed() {
        val zones = mutableListOf<Int>()
        showNetwork(onUseAsBeacon = { zones += it })

        rule.onNodeWithText("Use this phone as a beacon").performClick()
        rule.onNodeWithText("Garden").performClick()
        rule.onNodeWithText("Leave the event?").assertIsDisplayed()
        rule.onNodeWithText("This phone becomes the beacon in Garden.", substring = true).assertIsDisplayed()
        assertEquals(emptyList<Int>(), zones)
        rule.onNodeWithText("Make it a beacon").performClick()

        assertEquals(listOf(1), zones)
        rule.onNodeWithText("Leave the event?").assertDoesNotExist()
    }

    @Test
    fun a_beacon_on_the_map_can_get_another_zone() {
        val moved = mutableListOf<Pair<Long, Int>>()
        showNetwork(onChangeZone = { beacon, zone -> moved += beacon to zone })

        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Change zone"))
        rule.onNodeWithText("Change zone").performClick()
        rule.onNodeWithText("Garden").performClick()

        assertEquals(listOf(1L to 1), moved)
    }

}
