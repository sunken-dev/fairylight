package fairylight.sunken.dev.ui.practice

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import fairylight.sunken.dev.R
import fairylight.sunken.dev.team.TeamTutorialStep

/** The guide of the team tour; [onEnd] closes the tour, skipped or finished. */
@Composable
fun TeamTourGuide(step: TeamTutorialStep, onEnd: () -> Unit) {
    CoachSteps(TeamTutorialStep.entries.size, step.ordinal) { index ->
        val shown = TeamTutorialStep.entries[index]
        val done = shown == TeamTutorialStep.DONE
        CoachMark(
            title = stringResource(titleOf(shown)),
            text = stringResource(textOf(shown)),
            primaryLabel = stringResource(if (done) R.string.tutorial_finish else R.string.tutorial_skip),
            onPrimary = onEnd,
        )
    }
}

private fun titleOf(step: TeamTutorialStep): Int = when (step) {
    TeamTutorialStep.WAIT_FOR_ALERT -> R.string.team_tutorial_wait_title
    TeamTutorialStep.TAP_COMING -> R.string.team_tutorial_coming_title
    TeamTutorialStep.REPORT_SIGHTING -> R.string.team_tutorial_sighting_title
    TeamTutorialStep.DONE -> R.string.tutorial_done_title
}

private fun textOf(step: TeamTutorialStep): Int = when (step) {
    TeamTutorialStep.WAIT_FOR_ALERT -> R.string.team_tutorial_wait
    TeamTutorialStep.TAP_COMING -> R.string.team_tutorial_coming
    TeamTutorialStep.REPORT_SIGHTING -> R.string.team_tutorial_sighting
    TeamTutorialStep.DONE -> R.string.team_tutorial_done
}
