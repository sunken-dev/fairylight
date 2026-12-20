package fairylight.sunken.dev.ui.practice

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assert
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
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.GuestAlertState
import fairylight.sunken.dev.ui.guest.GuestUi
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import fairylight.sunken.dev.ui.common.overflow
import fairylight.sunken.dev.ui.common.said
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
        val firefly = hasContentDescription("Alert the awareness team")
        val before = rule.onNode(firefly).getBoundsInRoot()
        step = TutorialStep.DONE
        rule.waitForIdle()
        assertEquals(before, rule.onNode(firefly).getBoundsInRoot())
    }

    @Test
    fun every_guided_step_has_a_title_that_is_read_before_its_text() {
        val titles = mapOf(
            TutorialStep.HOLD_BULB to "Hold the firefly",
            TutorialStep.WATCH_STATES to "Watch the status",
            TutorialStep.WRIST_NUMBER to "Your wristband number",
            TutorialStep.DONE to "You're ready",
        )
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
        titles.forEach { (shown, title) ->
            step = shown
            rule.waitForIdle()
            val said = rule.onNode(fairylight.sunken.dev.ui.common.liveAreaSaying(title)).fetchSemanticsNode().said()
            assertTrue(said, said.startsWith(title))
        }
    }

    private fun regionSaying(text: String) = rule.onNode(fairylight.sunken.dev.ui.common.liveAreaSaying(text))

    @Test
    fun the_next_step_is_announced_by_the_live_region_of_the_step_before() {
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
        val before = regionSaying("Hold the firefly for 2 seconds.").fetchSemanticsNode().id

        step = TutorialStep.DONE
        rule.waitForIdle()

        val after = regionSaying("You're ready").fetchSemanticsNode()
        assertEquals(before, after.id)
        assertEquals("You're ready Need help? Hold the firefly. No answer? Go to the help point: Bar.", after.said())
    }

    @Test
    fun the_step_text_stays_readable_in_its_live_region() {
        show(TutorialStep.HOLD_BULB)

        regionSaying("Hold the firefly for 2 seconds.").assertExists()
        rule.onNodeWithText("Hold the firefly for 2 seconds.", useUnmergedTree = true)
            .assert(androidx.compose.ui.test.SemanticsMatcher.keyNotDefined(androidx.compose.ui.semantics.SemanticsProperties.HideFromAccessibility))
    }

    @Test
    fun practice_banner_stays_visible_while_scrolling() {
        show(TutorialStep.SANDBOX, phase = GuestPhase.SENT, fontScale = 2f)
        rule.onNodeWithText("Wristband number (optional)").performScrollTo()
        rule.onNodeWithText("Nothing is sent", substring = true).assertIsDisplayed()
    }

    @Test
    fun practice_status_is_announced_as_practice() {
        show(TutorialStep.SANDBOX, phase = GuestPhase.COMING)
        assertEquals("Tour: Someone is coming.", regionSaying("Someone is coming.").fetchSemanticsNode().said())
    }

    @Test
    fun first_step_explains_holding() {
        show(TutorialStep.HOLD_BULB)
        rule.onNodeWithText("Hold the firefly for 2 seconds.").assertIsDisplayed()
        rule.onNodeWithText("Next").performClick()
        assertEquals(listOf("next"), calls)
    }

    @Test
    fun skip_finishes_tutorial() {
        show(TutorialStep.WATCH_STATES)
        rule.onNodeWithText("Skip").performClick()
        assertEquals(listOf("skip"), calls)
    }

    @Test
    fun done_offers_finish_and_keep_practising() {
        show(TutorialStep.DONE)
        rule.onNodeWithText("You're ready").assertIsDisplayed()
        rule.onNodeWithText("Keep trying").performClick()
        rule.onNodeWithText("Finish").performClick()
        assertEquals(listOf("keep", "finish"), calls)
    }

    @Test
    fun the_guide_is_above_the_firefly() {
        show(TutorialStep.HOLD_BULB)
        val firefly = rule.onNode(hasContentDescription("Alert the awareness team")).fetchSemanticsNode().boundsInRoot
        val guide = rule.onNodeWithText("Hold the firefly", substring = true).fetchSemanticsNode().boundsInRoot
        assertTrue(guide.bottom <= firefly.top)
    }

    @Test
    @org.robolectric.annotation.Config(qualifiers = "w800dp-h360dp")
    fun held_sideways_the_guide_sits_beside_the_firefly_which_stays_whole_on_screen() {
        show(TutorialStep.HOLD_BULB)

        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        val firefly = rule.onNode(hasContentDescription("Alert the awareness team")).fetchSemanticsNode().boundsInRoot
        val guide = rule.onNodeWithText("Hold the firefly", substring = true).fetchSemanticsNode().boundsInRoot
        assertTrue("guide $guide beside firefly $firefly", guide.left >= firefly.right)
        assertTrue("firefly $firefly on screen $root", firefly.top >= root.top && firefly.bottom <= root.bottom)
        rule.onNodeWithText("Next").assertIsDisplayed()
    }

    @Test
    fun close_button_leaves_practice() {
        show(TutorialStep.SANDBOX)
        rule.onNodeWithContentDescriptionText("Close tour").performClick()
        assertEquals(listOf("close"), calls)
    }


    @Test
    fun the_wristband_step_asks_for_the_number_without_a_remark_on_who_reads_it() {
        show(TutorialStep.WRIST_NUMBER, GuestPhase.COMING)

        rule.onNodeWithText("Add your wristband number so the team finds you.").assertExists()
        assertEquals(0, rule.onAllNodes(androidx.compose.ui.test.hasText("Only the team can read it", substring = true)).fetchSemanticsNodes().size)
    }

    @Test
    @org.robolectric.annotation.Config(qualifiers = "w411dp-h840dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE) // Real text measurement.
    fun held_upright_the_tour_with_an_alert_fits_without_scrolling() {
        show(TutorialStep.WRIST_NUMBER, GuestPhase.COMING)

        assertEquals(0f, rule.overflow(), 0.5f)
    }

    @Test
    @org.robolectric.annotation.Config(qualifiers = "w914dp-h371dp-land")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE) // Real text measurement.
    fun held_sideways_the_tour_with_an_alert_fits_without_scrolling() {
        show(TutorialStep.WRIST_NUMBER, GuestPhase.COMING)

        assertEquals(0f, rule.overflow(), 0.5f)
    }
}

private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onNodeWithContentDescriptionText(text: String) =
    onNode(androidx.compose.ui.test.hasContentDescription(text))
