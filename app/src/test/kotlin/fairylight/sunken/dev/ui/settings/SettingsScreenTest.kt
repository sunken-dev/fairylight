package fairylight.sunken.dev.ui.settings

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.unit.dp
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

    private fun show(
        state: EventSettingsState,
        switchToGuest: Boolean = false,
        switchToTeam: Boolean = false,
        shareBattery: Boolean? = null,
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

    /**
     * The colours of the badge leading the row [title], most used first: its circle, then its icon.
     * Read across the 40 dp badge after the row's 16 dp start padding, where nothing else but the card is drawn.
     */
    private fun badgeColours(title: String): List<Color> {
        val image = rule.onNodeWithText(title).performScrollTo().captureToImage().toPixelMap()
        val (from, to) = with(rule.density) { 16.dp.roundToPx() to 56.dp.roundToPx() }
        val counts = (from until minOf(to, image.width)).flatMap { x -> (0 until image.height).map { y -> image[x, y] } }.groupingBy { it }.eachCount()
        val card = image[0, image.height / 2]
        return counts.filterKeys { it != card }.entries.sortedByDescending { it.value }.take(2).map { it.key }
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun about_wears_the_same_badge_colours_as_the_other_rows() {
        show(EventSettingsState.NONE)

        val others = listOf("Share the app", "Event history", "Alert sound").map(::badgeColours)
        val about = badgeColours("About")

        assertEquals("the rows agree among themselves: $others", 1, others.distinct().size)
        assertEquals(others.first(), about)
    }

    @Test
    fun the_battery_row_lines_up_with_the_other_rows() {
        show(EventSettingsState.TEAM, shareBattery = true)

        val start = { text: String -> rule.onNodeWithText(text, substring = true, useUnmergedTree = true).performScrollTo().getBoundsInRoot().left }
        val others = listOf("Show codes", "Leave event").map(start)
        val battery = listOf("Share battery level", "Teammates see").map(start)

        assertEquals(listOf(others.first()), (others + battery).distinct())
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
    fun guests_are_not_asked_about_their_battery() {
        show(EventSettingsState.GUEST)
        rule.onNodeWithText("Alert sound").performScrollTo()
        rule.onNodeWithText("Share battery level").assertDoesNotExist()
    }
}
