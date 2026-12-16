package fairylight.sunken.dev.guest

import fairylight.core.GuestAlertState
import fairylight.core.GuestPhase
import fairylight.sunken.dev.R

/** What the lock-screen tile can do on this phone. */
enum class TileMode { NO_CODE, TEAM, READY }

enum class TapResult { OPEN, NOTHING }

/**
 * The lock-screen tile's rules (spec: lock-screen call). A stray touch must never call: a tap only
 * opens the call screen over the lock screen, where the firefly has to be held (LockScreenCallScreen).
 */
object CallTile {
    fun onTap(mode: TileMode): TapResult = if (mode == TileMode.READY) TapResult.OPEN else TapResult.NOTHING

    /**
     * The tile's second line: what a tap does, or how the open call is going, with the warnings the
     * guest home shows. Without a running radio a call waits on this phone until the app is opened.
     */
    fun subtitle(mode: TileMode, call: GuestAlertState, radioRunning: Boolean): Int = when {
        mode == TileMode.NO_CODE -> R.string.tile_no_code
        mode == TileMode.TEAM -> R.string.tile_team
        call.phase == GuestPhase.IDLE -> R.string.tile_ready
        !radioRunning && call.phase == GuestPhase.SENT -> R.string.tile_open_app
        call.noPeersNearby -> R.string.tile_no_phone
        call.showFallback -> R.string.tile_no_answer
        call.phase == GuestPhase.SENT -> R.string.tile_sent
        call.phase == GuestPhase.RECEIVED -> R.string.tile_received
        else -> R.string.guest_state_coming
    }
}
