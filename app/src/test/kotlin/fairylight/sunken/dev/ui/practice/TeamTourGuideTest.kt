package fairylight.sunken.dev.ui.practice

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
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

    private fun regionSaying(text: String) = rule.onNode(hasContentDescription(text) and SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))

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
