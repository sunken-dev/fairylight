package fairylight.sunken.dev.ui.practice

import fairylight.core.GuestAlertState
import fairylight.core.GuestPhase
import fairylight.sunken.dev.ui.guest.GuestUi
import org.junit.Assert.assertEquals
import org.junit.Test

class TutorialStepTest {
    private fun ui(phase: GuestPhase, wristSent: Boolean = false) = GuestUi(GuestAlertState(phase = phase), wristSent, canAddWristNumber = true)

    @Test
    fun holding_the_bulb_moves_on_to_watching_states() {
        assertEquals(TutorialStep.WATCH_STATES, nextTutorialStep(TutorialStep.HOLD_BULB, ui(GuestPhase.SENT)))
        assertEquals(TutorialStep.HOLD_BULB, nextTutorialStep(TutorialStep.HOLD_BULB, ui(GuestPhase.IDLE)))
    }

    @Test
    fun someone_coming_moves_on_to_wrist_number() {
        assertEquals(TutorialStep.WATCH_STATES, nextTutorialStep(TutorialStep.WATCH_STATES, ui(GuestPhase.RECEIVED)))
        assertEquals(TutorialStep.WRIST_NUMBER, nextTutorialStep(TutorialStep.WATCH_STATES, ui(GuestPhase.COMING)))
    }

    @Test
    fun sending_wrist_number_finishes() {
        assertEquals(TutorialStep.DONE, nextTutorialStep(TutorialStep.WRIST_NUMBER, ui(GuestPhase.COMING, wristSent = true)))
    }

    @Test
    fun done_and_sandbox_stay() {
        assertEquals(TutorialStep.DONE, nextTutorialStep(TutorialStep.DONE, ui(GuestPhase.IDLE)))
        assertEquals(TutorialStep.SANDBOX, nextTutorialStep(TutorialStep.SANDBOX, ui(GuestPhase.SENT)))
    }

    @Test
    fun settling_skips_steps_already_done() {
        assertEquals(TutorialStep.DONE, settleTutorialStep(TutorialStep.WATCH_STATES, ui(GuestPhase.COMING, wristSent = true)))
        assertEquals(TutorialStep.DONE, settleTutorialStep(TutorialStep.HOLD_BULB, ui(GuestPhase.COMING, wristSent = true)))
    }

    @Test
    fun next_while_idle_moves_on_and_stays() {
        val idle = ui(GuestPhase.IDLE)
        assertEquals(TutorialStep.WATCH_STATES, settleTutorialStep(TutorialStep.HOLD_BULB.next(), idle))
        assertEquals(TutorialStep.WRIST_NUMBER, settleTutorialStep(TutorialStep.WATCH_STATES.next(), idle))
    }

    @Test
    fun tutorial_view_model_starts_at_first_step_and_settles() {
        val vm = TutorialViewModel()
        assertEquals(TutorialStep.HOLD_BULB, vm.step.value)
        vm.next()
        vm.settle(ui(GuestPhase.IDLE))
        assertEquals(TutorialStep.WATCH_STATES, vm.step.value)
        vm.settle(ui(GuestPhase.COMING, wristSent = true))
        assertEquals(TutorialStep.DONE, vm.step.value)
        vm.keepPractising()
        assertEquals(TutorialStep.SANDBOX, vm.step.value)
    }

    @Test
    fun next_button_advances_one_step() {
        assertEquals(TutorialStep.WATCH_STATES, TutorialStep.HOLD_BULB.next())
        assertEquals(TutorialStep.WRIST_NUMBER, TutorialStep.WATCH_STATES.next())
        assertEquals(TutorialStep.DONE, TutorialStep.WRIST_NUMBER.next())
        assertEquals(TutorialStep.DONE, TutorialStep.DONE.next())
    }
}
