package fairylight.sunken.dev.guest

import fairylight.core.GuestAlertState
import fairylight.core.GuestPhase
import fairylight.sunken.dev.R
import fairylight.sunken.dev.event.EventMode

/** What the lock-screen tile can do on this phone. */
enum class TileMode { NO_CODE, TEAM, READY }

enum class TapResult { OPEN, NOTHING }

/**
 * The lock-screen tile's rules (spec: lock-screen call). A stray touch must never call: a tap only
 * opens the call screen over the lock screen, where the firefly has to be held (LockScreenCallScreen).
 */
object CallTile {
    /** A guest phone can call (also a team phone in guest mode); a team phone and a phone without an event cannot. */
    fun modeOf(mode: EventMode): TileMode = when (mode) {
        is EventMode.Guest -> TileMode.READY
        is EventMode.Team -> TileMode.TEAM
        EventMode.None -> TileMode.NO_CODE
    }

    fun onTap(mode: TileMode): TapResult = if (mode == TileMode.READY) TapResult.OPEN else TapResult.NOTHING

    /**
     * The tile's second line: what a tap does, or how the open call is going, with the call's
     * problems combined as on the guest home (GuestWarning). Without a running radio a call waits
     * on this phone until the app is opened.
     */
    fun subtitle(mode: TileMode, call: GuestAlertState, radioRunning: Boolean): Int = when {
        mode == TileMode.NO_CODE -> R.string.tile_no_code
        mode == TileMode.TEAM -> R.string.tile_team
        call.phase == GuestPhase.IDLE -> R.string.tile_ready
        !radioRunning && call.phase == GuestPhase.SENT -> R.string.tile_open_app
        else -> when (GuestWarning.callProblem(call)) {
            CallProblem.NO_CONNECTION_NO_ANSWER -> R.string.tile_no_connection_no_answer
            CallProblem.NO_CONNECTION -> R.string.tile_no_connection
            CallProblem.NO_ANSWER -> R.string.tile_no_answer
            null -> when (call.phase) {
                GuestPhase.SENT -> R.string.tile_sent
                GuestPhase.RECEIVED -> R.string.tile_received
                else -> R.string.tile_coming
            }
        }
    }
}
