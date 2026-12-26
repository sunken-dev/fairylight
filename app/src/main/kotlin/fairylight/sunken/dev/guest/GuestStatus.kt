package fairylight.sunken.dev.guest

import fairylight.core.GuestAlertState
import fairylight.core.GuestPhase
import fairylight.sunken.dev.R
import fairylight.sunken.dev.setup.SetupStep
import fairylight.sunken.dev.ui.guest.StatusTone

/**
 * How the guest's alert is going, said large on the guest home. With [goForHelp] the guest should
 * not wait: where to go comes first and [text] is the reason; otherwise [text] comes first and
 * [detail] adds to it.
 */
data class GuestStatus(val text: Int, val tone: StatusTone, val detail: Int? = null, val goForHelp: Boolean = false) {
    companion object {
        /**
         * Null without an alert. An alert nobody has answered is never called sent while this phone
         * cannot reach anyone; an answer of the team stays true without a connection.
         */
        fun of(setup: SetupStep, alert: GuestAlertState): GuestStatus? = when (alert.phase) {
            GuestPhase.IDLE -> null
            GuestPhase.SENT -> when {
                alert.noPeersNearby || setup.stopsCalls -> actNow(R.string.guest_unreachable)
                alert.showFallback -> actNow(R.string.guest_fallback)
                else -> GuestStatus(R.string.guest_state_sent, StatusTone.PROGRESS, detail = R.string.guest_state_waiting)
            }
            GuestPhase.RECEIVED -> if (alert.showFallback) actNow(R.string.guest_nobody_coming) else GuestStatus(R.string.guest_state_received, StatusTone.PROGRESS)
            GuestPhase.COMING -> GuestStatus(R.string.guest_state_coming, StatusTone.GOOD)
            GuestPhase.RESOLVED -> GuestStatus(R.string.guest_state_resolved, StatusTone.INFO, detail = R.string.guest_resolved_detail)
        }

        private fun actNow(reason: Int) = GuestStatus(reason, StatusTone.WARNING, goForHelp = true)
    }
}
