package fairylight.sunken.dev.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.aead.PredefinedAeadParameters
import fairylight.core.EventId
import fairylight.core.GuestAlertState
import fairylight.core.GuestPhase
import fairylight.core.MessageId
import fairylight.core.ZoneId
import fairylight.core.event.EventInfo
import fairylight.core.team.TeamAlert
import fairylight.core.team.TeamAlertPhase
import fairylight.sunken.dev.crypto.EventKeys
import fairylight.sunken.dev.event.EventRepository
import fairylight.sunken.dev.event.EventStore
import fairylight.sunken.dev.ui.guest.GuestHomeScreen
import fairylight.sunken.dev.ui.guest.GuestUi
import fairylight.sunken.dev.ui.guest.LockScreenCallScreen
import fairylight.sunken.dev.ui.organizer.NewEventScreen
import fairylight.sunken.dev.ui.organizer.NewEventViewModel
import fairylight.sunken.dev.ui.team.TeamActions
import fairylight.sunken.dev.ui.team.TeamHomeScreen
import fairylight.sunken.dev.ui.team.TeamUi
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The main screens on a small phone held sideways (rotation is allowed, user decision 2026-12-17). */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w640dp-h360dp-land")
class LandscapeLayoutTest {
    @get:Rule
    val rule = createComposeRule()

    private val minute = 60_000L
    private val now = 100 * minute
    private val team = EventKeys.newEvent(EventInfo(EventId(1), "Kellerparty", 0, 3_600_000, 2, listOf("Bar", "Garden")))

    private fun assertFullyOnScreen(description: String) {
        val root = rule.onRoot().getBoundsInRoot()
        val node = rule.onNodeWithContentDescription(description).getBoundsInRoot()
        assertTrue("$description: $node within $root", node.top >= Dp(-0.5f) && node.bottom <= root.bottom + Dp(0.5f))
    }

    @Test
    fun the_guest_sees_the_whole_firefly_and_how_the_call_goes() {
        val sent = GuestUi(GuestAlertState(phase = GuestPhase.SENT, alertId = MessageId(1), hasEventCode = true), wristNumberSent = false, canAddWristNumber = true)
        rule.setContent {
            FairylightTheme { GuestHomeScreen(sent, practiceBanner = false, onBulbTriggered = {}, onWristNumberSubmitted = {}, onOpenSettings = {}) }
        }

        assertFullyOnScreen("Alert the awareness team")
        rule.onNodeWithText("Sent", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun the_lock_screen_call_shows_the_whole_firefly_and_how_the_call_goes() {
        rule.setContent {
            FairylightTheme {
                LockScreenCallScreen(
                    call = GuestAlertState(phase = GuestPhase.SENT, alertId = MessageId(1)),
                    canCall = true, radioRunning = true, keepOpen = false, onCall = {}, onClose = {},
                )
            }
        }

        assertFullyOnScreen("Alert the awareness team")
        rule.onNodeWithText("Sent", substring = true).assertIsDisplayed()
    }

    @Test
    fun the_team_reaches_an_open_call_and_its_buttons() {
        val alert = TeamAlert(MessageId(1), ZoneId(0), now - 5 * minute, TeamAlertPhase.NEW, false, null, hasEventCode = true, resolvedBy = null)
        rule.setContent {
            FairylightTheme {
                TeamHomeScreen(team = team, deviceSecure = true, ui = TeamUi.EMPTY.copy(alerts = listOf(alert), monoNow = now), actions = TeamActions(), onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {})
            }
        }

        rule.onNodeWithText("I'm coming").performScrollTo().assertIsDisplayed()
        val callTeam = rule.onNodeWithText("Alert the team").assertIsDisplayed().getBoundsInRoot()
        val alertsTab = rule.onNodeWithText("Alerts").assertIsDisplayed().getBoundsInRoot()
        assertTrue("the tabs sit beside the content, not below it: $alertsTab, $callTeam", alertsTab.bottom < callTeam.top)
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun the_team_chat_keeps_its_warning_and_its_input_in_reach() {
        rule.setContent {
            FairylightTheme {
                TeamHomeScreen(team = team, deviceSecure = false, ui = TeamUi.EMPTY.copy(monoNow = now), actions = TeamActions(), onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = {})
            }
        }
        rule.onNodeWithText("Chat").performClick()

        rule.onNodeWithText("Message to the team").assertIsDisplayed()
        rule.onNodeWithText("No screen lock", substring = true).performScrollTo().assertIsDisplayed()
    }

    private fun assertWhollyOnScreen(text: String) {
        val root = rule.onRoot().getBoundsInRoot()
        val node = rule.onNodeWithText(text).assertIsDisplayed().getBoundsInRoot()
        assertTrue("$text: $node within $root", node.top >= Dp(-0.5f) && node.bottom <= root.bottom + Dp(0.5f))
    }

    private val sentUi = GuestUi(GuestAlertState(phase = GuestPhase.SENT, alertId = MessageId(1), hasEventCode = true), wristNumberSent = false, canAddWristNumber = true)

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun the_guest_sees_the_firefly_beside_how_the_call_goes_without_scrolling() {
        rule.setContent {
            FairylightTheme { GuestHomeScreen(sentUi, practiceBanner = false, onBulbTriggered = {}, onWristNumberSubmitted = {}, onOpenSettings = {}, eventName = "Kellerparty") }
        }

        assertFullyOnScreen("Alert the awareness team")
        assertWhollyOnScreen("Sent. Waiting for the team.")
        val firefly = rule.onNodeWithContentDescription("Alert the awareness team").getBoundsInRoot()
        val status = rule.onNodeWithText("Sent. Waiting for the team.").getBoundsInRoot()
        assertTrue("$firefly beside $status", firefly.right <= status.left)
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun the_guest_with_large_text_reaches_the_whole_firefly_and_every_status() {
        rule.setContent {
            val density = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, 2f)) {
                FairylightTheme { GuestHomeScreen(sentUi, practiceBanner = false, onBulbTriggered = {}, onWristNumberSubmitted = {}, onOpenSettings = {}, eventName = "Kellerparty") }
            }
        }

        assertFullyOnScreen("Alert the awareness team")
        rule.onNodeWithText("Wristband number (optional)").performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun joining_shows_the_scan_button_without_scrolling() {
        rule.setContent { FairylightTheme { fairylight.sunken.dev.ui.join.JoinEventScreen(onScan = {}, onOpenSettings = {}) } }

        assertWhollyOnScreen("Join tonight's event")
        assertWhollyOnScreen("Scan the code")
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun joining_with_large_text_keeps_the_scan_button_in_reach() {
        rule.setContent {
            val density = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, 2f)) {
                FairylightTheme { fairylight.sunken.dev.ui.join.JoinEventScreen(onScan = {}, onOpenSettings = {}) }
            }
        }

        rule.onNodeWithText("Scan the code").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun each_new_event_step_scrolls_and_its_button_stays_in_reach() {
        val aead = KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM, EventKeys.config).getPrimitive(EventKeys.config, Aead::class.java)
        val vm = NewEventViewModel(EventRepository(EventStore(null, aead)) { 0L }, wallClock = { 0L }, defaultZones = listOf("Meeting point", "Bar"), defaultEnd = 3_600_000L)
        rule.setContent { FairylightTheme { NewEventScreen(vm, deviceSecure = { true }, onCreated = {}, onBack = {}) } }

        rule.onNodeWithText("Wristband number").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Next").assertIsDisplayed().performClick()
        rule.onNodeWithText("New zone").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Next").assertIsDisplayed().performClick()
        rule.onNodeWithText("Network report every 5 min").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Create event").assertIsDisplayed()
    }
}
