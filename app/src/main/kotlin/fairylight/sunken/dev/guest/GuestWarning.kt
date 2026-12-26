package fairylight.sunken.dev.guest

import fairylight.core.GuestAlertState
import fairylight.core.GuestPhase
import fairylight.sunken.dev.setup.SetupStep

/** What keeps a guest's call from the team or from an answer. */
enum class CallProblem {
    /** No Fairylight device in reach passes the call on. */
    NO_CONNECTION,

    /** An open call has had no answer for a while. */
    NO_ANSWER,

    /** Both at once, said in one sentence. */
    NO_CONNECTION_NO_ANSWER,
}

/** Setup problems that keep this phone from passing calls on at all. */
val SetupStep.stopsCalls: Boolean
    get() = this == SetupStep.PERMISSIONS || this == SetupStep.LOCATION || this == SetupStep.BLUETOOTH

/**
 * The one warning at the bottom of the guest home: what GuestStatus does not already say. [setup] is
 * what the mesh still needs on this phone; [unreachable]: no Fairylight device in reach passes an
 * alert on.
 */
data class GuestWarning(val setup: SetupStep?, val unreachable: Boolean) {
    /** Only what the mesh needs can be fixed here (the setup guide). */
    val fixable: Boolean get() = setup != null

    /** Whether alerts cannot leave this phone until it is fixed; everything else is a hint. */
    val urgent: Boolean get() = setup?.stopsCalls == true

    companion object {
        fun callProblem(call: GuestAlertState): CallProblem? = when {
            call.noPeersNearby && call.showFallback -> CallProblem.NO_CONNECTION_NO_ANSWER
            call.noPeersNearby -> CallProblem.NO_CONNECTION
            call.showFallback -> CallProblem.NO_ANSWER
            else -> null
        }

        /**
         * The warning for [setup] and [call]; null when there is nothing to add. While a setup problem
         * stops calls, the missing connection follows from it and is not named again.
         */
        fun of(setup: SetupStep, call: GuestAlertState): GuestWarning? {
            val missing = setup.takeIf { it != SetupStep.READY }
            val statusSaysIt = call.phase == GuestPhase.SENT || (call.phase == GuestPhase.RECEIVED && call.showFallback)
            val unreachable = call.noPeersNearby && !setup.stopsCalls && !statusSaysIt
            return if (missing == null && !unreachable) null else GuestWarning(missing, unreachable)
        }
    }
}
