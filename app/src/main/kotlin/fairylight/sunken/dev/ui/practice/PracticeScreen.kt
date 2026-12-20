package fairylight.sunken.dev.ui.practice

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.guest.GuestHomeScreen
import fairylight.sunken.dev.ui.guest.GuestUi
import fairylight.sunken.dev.ui.guest.goForHelp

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
    // The tour's help point is its first zone, the bar.
    val helpPoint = stringArrayResource(R.array.team_tour_zones).first()
    GuestHomeScreen(
        ui = ui,
        practiceBanner = true,
        helpPoint = helpPoint,
        onBulbTriggered = onBulbTriggered,
        onWristNumberSubmitted = onWristNumberSubmitted,
        onImOkay = onImOkay,
        onOpenSettings = null,
        onClose = onClose,
        guide = if (step == TutorialStep.SANDBOX) null else {
            {
                val steps = GUIDED_STEPS
                val current = steps.indexOf(step).coerceAtLeast(0)
                CoachSteps(steps.size, current) { index ->
                    val guide = guideOf(steps[index])
                    val done = steps[index] == TutorialStep.DONE
                    CoachMark(
                        title = stringResource(guide.title),
                        text = if (done) stringResource(guide.text, goForHelp(helpPoint)) else stringResource(guide.text),
                        primaryLabel = stringResource(guide.primary),
                        onPrimary = if (done) onFinish else onNext,
                        secondaryLabel = stringResource(guide.secondary),
                        onSecondary = if (done) onKeepPractising else onSkip,
                    )
                }
            }
        },
    )
}

private val GUIDED_STEPS = listOf(TutorialStep.HOLD_BULB, TutorialStep.WATCH_STATES, TutorialStep.WRIST_NUMBER, TutorialStep.DONE)

private class Guide(val title: Int, val text: Int, val primary: Int, val secondary: Int)

private fun guideOf(step: TutorialStep): Guide = when (step) {
    TutorialStep.DONE -> Guide(R.string.tutorial_done_title, R.string.tutorial_done, R.string.tutorial_finish, R.string.tutorial_keep)
    TutorialStep.HOLD_BULB -> Guide(R.string.tutorial_hold_title, R.string.tutorial_hold, R.string.action_next, R.string.tutorial_skip)
    TutorialStep.WATCH_STATES -> Guide(R.string.tutorial_watch_title, R.string.tutorial_watch, R.string.action_next, R.string.tutorial_skip)
    else -> Guide(R.string.tutorial_wrist_title, R.string.tutorial_wrist, R.string.action_next, R.string.tutorial_skip)
}
