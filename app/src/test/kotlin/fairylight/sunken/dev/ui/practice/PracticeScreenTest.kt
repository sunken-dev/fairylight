package fairylight.sunken.dev.ui.practice

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.GuestAlertState
import fairylight.sunken.dev.ui.guest.GuestUi
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PracticeScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val calls = mutableListOf<String>()

    private fun show(step: TutorialStep) {
        rule.setContent {
            FairylightTheme {
                PracticeScreen(
                    ui = GuestUi(GuestAlertState(), wristNumberSent = false),
                    step = step,
                    onBulbTriggered = {},
                    onWristNumberSubmitted = {},
                    onNext = { calls += "next" },
                    onSkip = { calls += "skip" },
                    onFinish = { calls += "finish" },
                    onKeepPractising = { calls += "keep" },
                    onClose = { calls += "close" },
                )
            }
        }
    }

    @Test
    fun practice_banner_always_visible() {
        show(TutorialStep.SANDBOX)
        rule.onNodeWithText("Practice – nothing is sent").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun first_step_explains_holding() {
        show(TutorialStep.HOLD_BULB)
        rule.onNodeWithText("Hold the light for 2 seconds. Nothing is sent while you practise.").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Next").performScrollTo().performClick()
        assertEquals(listOf("next"), calls)
    }

    @Test
    fun skip_finishes_tutorial() {
        show(TutorialStep.WATCH_STATES)
        rule.onNodeWithText("Skip").performScrollTo().performClick()
        assertEquals(listOf("skip"), calls)
    }

    @Test
    fun done_offers_finish_and_keep_practising() {
        show(TutorialStep.DONE)
        rule.onNodeWithText("You're ready").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Keep practising").performScrollTo().performClick()
        rule.onNodeWithText("Finish").performScrollTo().performClick()
        assertEquals(listOf("keep", "finish"), calls)
    }

    @Test
    fun close_button_leaves_practice() {
        show(TutorialStep.SANDBOX)
        rule.onNodeWithContentDescriptionText("Close practice").performClick()
        assertEquals(listOf("close"), calls)
    }
}

private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onNodeWithContentDescriptionText(text: String) =
    onNode(androidx.compose.ui.test.hasContentDescription(text))
