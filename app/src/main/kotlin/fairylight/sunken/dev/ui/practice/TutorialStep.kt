package fairylight.sunken.dev.ui.practice

import fairylight.core.GuestPhase
import fairylight.sunken.dev.ui.guest.GuestUi

/** Guided practice; SANDBOX means the guide is closed and the guest practises freely. */
enum class TutorialStep {
    HOLD_BULB, WATCH_STATES, WRIST_NUMBER, DONE, SANDBOX;

    fun next(): TutorialStep = when (this) {
        HOLD_BULB -> WATCH_STATES
        WATCH_STATES -> WRIST_NUMBER
        WRIST_NUMBER, DONE -> DONE
        SANDBOX -> SANDBOX
    }
}

/**
 * Moves the guide on as far as the guest's progress allows, and restarts it when the
 * practice world is new (e.g. after the app was closed) while the guide was mid-way.
 */
fun settleTutorialStep(current: TutorialStep, ui: GuestUi): TutorialStep {
    if (ui.alert.phase == GuestPhase.IDLE && (current == TutorialStep.WATCH_STATES || current == TutorialStep.WRIST_NUMBER)) {
        return TutorialStep.HOLD_BULB
    }
    var step = current
    while (true) {
        val next = nextTutorialStep(step, ui)
        if (next == step) return step
        step = next
    }
}

/** Moves the guide on by one step once the guest has done what the current step asks. */
fun nextTutorialStep(current: TutorialStep, ui: GuestUi): TutorialStep = when {
    current == TutorialStep.HOLD_BULB && ui.alert.phase != GuestPhase.IDLE -> TutorialStep.WATCH_STATES
    current == TutorialStep.WATCH_STATES && ui.alert.phase == GuestPhase.COMING -> TutorialStep.WRIST_NUMBER
    current == TutorialStep.WRIST_NUMBER && ui.wristNumberSent -> TutorialStep.DONE
    else -> current
}
