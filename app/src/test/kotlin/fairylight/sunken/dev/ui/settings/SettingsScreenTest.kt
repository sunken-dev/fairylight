package fairylight.sunken.dev.ui.settings

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.getBoundsInRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
class SettingsScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val calls = mutableListOf<String>()

    private fun show(
        state: EventSettingsState,
        switchToGuest: Boolean = false,
        switchToTeam: Boolean = false,
        shareBattery: Boolean? = null,
        wifiRangeExtender: Boolean? = null,
        wristIdentity: fairylight.core.event.GuestIdentity? = null,
        wristNumber: String = "",
    ) {
        rule.setContent {
            FairylightTheme {
                SettingsScreen(
                    event = state,
                    onSwitchToGuest = if (switchToGuest) ({ calls += "guest mode" }) else null,
                    onSwitchToTeam = if (switchToTeam) ({ calls += "team mode" }) else null,
                    shareBattery = shareBattery,
                    onShareBattery = { calls += "battery $it" },
                    wifiRangeExtender = wifiRangeExtender,
                    onWifiRangeExtender = { calls += "wifi $it" },
                    onAlertSettings = { calls += "alert settings" },
                    onShareApp = { calls += "share app" },
                    onBack = {},
                    onGuestTour = { calls += "guest tour" },
                    onTeamTour = { calls += "team tour" },
                    onSetupGuide = {},
                    onScan = { calls += "scan" },
                    onOrganize = { calls += "organize" },
                    onShowCodes = { calls += "codes" },
                    onLeaveEvent = { calls += "leave" },
                    wristIdentity = wristIdentity,
                    wristNumber = wristNumber,
                    onWristNumber = { calls += "wrist $it" },
                )
            }
        }
    }

    @Test
    fun about_shows_version_build_and_commit() {
        show(EventSettingsState.NONE)
        val info = "Version ${fairylight.sunken.dev.BuildConfig.VERSION_NAME} · Build ${fairylight.sunken.dev.BuildConfig.VERSION_CODE} · ${fairylight.sunken.dev.BuildConfig.GIT_SHA}"
        rule.onNodeWithText(info).performScrollTo()
    }

    @Test
    fun a_guest_can_give_the_wristband_number_for_tonight_ahead() {
        show(EventSettingsState.GUEST, wristIdentity = fairylight.core.event.GuestIdentity.WRIST_NUMBER)
        rule.onNodeWithText("Tonight's event").performScrollTo()
        rule.onNodeWithText("Not given yet").performScrollTo().performClick()
        rule.onNodeWithText("Wristband number (optional)").performTextInput("17")
        rule.onNodeWithText("Save").performClick()
        assertEquals(listOf("wrist 17"), calls)
    }

    @Test
    fun a_saved_number_is_shown_and_the_section_is_hidden_without_one_to_give() {
        show(EventSettingsState.GUEST, wristIdentity = fairylight.core.event.GuestIdentity.WRIST_NUMBER, wristNumber = "17")
        rule.onNodeWithText("17 · sent with every call").performScrollTo()
    }

    @Test
    fun no_wristband_section_when_the_event_does_not_ask_for_numbers() {
        show(EventSettingsState.GUEST)
        rule.onNodeWithText("Tonight's event").assertDoesNotExist()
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
        rule.onNodeWithText("stops ringing", substring = true).assertExists()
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
        rule.onNodeWithText("can no longer call the team", substring = true).assertExists()
    }

    @Test
    fun the_alert_sound_page_is_always_offered() {
        show(EventSettingsState.NONE)
        rule.onNodeWithText("Alert sound").performScrollTo().performClick()
        assertEquals(listOf("alert settings"), calls)
    }

    @Test
    fun guests_have_no_team_tour() {
        show(EventSettingsState.GUEST)
        rule.onNodeWithText("Alert sound").performScrollTo()
        rule.onNodeWithText("Team tour").assertDoesNotExist()
    }

    @Test
    fun team_phones_can_start_both_tours_from_help() {
        show(EventSettingsState.TEAM)
        rule.onNodeWithText("Guest tour").performScrollTo().performClick()
        rule.onNodeWithText("Team tour").performScrollTo().performClick()
        assertEquals(listOf("guest tour", "team tour"), calls)
    }

    @Test
    fun the_event_history_is_in_the_app_section() {
        show(EventSettingsState.GUEST)
        rule.onNodeWithText("Event history").performScrollTo().assertExists()
    }

    @Test
    fun the_app_can_be_shared_from_the_app_section_above_about() {
        show(EventSettingsState.NONE)
        rule.onNodeWithText("About").performScrollTo()
        val share = rule.onNodeWithText("Share the app").getBoundsInRoot()
        val about = rule.onNodeWithText("About").getBoundsInRoot()
        org.junit.Assert.assertTrue(share.top < about.top)
        rule.onNodeWithText("Share the app").performClick()
        assertEquals(listOf("share app"), calls)
    }

    @Test
    fun team_phones_can_switch_to_guest_mode_after_confirming() {
        show(EventSettingsState.TEAM, switchToGuest = true)
        rule.onNodeWithText("Switch to guest mode").performScrollTo().performClick()
        assertEquals(emptyList<String>(), calls)
        rule.onNodeWithText("The team code stays", substring = true).assertExists()
        rule.onNodeWithText("Switch").performClick()
        assertEquals(listOf("guest mode"), calls)
    }

    @Test
    fun a_phone_in_guest_mode_can_switch_back_and_is_warned_that_leaving_forgets_the_team_code() {
        show(EventSettingsState.GUEST, switchToTeam = true)
        rule.onNodeWithText("Back to team mode").performScrollTo().performClick()
        assertEquals(listOf("team mode"), calls)
        rule.onNodeWithText("Leave event").performScrollTo().performClick()
        rule.onNodeWithText("Scan the team code to join again", substring = true).assertExists()
    }

    @Test
    fun team_phones_can_stop_sharing_their_battery() {
        show(EventSettingsState.TEAM, shareBattery = true)
        rule.onNodeWithText("Share battery level").performScrollTo().performClick()
        assertEquals(listOf("battery false"), calls)
    }

    @Test
    fun the_settings_show_the_wifi_toggle_only_where_wifi_aware_exists() {
        show(EventSettingsState.GUEST)
        rule.onNodeWithText("Alert sound").performScrollTo()
        rule.onNodeWithText("Wi-Fi range extender").assertDoesNotExist()

    }

    @Test
    @Config(qualifiers = "de")
    fun in_german_the_wifi_toggle_says_phones_reach_phones_further_away() {
        show(EventSettingsState.GUEST, wifiRangeExtender = true)
        rule.onNodeWithText("Handys geben Rufe auch über WLAN weiter und erreichen so Handys, die weiter weg sind. Braucht etwas mehr Akku.")
            .performScrollTo().assertExists()
    }

    @Test
    fun a_guest_can_switch_the_wifi_range_extender_off() {
        show(EventSettingsState.GUEST, wifiRangeExtender = true)
        rule.onNodeWithText("Wi-Fi range extender").performScrollTo().performClick()
        assertEquals(listOf("wifi false"), calls)
    }

    @Test
    fun a_team_phone_can_switch_the_wifi_range_extender_on() {
        show(EventSettingsState.TEAM, wifiRangeExtender = false)
        rule.onNodeWithText("Wi-Fi range extender").performScrollTo().performClick()
        assertEquals(listOf("wifi true"), calls)
    }

    @Test
    fun the_wifi_toggle_has_the_text_of_the_other_rows() {
        show(EventSettingsState.TEAM, shareBattery = true, wifiRangeExtender = true)
        rule.onNodeWithText("Phones also pass calls on over Wi-Fi and reach further. Uses a little more battery.").performScrollTo().assertExists()
        val battery = rule.onNodeWithText("Share battery level").performScrollTo().getBoundsInRoot().left
        val wifi = rule.onNodeWithText("Wi-Fi range extender").performScrollTo().getBoundsInRoot().left
        assertEquals(battery, wifi)
    }

    @Test
    fun guests_are_not_asked_about_their_battery() {
        show(EventSettingsState.GUEST)
        rule.onNodeWithText("Alert sound").performScrollTo()
        rule.onNodeWithText("Share battery level").assertDoesNotExist()
    }
}
