package fairylight.sunken.dev.ui.practice

import fairylight.core.GuestAlertState
import fairylight.core.GuestPhase
import fairylight.sunken.dev.ui.guest.GuestUi
import org.junit.Assert.assertEquals
import org.junit.Test

class TutorialStepTest {
    private fun ui(phase: GuestPhase, wristSent: Boolean = false) = GuestUi(GuestAlertState(phase = phase), wristSent)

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
    fun restored_guide_restarts_when_practice_world_is_new() {
        assertEquals(TutorialStep.HOLD_BULB, settleTutorialStep(TutorialStep.WRIST_NUMBER, ui(GuestPhase.IDLE)))
        assertEquals(TutorialStep.HOLD_BULB, settleTutorialStep(TutorialStep.WATCH_STATES, ui(GuestPhase.IDLE)))
        assertEquals(TutorialStep.SANDBOX, settleTutorialStep(TutorialStep.SANDBOX, ui(GuestPhase.IDLE)))
    }

    @Test
    fun next_button_advances_one_step() {
        assertEquals(TutorialStep.WATCH_STATES, TutorialStep.HOLD_BULB.next())
        assertEquals(TutorialStep.WRIST_NUMBER, TutorialStep.WATCH_STATES.next())
        assertEquals(TutorialStep.DONE, TutorialStep.WRIST_NUMBER.next())
        assertEquals(TutorialStep.DONE, TutorialStep.DONE.next())
    }
}
