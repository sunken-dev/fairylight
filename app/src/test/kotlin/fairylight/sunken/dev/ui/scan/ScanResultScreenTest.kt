package fairylight.sunken.dev.ui.scan

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.EventId
import fairylight.core.event.EntranceCode
import fairylight.core.event.EventInfo
import fairylight.sunken.dev.event.EventMode
import fairylight.sunken.dev.event.RefusalReason
import fairylight.sunken.dev.event.ScanOutcome
import fairylight.sunken.dev.ui.theme.FairylightTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScanResultScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val calls = mutableListOf<String>()
    private val guest = EventMode.Guest(EntranceCode(EventInfo(EventId(1), "Kellerparty", 0, 1, 1, listOf("Bar")), byteArrayOf(1), byteArrayOf(1)))

    private fun show(outcome: ScanOutcome) {
        rule.setContent {
            FairylightTheme {
                ScanResultContent(
                    outcome = outcome,
                    onDone = { calls += "done" },
                    onRetry = { calls += "retry" },
                    onOpenSecuritySettings = { calls += "security" },
                    onWristNumber = { calls += "number $it" },
                )
            }
        }
    }

    @Test
    fun a_code_from_outside_names_the_event_and_joins_only_on_request() {
        rule.setContent {
            FairylightTheme { JoinConfirmContent(OfferedCode("Kellerparty", team = false), onJoin = { calls += "join" }, onCancel = { calls += "cancel" }) }
        }

        rule.onNodeWithText("Join this event?").assertIsDisplayed()
        rule.onNodeWithText("Kellerparty").assertIsDisplayed()
        rule.onNodeWithText("As a guest", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Cancel").performClick()
        rule.onNodeWithText("Join").performClick()

        assertEquals(listOf("cancel", "join"), calls)
    }

    @Test
    fun a_team_code_from_outside_says_the_phone_will_ring() {
        rule.setContent {
            FairylightTheme { JoinConfirmContent(OfferedCode("Kellerparty", team = true), onJoin = {}, onCancel = {}) }
        }

        rule.onNodeWithText("As a team member", substring = true).assertIsDisplayed()
    }

    @Test
    @org.robolectric.annotation.Config(qualifiers = "w360dp-h640dp")
    fun the_join_question_fits_a_small_phone_with_large_text() {
        rule.setContent {
            val density = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, 2f)) {
                FairylightTheme { JoinConfirmContent(OfferedCode("Sommerfest am Kanal", team = true), onJoin = {}, onCancel = {}) }
            }
        }

        rule.onNodeWithText("Join").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Cancel").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun joined_as_guest_names_the_event() {
        show(ScanOutcome.Joined(guest, clockWarning = false))
        rule.onNodeWithText("You joined Kellerparty", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Done").performClick()
        assertEquals(listOf("done"), calls)
    }

    @Test
    fun a_guest_can_save_the_wristband_number_right_after_joining() {
        show(ScanOutcome.Joined(guest, clockWarning = false))
        rule.onNodeWithText("Sent with every alert.").performScrollTo()
        rule.onNodeWithText("Wristband number (optional)").performScrollTo().performTextInput("17")
        rule.onNodeWithText("Done").performScrollTo().performClick()
        assertEquals(listOf("number 17", "done"), calls)
    }

    @Test
    fun no_number_is_asked_for_events_that_want_names_or_on_team_phones() {
        val byName = EventMode.Guest(EntranceCode(guest.entrance.event.copy(identity = fairylight.core.event.GuestIdentity.NAME), byteArrayOf(1), byteArrayOf(1)))
        show(ScanOutcome.Joined(byName, clockWarning = false))
        rule.onNodeWithText("Wristband number (optional)").assertDoesNotExist()
        rule.onNodeWithText("Done").performClick()
        assertEquals(listOf("done"), calls)
    }

    @Test
    fun the_result_icon_is_as_large_as_the_setup_guide_icons() {
        show(ScanOutcome.Joined(guest, clockWarning = false))
        rule.onNodeWithTag(RESULT_ICON_TAG).assertWidthIsEqualTo(72.dp).assertHeightIsEqualTo(72.dp)
    }

    @Test
    fun a_refusal_shows_its_icon_in_a_circle_too() {
        show(ScanOutcome.Refused(RefusalReason.EXPIRED))
        rule.onNodeWithTag(RESULT_ICON_TAG).assertWidthIsEqualTo(72.dp)
    }

    @Test
    fun clock_warning_is_shown() {
        show(ScanOutcome.Joined(guest, clockWarning = true))
        rule.onNodeWithText("Your phone's clock looks wrong", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun every_refusal_has_text_and_one_action() {
        RefusalReason.entries.forEach { reason ->
            assertEquals(reason.name, true, refusalText(reason) != 0)
        }
        show(ScanOutcome.Refused(RefusalReason.EXPIRED))
        rule.onNodeWithText("Try again").performClick()
        assertEquals(listOf("retry"), calls)
    }

    private fun showOtherEvent(team: Boolean) {
        rule.setContent {
            FairylightTheme {
                ScanResultContent(
                    outcome = ScanOutcome.Refused(RefusalReason.OTHER_EVENT_ACTIVE),
                    onDone = {},
                    onRetry = { calls += "retry" },
                    onOpenSecuritySettings = {},
                    onLeaveAndRetry = { calls += "leave" },
                    onCancel = { calls += "cancel" },
                    activeEvent = OfferedCode("Sommernacht", team),
                )
            }
        }
    }

    @Test
    fun a_phone_in_another_event_can_leave_it_after_confirming_or_cancel() {
        showOtherEvent(team = false)

        rule.onNodeWithText("This phone is in another event.").assertIsDisplayed()
        rule.onNodeWithText("Try again").assertDoesNotExist()
        rule.onNodeWithText("Leave event and try again").performClick()
        rule.onNodeWithText("Leave Sommernacht?").assertIsDisplayed()
        assertEquals(emptyList<String>(), calls)
        rule.onNodeWithText("Leave", substring = false).performClick()
        rule.onNodeWithText("Cancel").performClick()

        assertEquals(listOf("leave", "cancel"), calls)
    }

    @Test
    fun the_leave_question_on_a_team_phone_says_the_team_code_goes_too() {
        showOtherEvent(team = true)

        rule.onNodeWithText("Leave event and try again").performClick()

        rule.onNodeWithText("Scan the team code to join again.", substring = true).assertIsDisplayed()
    }

    @Test
    fun an_older_team_code_says_where_to_get_the_newest() {
        show(ScanOutcome.Refused(RefusalReason.OLDER_TEAM_CODE))

        rule.onNodeWithText("This team code is older than the one on this phone. Ask the team for the newest code.").assertIsDisplayed()
    }

    @Test
    fun missing_screen_lock_offers_security_settings_and_retry() {
        show(ScanOutcome.Refused(RefusalReason.NO_SCREEN_LOCK))
        rule.onNodeWithText("Set a screen lock").performClick()
        rule.onNodeWithText("Try again").performClick()
        assertEquals(listOf("security", "retry"), calls)
    }

    @Test
    fun result_heading_takes_focus_so_it_is_read_out() {
        show(ScanOutcome.Refused(RefusalReason.EXPIRED))
        rule.onNodeWithText("This code has expired.").assertIsFocused()
    }

    /** In the space the scanner screen leaves below its top bar and above the gesture bar, on a phone held sideways. */
    private fun showSideways(outcome: ScanOutcome) {
        rule.setContent {
            FairylightTheme {
                ScanResultContent(outcome, onDone = {}, onRetry = {}, onOpenSecuritySettings = {}, modifier = Modifier.padding(top = 64.dp, bottom = 24.dp))
            }
        }
    }

    private fun assertWhollyAboveGestureBar(text: String) {
        val root = rule.onRoot().getBoundsInRoot()
        val node = rule.onNodeWithText(text).assertIsDisplayed().getBoundsInRoot()
        assertTrue("$text: $node within $root", node.top >= 64.dp && node.bottom <= root.bottom - 24.dp)
    }

    @Test
    @Config(qualifiers = "w914dp-h411dp-land")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun held_sideways_a_guest_reaches_done_without_scrolling() {
        showSideways(ScanOutcome.Joined(guest, clockWarning = false))

        assertWhollyAboveGestureBar("You joined Kellerparty")
        assertWhollyAboveGestureBar("Wristband number (optional)")
        assertWhollyAboveGestureBar("Done")
    }

    @Test
    @Config(qualifiers = "w914dp-h411dp-land")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun held_sideways_a_refusal_shows_both_buttons_without_scrolling() {
        showSideways(ScanOutcome.Refused(RefusalReason.NO_SCREEN_LOCK))

        assertWhollyAboveGestureBar("Set a screen lock")
        assertWhollyAboveGestureBar("Try again")
    }
}
