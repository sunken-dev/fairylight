package fairylight.sunken.dev.ui.debug

import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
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
import fairylight.core.aware.AwareStats
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.util.ReflectionHelpers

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
    fun the_debug_screen_shows_the_wifi_line() {
        rule.setContent {
            FairylightTheme {
                WifiLine("running", AwareStats(running = true, neighbours = 2, framesSent = 15, framesFailed = 3, pullsFailed = 1, transfersDropped = 4))
            }
        }
        rule.onNodeWithText("wifi: running · neighbours 2 · sent 15 · failed 3 · pulls failed 1 · dropped 4").assertIsDisplayed()
    }

    @Test
    fun the_device_line_lists_the_nearby_wifi_permission_where_wifi_aware_exists() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val imageSdk = Build.VERSION.SDK_INT
        try {
            ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", Build.VERSION_CODES.TIRAMISU)
            shadowOf(context.packageManager).setSystemFeature(PackageManager.FEATURE_WIFI_AWARE, true)

            assertTrue(deviceInfo(context), "NEARBY_WIFI_DEVICES=" in deviceInfo(context))
        } finally {
            ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", imageSdk)
        }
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
        PublicAlert(0, "Bar closes at 2", ByteArray(64)),
        PublicAlertWithdrawal(MessageId(1), ByteArray(64)),
        WristNumber(MessageId(1), byteArrayOf(1)),
    )

    private fun rowsOn(teamPhone: Boolean) =
        everyBody.map { messageRowOf(Envelope(MessageId(9), EventId(1), PeerId(0x1234abcd), 2, 7_000, it), ageSeconds = 7, teamPhone = teamPhone) }

    @Test
    fun a_guest_phone_sees_every_team_only_message_as_a_team_message() {
        val lines = rowsOn(teamPhone = false).map { it.line() }

        listOf("TeamPayload", "TeamHeartbeat", "WristNumber").forEach { teamType ->
            assertTrue(lines.toString(), lines.none { teamType in it })
        }
        assertEquals(3, lines.count { it.startsWith("team message · ") })
        assertEquals("team message · 7s · from abcd · hops 2", lines[3])
        assertTrue(lines.toString(), listOf("GuestAlert", "GuestCancel", "AlertReply", "PublicAlert", "PublicAlertWithdrawal").all { type -> lines.any { it.startsWith("$type · ") } })
    }

    @Test
    fun a_team_phone_sees_the_type_of_every_message() {
        assertEquals(
            listOf("GuestAlert", "GuestCancel", "AlertReply", "TeamPayload", "TeamHeartbeat", "PublicAlert", "PublicAlertWithdrawal", "WristNumber"),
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
