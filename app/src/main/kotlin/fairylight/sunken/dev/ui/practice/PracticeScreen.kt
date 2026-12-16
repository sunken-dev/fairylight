package fairylight.sunken.dev.ui.practice

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.guest.GuestHomeScreen
import fairylight.sunken.dev.ui.guest.GuestUi
import fairylight.sunken.dev.ui.common.TallestOf

/** The guest home on simulated air, with the step-by-step guide at the top and the practice note at the bottom. */
@Composable
fun PracticeScreen(
    ui: GuestUi,
    step: TutorialStep,
    onBulbTriggered: () -> Unit,
    onWristNumberSubmitted: (String) -> Unit,
    onNext: () -> Unit,
    onSkip: () -> Unit,
    onFinish: () -> Unit,
    onKeepPractising: () -> Unit,
    onClose: () -> Unit,
    onImOkay: () -> Unit = {},
) {
    GuestHomeScreen(
        ui = ui,
        practiceBanner = true,
        onBulbTriggered = onBulbTriggered,
        onWristNumberSubmitted = onWristNumberSubmitted,
        onImOkay = onImOkay,
        onOpenSettings = null,
        onClose = onClose,
        guide = if (step == TutorialStep.SANDBOX) null else {
            {
                // Every step in the room of the longest one, so the screen never moves between steps.
                val steps = GUIDED_STEPS
                TallestOf(steps.size, steps.indexOf(step).coerceAtLeast(0)) { index -> StepGuide(steps[index], onNext, onSkip, onFinish, onKeepPractising) }
            }
        },
    )
}

private val GUIDED_STEPS = listOf(TutorialStep.HOLD_BULB, TutorialStep.WATCH_STATES, TutorialStep.WRIST_NUMBER, TutorialStep.DONE)

@Composable
private fun StepGuide(step: TutorialStep, onNext: () -> Unit, onSkip: () -> Unit, onFinish: () -> Unit, onKeepPractising: () -> Unit) {
    if (step == TutorialStep.DONE) {
        CoachMark(
            title = stringResource(R.string.tutorial_done_title),
            text = stringResource(R.string.tutorial_done),
            primaryLabel = stringResource(R.string.tutorial_finish),
            onPrimary = onFinish,
            secondaryLabel = stringResource(R.string.tutorial_keep),
            onSecondary = onKeepPractising,
        )
    } else {
        CoachMark(
            title = null,
            text = stringResource(
                when (step) {
                    TutorialStep.HOLD_BULB -> R.string.tutorial_hold
                    TutorialStep.WATCH_STATES -> R.string.tutorial_watch
                    else -> R.string.tutorial_wrist
                },
            ),
            primaryLabel = stringResource(R.string.action_next),
            onPrimary = onNext,
            secondaryLabel = stringResource(R.string.tutorial_skip),
            onSecondary = onSkip,
        )
    }
}
