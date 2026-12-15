package fairylight.sunken.dev.ui.settings

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val calls = mutableListOf<String>()

    private fun show(state: EventSettingsState, alerts: fairylight.sunken.dev.team.AlertPrefs? = null) {
        rule.setContent {
            FairylightTheme {
                SettingsScreen(
                    event = state,
                    alertPrefs = alerts,
                    onRingWhenSilent = { calls += "silent:$it" },
                    onAlertSound = { calls += "sound:$it" },
                    onBack = {},
                    onGuestTour = { calls += "guest tour" },
                    onTeamTour = { calls += "team tour" },
                    onSetupGuide = {},
                    onScan = { calls += "scan" },
                    onOrganize = { calls += "organize" },
                    onShowCodes = { calls += "codes" },
                    onLeaveEvent = { calls += "leave" },
                )
            }
        }
    }

    @Test
    fun without_event_offers_scan_and_organize() {
        show(EventSettingsState.NONE)
        rule.onNodeWithText("Organize an event").performScrollTo().performClick()
        rule.onNodeWithText("Leave event").assertDoesNotExist()
        rule.onNodeWithText("Show codes").assertDoesNotExist()
        assertEquals(listOf("organize"), calls)
    }

    @Test
    fun team_offers_codes_and_leaving_after_confirmation() {
        show(EventSettingsState.TEAM)
        rule.onNodeWithText("Organize an event").assertDoesNotExist()
        rule.onNodeWithText("Show codes").performScrollTo().performClick()
        rule.onNodeWithText("Leave event").performScrollTo().performClick()
        assertEquals(listOf("codes"), calls)
        rule.onNodeWithText("stops ringing for calls", substring = true).assertExists()
        rule.onNodeWithText("Leave").performClick()
        assertEquals(listOf("codes", "leave"), calls)
    }

    @Test
    fun guest_can_scan_and_leave() {
        show(EventSettingsState.GUEST)
        rule.onNodeWithText("Scan a code").performScrollTo().performClick()
        rule.onNodeWithText("Show codes").assertDoesNotExist()
        assertEquals(listOf("scan"), calls)
        rule.onNodeWithText("Leave event").performScrollTo().performClick()
        rule.onNodeWithText("can no longer call the awareness team", substring = true).assertExists()
    }

    @Test
    fun team_phones_choose_how_alerts_ring() {
        show(EventSettingsState.TEAM, fairylight.sunken.dev.team.AlertPrefs())
        rule.onNodeWithText("Ring in silent mode").performScrollTo().performClick()
        rule.onNodeWithText("Vibrate only").performScrollTo().performClick()
        assertEquals(listOf("silent:false", "sound:VIBRATE_ONLY"), calls)
    }

    @Test
    fun guests_have_no_alert_settings() {
        show(EventSettingsState.GUEST, fairylight.sunken.dev.team.AlertPrefs())
        rule.onNodeWithText("Ring in silent mode").assertDoesNotExist()
    }

    @Test
    fun both_tours_can_be_started_from_help() {
        show(EventSettingsState.GUEST)
        rule.onNodeWithText("Guest tour").performScrollTo().performClick()
        rule.onNodeWithText("Team tour").performScrollTo().performClick()
        assertEquals(listOf("guest tour", "team tour"), calls)
    }
}
