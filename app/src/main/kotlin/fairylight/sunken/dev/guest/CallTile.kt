package fairylight.sunken.dev.guest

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

    /** The tile's second line: what a tap does, or how the open call is going. */
    fun subtitle(mode: TileMode, phase: GuestPhase, armed: Boolean): Int = when {
        mode == TileMode.NO_CODE -> R.string.tile_no_code
        mode == TileMode.TEAM -> R.string.tile_team
        armed -> R.string.tile_armed
        phase == GuestPhase.SENT -> R.string.guest_state_sent
        phase == GuestPhase.RECEIVED -> R.string.guest_state_received
        phase == GuestPhase.COMING -> R.string.guest_state_coming
        else -> R.string.tile_ready
    }
}
