package fairylight.sunken.dev.ui.practice

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.unit.Density
import fairylight.core.GuestPhase
import fairylight.core.MessageId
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

    private fun show(step: TutorialStep, phase: GuestPhase = GuestPhase.IDLE, fontScale: Float = 1f) {
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
            FairylightTheme {
                PracticeScreen(
                    ui = GuestUi(GuestAlertState(phase = phase, alertId = if (phase == GuestPhase.IDLE) null else MessageId(1), hasEventCode = true), wristNumberSent = false, canAddWristNumber = true),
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
    }

    @Test
    fun firefly_does_not_move_when_the_guide_changes() {
        var step by mutableStateOf(TutorialStep.HOLD_BULB)
        rule.setContent {
            FairylightTheme {
                PracticeScreen(
                    ui = GuestUi(GuestAlertState(), wristNumberSent = false, canAddWristNumber = true),
                    step = step,
                    onBulbTriggered = {}, onWristNumberSubmitted = {}, onNext = {}, onSkip = {},
                    onFinish = {}, onKeepPractising = {}, onClose = {},
                )
            }
        }
        val firefly = hasContentDescription("Call the awareness team")
        val before = rule.onNode(firefly).getBoundsInRoot()
        step = TutorialStep.DONE
        rule.waitForIdle()
        assertEquals(before, rule.onNode(firefly).getBoundsInRoot())
    }

    @Test
    fun practice_banner_stays_visible_while_scrolling() {
        show(TutorialStep.SANDBOX, phase = GuestPhase.SENT, fontScale = 2f)
        rule.onNodeWithText("Wrist number (optional)").performScrollTo()
        rule.onNodeWithText("Practice – nothing is sent").assertIsDisplayed()
    }

    @Test
    fun practice_status_is_announced_as_practice() {
        show(TutorialStep.SANDBOX, phase = GuestPhase.COMING)
        rule.onNode(hasContentDescription("Practice: Someone is coming")).assertExists()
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
