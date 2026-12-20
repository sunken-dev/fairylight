package fairylight.sunken.dev.guest

import fairylight.core.GuestAlertState
import fairylight.core.GuestPhase
import fairylight.sunken.dev.R
import fairylight.sunken.dev.setup.SetupStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GuestWarningTest {
    private fun call(noPeers: Boolean = false, noAnswer: Boolean = false) =
        GuestAlertState(phase = GuestPhase.SENT, noPeersNearby = noPeers, showFallback = noAnswer)

    @Test
    fun nothing_wrong_shows_no_warning() {
        val warning = GuestWarning.of(SetupStep.READY, call())

        assertNull(warning)
    }

    @Test
    fun each_problem_alone_says_only_itself() {
        val texts = listOf(
            GuestWarning.of(SetupStep.READY, call(noPeers = true)),
            GuestWarning.of(SetupStep.READY, call(noAnswer = true)),
            GuestWarning.of(SetupStep.BLUETOOTH, call()),
        ).map { it?.texts }

        assertEquals(listOf(listOf(R.string.guest_no_peers), listOf(R.string.guest_fallback), listOf(R.string.banner_bluetooth)), texts)
    }

    @Test
    fun not_reachable_and_no_answer_are_one_message() {
        val warning = GuestWarning.of(SetupStep.READY, call(noPeers = true, noAnswer = true))

        assertEquals(GuestWarning(setup = null, call = CallProblem.NO_CONNECTION_NO_ANSWER), warning)
        assertEquals(listOf(R.string.guest_no_peers_no_answer), warning?.texts)
    }

    @Test
    fun a_setup_problem_that_stops_calls_comes_first_and_hides_the_missing_connection_it_causes() {
        val warnings = listOf(SetupStep.PERMISSIONS, SetupStep.LOCATION, SetupStep.BLUETOOTH).map { step ->
            GuestWarning.of(step, call(noPeers = true, noAnswer = true))
        }

        assertEquals(
            listOf(
                listOf(R.string.banner_permissions, R.string.guest_fallback),
                listOf(R.string.banner_location, R.string.guest_fallback),
                listOf(R.string.banner_bluetooth, R.string.guest_fallback),
            ),
            warnings.map { it?.texts },
        )
        assertEquals(listOf(R.string.banner_bluetooth), GuestWarning.of(SetupStep.BLUETOOTH, call(noPeers = true))?.texts)
    }

    @Test
    fun a_battery_hint_comes_after_the_calls_problem() {
        val battery = GuestWarning.of(SetupStep.BATTERY, call(noPeers = true, noAnswer = true))
        val vendor = GuestWarning.of(SetupStep.VENDOR, call(noAnswer = true))

        assertEquals(listOf(R.string.guest_no_peers_no_answer, R.string.banner_battery), battery?.texts)
        assertEquals(listOf(R.string.guest_fallback, R.string.banner_vendor), vendor?.texts)
    }

    @Test
    fun only_a_setup_problem_can_be_fixed() {
        val fixable = listOf(
            GuestWarning.of(SetupStep.BATTERY, call(noAnswer = true)),
            GuestWarning.of(SetupStep.READY, call(noPeers = true, noAnswer = true)),
        ).map { it?.fixable }

        assertEquals(listOf(true, false), fixable)
    }

    @Test
    fun the_calls_problem_combines_not_reachable_and_no_answer() {
        val problems = listOf(call(), call(noPeers = true), call(noAnswer = true), call(noPeers = true, noAnswer = true)).map(GuestWarning::callProblem)

        assertEquals(listOf(null, CallProblem.NO_CONNECTION, CallProblem.NO_ANSWER, CallProblem.NO_CONNECTION_NO_ANSWER), problems)
    }

    @Test
    fun the_call_text_is_the_calls_sentence_among_the_texts() {
        val withSetup = GuestWarning.of(SetupStep.BATTERY, call(noAnswer = true))
        val setupOnly = GuestWarning.of(SetupStep.BATTERY, call())

        assertEquals(R.string.guest_fallback, withSetup?.callText)
        assertEquals(true, withSetup?.callText in withSetup!!.texts)
        assertNull(setupOnly?.callText)
    }
}
