package fairylight.sunken.dev.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isToggleable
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
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
class ThisPhoneScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val calls = mutableListOf<String>()

    /** What the page shows; a test may change it after [show]. */
    private var ui by mutableStateOf(SettingsUi())

    private val team = SettingsUi(event = EventSettingsState.TEAM, shareBattery = SwitchSetting(true), wifiRangeExtender = SwitchSetting(false))
    private val guest = SettingsUi(event = EventSettingsState.GUEST)

    private fun show(first: SettingsUi) {
        ui = first
        rule.setContent {
            FairylightTheme {
                ThisPhoneScreen(
                    ui = ui,
                    onBack = {},
                    onAlertSettings = { calls += "alert settings" },
                    onShareBattery = { calls += "battery $it" },
                    onWifiRangeExtender = { calls += "wifi $it" },
                    onSetupGuide = { calls += "setup" },
                )
            }
        }
    }

    @Test
    fun a_team_phone_has_every_row_the_most_used_first() {
        show(team)

        val tops = listOf("Alert sound", "Share battery level", "Wi-Fi range extender", "Setup guide", "Language")
            .map { rule.onNodeWithText(it).getUnclippedBoundsInRoot().top }
        assertEquals(tops.sorted().distinct(), tops)
    }

    @Test
    fun only_team_phones_choose_an_alert_sound_and_share_their_battery() {
        show(guest)
        assertNoTeamRows()

        ui = SettingsUi()
        rule.waitForIdle()
        assertNoTeamRows()
    }

    @Test
    fun leaving_the_event_while_the_page_is_open_takes_the_team_rows_away() {
        show(team)

        ui = SettingsUi()
        rule.waitForIdle()

        assertNoTeamRows()
    }

    private fun assertNoTeamRows() {
        rule.onNodeWithText("Setup guide").assertExists()
        rule.onNodeWithText("Alert sound").assertDoesNotExist()
        rule.onNodeWithText("Share battery level").assertDoesNotExist()
    }

    @Test
    fun the_alert_sound_and_the_setup_guide_open_their_pages() {
        show(team)
        rule.onNodeWithText("Alert sound").performScrollTo().performClick()
        rule.onNodeWithText("Setup guide").performScrollTo().performClick()
        assertEquals(listOf("alert settings", "setup"), calls)
    }

    @Test
    fun all_rows_line_up() {
        show(team)

        val starts = listOf("Alert sound", "Share battery level", "Teammates see this phone's battery", "Wi-Fi range extender", "Setup guide")
            .map { rule.onNodeWithText(it, useUnmergedTree = true).performScrollTo().getBoundsInRoot().left }
        assertEquals("$starts", 1, starts.distinct().size)
    }

    @Test
    fun team_phones_can_stop_sharing_their_battery() {
        show(team)
        rule.onNodeWithText("Share battery level").performScrollTo().performClick()
        assertEquals(listOf("battery false"), calls)
    }

    @Test
    fun the_wifi_toggle_is_shown_only_where_wifi_aware_exists() {
        show(guest)
        rule.onNodeWithText("Wi-Fi range extender").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "de")
    fun in_german_the_wifi_toggle_says_it_reaches_further_and_uses_a_bit_more_battery() {
        show(guest.copy(wifiRangeExtender = SwitchSetting(true)))
        rule.onNodeWithText("Reicht weiter. Braucht etwas mehr Akku.").performScrollTo().assertExists()
    }

    @Test
    fun a_guest_can_switch_the_wifi_range_extender_off() {
        show(guest.copy(wifiRangeExtender = SwitchSetting(true)))
        rule.onNodeWithText("Reaches further. Uses a bit more battery.").assertExists()
        rule.onNodeWithText("Wi-Fi range extender").performScrollTo().performClick()
        assertEquals(listOf("wifi false"), calls)
    }

    @Test
    fun a_team_phone_can_switch_the_wifi_range_extender_on() {
        show(team)
        rule.onNodeWithText("Wi-Fi range extender").performScrollTo().performClick()
        assertEquals(listOf("wifi true"), calls)
    }

    @Test
    fun a_switch_whose_choice_is_still_read_keeps_its_place_and_cannot_be_toggled() {
        show(team.copy(shareBattery = SwitchSetting(null)))
        val reading = rule.onNodeWithText("Share battery level").performScrollTo()
        reading.assert(isToggleable().not())
        val whileReading = reading.getBoundsInRoot()
        reading.performClick()

        ui = team.copy(shareBattery = SwitchSetting(false))
        rule.waitForIdle()

        val known = rule.onNodeWithText("Share battery level")
        known.assertIsOff()
        assertEquals(whileReading, known.getBoundsInRoot())
        assertEquals(emptyList<String>(), calls)
    }
}
