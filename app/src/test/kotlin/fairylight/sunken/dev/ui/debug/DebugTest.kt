package fairylight.sunken.dev.ui.debug

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.AlertReply
import fairylight.core.Envelope
import fairylight.core.EventId
import fairylight.core.GuestAlert
import fairylight.core.GuestCancel
import fairylight.core.MessageId
import fairylight.core.PeerId
import fairylight.core.PublicAlert
import fairylight.core.PublicAlertWithdrawal
import fairylight.core.ReplyKind
import fairylight.core.TeamHeartbeat
import fairylight.core.TeamPayload
import fairylight.core.WristNumber
import fairylight.core.ble.Trend
import fairylight.sunken.dev.ui.theme.FairylightTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DebugTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun seven_quick_taps_open_debug() {
        var now = 0L
        val counter = TapCounter(now = { now })
        repeat(6) {
            assertFalse(counter.tap())
            now += 500
        }
        assertTrue(counter.tap())
    }

    @Test
    fun a_pause_resets_the_count() {
        var now = 0L
        val counter = TapCounter(now = { now })
        repeat(5) { counter.tap() }
        now += 3_001
        repeat(6) { assertFalse(counter.tap()) }
        assertTrue(counter.tap())
    }

    @Test
    fun peers_are_sorted_by_signal_and_show_last_sync() {
        val rows = peerRows(
            peers = setOf(PeerId(1), PeerId(2)),
            rssi = { if (it == PeerId(1)) -80 else -50 },
            lastSync = mapOf(PeerId(1) to 1_000L),
            now = 61_000L,
        )
        assertEquals(listOf(PeerId(2), PeerId(1)), rows.map { it.peer })
        assertEquals(60L, rows[1].secondsSinceSync)
        assertEquals(null, rows[0].secondsSinceSync)
    }

    @Test
    fun a_part_of_the_state_shows_its_heading_and_a_line_per_value() {
        val section = DebugSection(DebugTopic.WIFI, listOf(DebugLine("state", "running"), DebugLine("frames received", "9")))
        rule.setContent { FairylightTheme { SectionBlock(section) } }

        rule.onNode(hasText("Wi-Fi Aware") and hasText("state: running") and hasText("frames received: 9") and isHeading()).assertIsDisplayed()
    }

    private val sampleUi = DebugUi(
        sections = debugSections(DebugSample.facts(DebugSample.guest)),
        peers = listOf(PeerRow(PeerId(0x2a), rssi = -61, secondsSinceSync = 12)),
        messages = listOf(MessageRow("GuestAlert", 5, origin = 0x12345678, hops = 1)),
        meterPeer = PeerId(0x2a),
        trend = Trend.WARMER,
    )

    private fun showAll(ui: DebugUi, sharing: Boolean = false) = rule.setContent {
        FairylightTheme { Box(Modifier.requiredHeight(6_000.dp)) { DebugContent(ui, onFollow = {}, sharing = sharing, onShare = {}) } }
    }

    private fun top(text: String) = rule.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.top

    @Test
    fun the_live_tools_come_before_the_technical_state() {
        showAll(sampleUi)

        val order = listOf("Devices in range", "Meter for 002a", "Last messages", "This phone", "Alarm").map(::top)
        assertEquals(order.sorted(), order)
    }

    @Test
    fun empty_lists_say_that_nothing_is_there_yet() {
        showAll(sampleUi.copy(peers = emptyList(), messages = emptyList(), meterPeer = null))

        rule.onNodeWithText("No Fairylight device heard in the last 30 seconds.").assertExists()
        rule.onNodeWithText("No message received since the app started.").assertExists()
    }

    @Test
    fun held_sideways_the_technical_state_is_beside_the_live_tools() {
        rule.setContent {
            FairylightTheme { Box(Modifier.requiredSize(900.dp, 400.dp)) { DebugContent(sampleUi, onFollow = {}, sharing = false, onShare = {}) } }
        }

        val live = rule.onNodeWithText("Devices in range").fetchSemanticsNode().boundsInRoot
        val technical = rule.onNodeWithText("This phone").fetchSemanticsNode().boundsInRoot
        assertTrue(technical.left >= live.right)
        assertTrue(technical.top < live.bottom)
    }

    @Test
    fun nothing_shows_before_the_first_read() {
        showAll(DebugUi())

        rule.onNodeWithText("Devices in range").assertDoesNotExist()
    }

    @Test
    fun the_last_messages_are_one_item_for_talkback() {
        showAll(sampleUi)

        rule.onNode(hasText("Last messages") and hasText("GuestAlert · 5s · from 5678 · hops 1")).assertExists()
    }

    @Test
    fun the_share_button_waits_while_a_report_is_being_shared() {
        showAll(sampleUi, sharing = true)

        rule.onNodeWithText("Share report").assertIsNotEnabled()
    }

    @Test
    fun a_phone_in_range_shows_only_a_short_id() {
        rule.setContent { FairylightTheme { PeerItem(PeerRow(PeerId(0x1234abcd), rssi = -61, secondsSinceSync = null), onFollow = {}) } }

        rule.onNodeWithText("Device abcd").assertIsDisplayed()
        rule.onNodeWithText("1234abcd", substring = true).assertDoesNotExist()
    }

    @Test
    fun a_message_shows_only_the_short_id_of_its_origin() {
        assertEquals("TeamPayload · 7s · from abcd · hops 2", MessageRow("TeamPayload", ageSeconds = 7, origin = 0x1234abcd, hops = 2).line())
    }

    private val everyBody = listOf(
        GuestAlert(null),
        GuestCancel(MessageId(1), ByteArray(16)),
        AlertReply(MessageId(1), ReplyKind.COMING, ByteArray(64)),
        TeamPayload(1, byteArrayOf(1)),
        TeamHeartbeat(1, byteArrayOf(1)),
        fairylight.core.BeaconReport(true, byteArrayOf(1)),
        fairylight.core.BeaconSetupMessage(1, byteArrayOf(1)),
        PublicAlert(0, "Bar closes at 2", ByteArray(64)),
        PublicAlertWithdrawal(MessageId(1), ByteArray(64)),
        WristNumber(MessageId(1), byteArrayOf(1)),
    )

    private fun rowsOn(teamPhone: Boolean) =
        everyBody.map { messageRowOf(Envelope(MessageId(9), EventId(1), PeerId(0x1234abcd), 2, 7_000, it), ageSeconds = 7, teamPhone = teamPhone) }

    @Test
    fun a_guest_phone_sees_every_team_only_message_as_a_team_message() {
        val lines = rowsOn(teamPhone = false).map { it.line() }

        listOf("TeamPayload", "TeamHeartbeat", "WristNumber", "BeaconReport", "BeaconSetupMessage").forEach { teamType ->
            assertTrue(lines.toString(), lines.none { teamType in it })
        }
        assertEquals(5, lines.count { it.startsWith("team message · ") })
        assertEquals("team message · 7s · from abcd · hops 2", lines[3])
        assertTrue(lines.toString(), listOf("GuestAlert", "GuestCancel", "AlertReply", "PublicAlert", "PublicAlertWithdrawal").all { type -> lines.any { it.startsWith("$type · ") } })
    }

    @Test
    fun a_team_phone_sees_the_type_of_every_message() {
        assertEquals(
            listOf("GuestAlert", "GuestCancel", "AlertReply", "TeamPayload", "TeamHeartbeat", "BeaconReport", "BeaconSetupMessage", "PublicAlert", "PublicAlertWithdrawal", "WristNumber"),
            rowsOn(teamPhone = true).map { it.type },
        )
    }

    @Test
    fun meter_card_says_the_trend_in_words() {
        val texts = mapOf(
            Trend.WARMER to "Warmer, getting closer",
            Trend.COLDER to "Colder, moving away",
            Trend.STEADY to "Same distance",
            Trend.LOST to "Signal lost",
        )
        var trend by mutableStateOf(Trend.WARMER)
        rule.setContent { FairylightTheme { MeterCard(trend = trend, rssi = -60) } }
        texts.forEach { (t, text) ->
            trend = t
            rule.waitForIdle()
            rule.onNodeWithText(text).assertIsDisplayed()
        }
    }

    @Test
    fun a_phone_in_range_is_described_in_words() {
        rule.setContent {
            FairylightTheme {
                androidx.compose.foundation.layout.Column {
                    PeerItem(PeerRow(PeerId(0x2a), rssi = -61, secondsSinceSync = 12), onFollow = {})
                    PeerItem(PeerRow(PeerId(1), rssi = null, secondsSinceSync = null), onFollow = {})
                }
            }
        }

        rule.onNodeWithText("Device 002a").assertIsDisplayed()
        rule.onNodeWithText("-61 dBm · synced 12 seconds ago").assertIsDisplayed()
        rule.onNodeWithText("? dBm · never synced").assertIsDisplayed()
    }
}
