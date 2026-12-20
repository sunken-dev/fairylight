package fairylight.sunken.dev.ui.practice

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import fairylight.sunken.dev.ui.common.controlsInLiveRegions
import fairylight.sunken.dev.ui.common.liveAreaSaying
import fairylight.sunken.dev.ui.common.said
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.sunken.dev.team.TeamTutorialStep
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TeamTourGuideTest {
    @get:Rule
    val rule = createComposeRule()

    private fun regionSaying(text: String) = rule.onNode(liveAreaSaying(text))

    @Test
    fun the_next_step_is_announced_by_the_live_region_of_the_step_before() {
        var step by mutableStateOf(TeamTutorialStep.WAIT_FOR_ALERT)
        rule.setContent { FairylightTheme { TeamTourGuide(step, onEnd = {}) } }
        val before = regionSaying("An alert arrives in a moment. On duty, your phone would ring.").fetchSemanticsNode().id

        step = TeamTutorialStep.TAP_COMING
        rule.waitForIdle()

        val after = regionSaying("Tap “I'm coming”. The guest sees someone is on the way.").fetchSemanticsNode().id
        assertEquals(before, after)
    }

    @Test
    fun every_step_has_a_title_that_is_read_before_its_text() {
        var step by mutableStateOf(TeamTutorialStep.WAIT_FOR_ALERT)
        rule.setContent { FairylightTheme { TeamTourGuide(step, onEnd = {}) } }

        val titles = mapOf(
            TeamTutorialStep.WAIT_FOR_ALERT to "First alert",
            TeamTutorialStep.TAP_COMING to "I'm coming",
            TeamTutorialStep.REPORT_SIGHTING to "Report someone",
            TeamTutorialStep.DONE to "You're ready",
        )
        titles.forEach { (shown, title) ->
            step = shown
            rule.waitForIdle()
            val said = rule.onNode(liveAreaSaying(title)).fetchSemanticsNode().said()
            assertTrue(said, said.startsWith(title))
        }
    }

    @Test
    fun the_buttons_are_stops_of_their_own_outside_the_live_region() {
        rule.setContent { FairylightTheme { TeamTourGuide(TeamTutorialStep.DONE, onEnd = {}) } }

        assertEquals(emptyList<String>(), rule.controlsInLiveRegions())
        rule.onNode(hasText("Finish") and hasClickAction()).assertExists()
    }

    @Test
    fun skip_ends_the_tour_and_finish_ends_it_when_done() {
        var ended = 0
        var step by mutableStateOf(TeamTutorialStep.WAIT_FOR_ALERT)
        rule.setContent { FairylightTheme { TeamTourGuide(step, onEnd = { ended++ }) } }

        rule.onNodeWithText("Skip").performClick()
        step = TeamTutorialStep.DONE
        rule.waitForIdle()
        rule.onNodeWithText("Finish").performClick()

        assertEquals(2, ended)
    }
}
