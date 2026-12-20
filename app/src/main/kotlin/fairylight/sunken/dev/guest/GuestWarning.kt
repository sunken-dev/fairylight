package fairylight.sunken.dev.guest

import fairylight.core.GuestAlertState
import fairylight.sunken.dev.R
import fairylight.sunken.dev.setup.SetupStep
import fairylight.sunken.dev.ui.setup.setupBannerText

/** What keeps a guest's call from the team or from an answer. */
enum class CallProblem {
    /** No Fairylight device in reach passes the call on. */
    NO_CONNECTION,

    /** An open call has had no answer for a while. */
    NO_ANSWER,

    /** Both at once, said in one sentence. */
    NO_CONNECTION_NO_ANSWER,
}

/**
 * The one warning a guest sees at a time, on the guest home and (its call part) on the lock-screen
 * call screen: every problem that applies is combined into it, never shown side by side.
 * [setup] is what the mesh still needs on this phone, [call] what is wrong with the call.
 */
data class GuestWarning(val setup: SetupStep?, val call: CallProblem?) {
    /** The call's sentence among [texts]; its one argument says where to go for help. */
    val callText: Int? get() = call?.let(::homeText)

    /** Only what the mesh needs can be fixed here (the setup guide). */
    val fixable: Boolean get() = setup != null

    /**
     * The sentences of the guest home's warning, in order: a setup problem that stops calls is the
     * cause of the call's problems and comes first; a battery hint comes after them.
     */
    val texts: List<Int>
        get() {
            val setupText = setup?.let(::setupBannerText)
            return if (setup in STOPS_CALLS) listOfNotNull(setupText, callText) else listOfNotNull(callText, setupText)
        }

    companion object {
        /** Setup problems that keep this phone from passing calls on at all. */
        private val STOPS_CALLS = setOf(SetupStep.PERMISSIONS, SetupStep.LOCATION, SetupStep.BLUETOOTH)

        fun callProblem(call: GuestAlertState): CallProblem? = when {
            call.noPeersNearby && call.showFallback -> CallProblem.NO_CONNECTION_NO_ANSWER
            call.noPeersNearby -> CallProblem.NO_CONNECTION
            call.showFallback -> CallProblem.NO_ANSWER
            else -> null
        }

        /**
         * The warning for [setup] and [call]; null when nothing is wrong. While a setup problem stops
         * calls, the missing connection follows from it and is not named again.
         */
        fun of(setup: SetupStep, call: GuestAlertState): GuestWarning? {
            val missing = setup.takeIf { it != SetupStep.READY }
            val problem = callProblem(call)?.let { if (missing in STOPS_CALLS) withoutConnection(it) else it }
            return if (missing == null && problem == null) null else GuestWarning(missing, problem)
        }

        private fun withoutConnection(problem: CallProblem): CallProblem? = when (problem) {
            CallProblem.NO_CONNECTION -> null
            CallProblem.NO_ANSWER, CallProblem.NO_CONNECTION_NO_ANSWER -> CallProblem.NO_ANSWER
        }

        private fun homeText(problem: CallProblem): Int = when (problem) {
            CallProblem.NO_CONNECTION -> R.string.guest_no_peers
            CallProblem.NO_ANSWER -> R.string.guest_fallback
            CallProblem.NO_CONNECTION_NO_ANSWER -> R.string.guest_no_peers_no_answer
        }
    }
}
