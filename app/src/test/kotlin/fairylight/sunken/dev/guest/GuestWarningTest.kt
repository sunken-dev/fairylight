package fairylight.sunken.dev.guest

import fairylight.core.GuestAlertState
import fairylight.core.GuestPhase
import fairylight.sunken.dev.setup.SetupStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GuestWarningTest {
    private val stopsCalls = listOf(SetupStep.PERMISSIONS, SetupStep.LOCATION, SetupStep.BLUETOOTH)

    private fun call(noPeers: Boolean = false, noAnswer: Boolean = false, phase: GuestPhase = GuestPhase.SENT) =
        GuestAlertState(phase = phase, noPeersNearby = noPeers, showFallback = noAnswer)

    @Test
    fun nothing_wrong_shows_no_warning() {
        assertNull(GuestWarning.of(SetupStep.READY, call()))
        assertNull(GuestWarning.of(SetupStep.READY, call(phase = GuestPhase.IDLE)))
    }

    @Test
    fun a_missing_connection_is_named_before_an_alert_and_after_the_teams_answer() {
        for (phase in listOf(GuestPhase.IDLE, GuestPhase.RECEIVED, GuestPhase.COMING)) {
            assertEquals("$phase", GuestWarning(setup = null, unreachable = true), GuestWarning.of(SetupStep.READY, call(noPeers = true, phase = phase)))
        }
    }

    @Test
    fun what_the_status_already_says_is_not_said_again() {
        assertNull(GuestWarning.of(SetupStep.READY, call(noPeers = true)))
        assertNull(GuestWarning.of(SetupStep.READY, call(noAnswer = true)))
        assertNull(GuestWarning.of(SetupStep.READY, call(noPeers = true, noAnswer = true, phase = GuestPhase.RECEIVED)))
    }

    @Test
    fun a_setup_problem_that_stops_calls_hides_the_missing_connection_it_causes() {
        for (step in stopsCalls) {
            assertEquals("$step", GuestWarning(setup = step, unreachable = false), GuestWarning.of(step, call(noPeers = true, phase = GuestPhase.IDLE)))
        }
    }

    @Test
    fun only_what_stops_alerts_is_urgent() {
        val urgent = SetupStep.entries.filter { GuestWarning.of(it, call(noPeers = true, phase = GuestPhase.IDLE))?.urgent == true }

        assertEquals(stopsCalls, urgent)
    }

    @Test
    fun only_a_setup_problem_can_be_fixed() {
        assertEquals(true, GuestWarning.of(SetupStep.BATTERY, call())?.fixable)
        assertEquals(false, GuestWarning.of(SetupStep.READY, call(noPeers = true, phase = GuestPhase.IDLE))?.fixable)
    }

    @Test
    fun the_calls_problem_combines_not_reachable_and_no_answer() {
        val problems = listOf(call(), call(noPeers = true), call(noAnswer = true), call(noPeers = true, noAnswer = true)).map(GuestWarning::callProblem)

        assertEquals(listOf(null, CallProblem.NO_CONNECTION, CallProblem.NO_ANSWER, CallProblem.NO_CONNECTION_NO_ANSWER), problems)
    }
}
