package fairylight.sunken.dev.ui.practice

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.guest.GuestHomeScreen
import fairylight.sunken.dev.ui.guest.GuestUi

/** The guest home on simulated air, with a step-by-step guide pinned to the bottom. */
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
) {
    GuestHomeScreen(
        ui = ui,
        practiceBanner = true,
        onBulbTriggered = onBulbTriggered,
        onWristNumberSubmitted = onWristNumberSubmitted,
        onOpenSettings = null,
        onClose = onClose,
        bottom = {
            when (step) {
                TutorialStep.SANDBOX -> Unit
                TutorialStep.DONE -> CoachMark(
                    title = stringResource(R.string.tutorial_done_title),
                    text = stringResource(R.string.tutorial_done),
                    primaryLabel = stringResource(R.string.tutorial_finish),
                    onPrimary = onFinish,
                    secondaryLabel = stringResource(R.string.tutorial_keep),
                    onSecondary = onKeepPractising,
                )
                else -> CoachMark(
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
        },
    )
}
