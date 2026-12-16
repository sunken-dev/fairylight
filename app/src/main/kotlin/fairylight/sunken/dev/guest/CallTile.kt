package fairylight.sunken.dev.guest

import fairylight.core.GuestAlertState
import fairylight.core.GuestPhase
import fairylight.sunken.dev.R

/** What the lock-screen tile can do on this phone. */
enum class TileMode { NO_CODE, TEAM, READY }

enum class TapResult { ARM, CALL, NOTHING }

/**
 * The lock-screen tile's rules (spec: lock-screen call). A stray touch must never call: the first
 * tap only arms the tile, a second tap within [ARM_MILLIS] sends the call.
 */
object CallTile {
    const val ARM_MILLIS = 4_000L

    fun onTap(mode: TileMode, callOpen: Boolean, armedUntil: Long?, now: Long): TapResult = when {
        mode != TileMode.READY || callOpen -> TapResult.NOTHING
        armedUntil != null && now <= armedUntil -> TapResult.CALL
        else -> TapResult.ARM
    }

    /**
     * The tile's second line: what a tap does, or how the open call is going, with the warnings the
     * guest home shows. Without a running radio a call waits on this phone until the app is opened.
     */
    fun subtitle(mode: TileMode, call: GuestAlertState, armed: Boolean, radioRunning: Boolean): Int = when {
        mode == TileMode.NO_CODE -> R.string.tile_no_code
        mode == TileMode.TEAM -> R.string.tile_team
        armed -> R.string.tile_armed
        call.phase == GuestPhase.IDLE -> R.string.tile_ready
        !radioRunning && call.phase == GuestPhase.SENT -> R.string.tile_open_app
        call.noPeersNearby -> R.string.tile_no_phone
        call.showFallback -> R.string.tile_no_answer
        call.phase == GuestPhase.SENT -> R.string.tile_sent
        call.phase == GuestPhase.RECEIVED -> R.string.tile_received
        else -> R.string.guest_state_coming
    }
}
