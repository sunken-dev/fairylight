package fairylight.sunken.dev.ui.scan

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.EventId
import fairylight.core.event.EntranceCode
import fairylight.core.event.EventInfo
import fairylight.sunken.dev.event.EventMode
import fairylight.sunken.dev.event.RefusalReason
import fairylight.sunken.dev.event.ScanOutcome
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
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
                )
            }
        }
    }

    @Test
    fun joined_as_guest_names_the_event() {
        show(ScanOutcome.Joined(guest, clockWarning = false))
        rule.onNodeWithText("You're connected to Kellerparty", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Done").performClick()
        assertEquals(listOf("done"), calls)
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
        show(ScanOutcome.Refused(RefusalReason.OTHER_EVENT_ACTIVE))
        rule.onNodeWithText("already set up for another event", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Try again").performClick()
        assertEquals(listOf("retry"), calls)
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
}
