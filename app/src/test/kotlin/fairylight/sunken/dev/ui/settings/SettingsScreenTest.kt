package fairylight.sunken.dev.ui.settings

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
        offersWifi: Boolean = false,
        wristIdentity: fairylight.core.event.GuestIdentity? = null,
        wristNumber: String = "",
    ) {
        rule.setContent {
            FairylightTheme {
                SettingsScreen(
                    event = state,
                    onSwitchToGuest = if (switchToGuest) ({ calls += "guest mode" }) else null,
                    onSwitchToTeam = if (switchToTeam) ({ calls += "team mode" }) else null,
                    offersWifi = offersWifi,
                    onThisPhone = { calls += "this phone" },
                    onHelpAndApp = { calls += "help and app" },
                    onBack = {},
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
        rule.onNodeWithText("17 · sent with every alert").performScrollTo()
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
        rule.onNodeWithText("can no longer alert the team", substring = true).assertExists()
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
    fun the_settings_end_with_the_tiles_that_open_this_phone_and_help_and_app() {
        show(EventSettingsState.TEAM, offersWifi = true)
        val bottomOfRows = rule.onNodeWithText("Leave event").getUnclippedBoundsInRoot().bottom

        assertTrue(bottomOfRows < rule.onNodeWithText("This phone").getUnclippedBoundsInRoot().top)
        rule.onNodeWithText("This phone").performScrollTo().performClick()
        rule.onNodeWithText("Help and app").performScrollTo().performClick()
        assertEquals(listOf("this phone", "help and app"), calls)
    }

    @Test
    fun a_team_phones_tiles_name_all_they_hold() {
        show(EventSettingsState.TEAM, offersWifi = true)
        rule.onNodeWithText("Sound, battery, Wi-Fi, setup, language").assertExists()
        rule.onNodeWithText("Tour, history, about").assertExists()
    }

    @Test
    fun a_guests_tile_names_only_what_the_phone_offers() {
        show(EventSettingsState.GUEST)
        rule.onNodeWithText("Setup, language").assertExists()
    }

    @Test
    fun without_an_event_the_help_tile_names_no_history() {
        show(EventSettingsState.NONE)
        rule.onNodeWithText("Tour, share the app, about").assertExists()
    }

    @Test
    @Config(qualifiers = "de")
    fun in_german_the_tiles_name_what_they_hold() {
        show(EventSettingsState.TEAM, offersWifi = true)
        rule.onNodeWithText("Ton, Akku, WLAN, Einrichtung, Sprache").assertExists()
        rule.onNodeWithText("Tour, Verlauf, Info").assertExists()
    }
}
