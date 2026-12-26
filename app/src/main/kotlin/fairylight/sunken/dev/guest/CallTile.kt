package fairylight.sunken.dev.guest

import fairylight.core.GuestAlertState
import fairylight.core.GuestPhase
import fairylight.sunken.dev.R
import fairylight.sunken.dev.event.EventMode
import fairylight.sunken.dev.setup.SetupStep

/** What the lock-screen tile can do on this phone. */
enum class TileMode { NO_CODE, TEAM, BEACON, READY }

enum class TapResult { OPEN, NOTHING }

/**
 * The lock-screen tile's rules (spec: lock-screen call). A stray touch must never call: a tap only
 * opens the call screen over the lock screen, where the firefly has to be held (LockScreenCallScreen).
 */
object CallTile {
    /** A guest phone can call (also a team phone in guest mode); a team phone, a beacon and a phone without an event cannot. */
    fun modeOf(mode: EventMode): TileMode = when (mode) {
        is EventMode.Guest -> TileMode.READY
        is EventMode.Team -> TileMode.TEAM
        is EventMode.Beacon -> TileMode.BEACON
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
        mode == TileMode.BEACON -> R.string.tile_beacon
        call.phase == GuestPhase.IDLE -> R.string.tile_ready
        call.phase == GuestPhase.RESOLVED -> R.string.tile_resolved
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

    /**
     * The status on the lock-screen call screen: how the call is going, as on the tile, and while a
     * setup problem keeps this phone from passing calls on (GuestWarning), that problem with what
     * can be done about it from the lock screen; then the missing connection follows from it and is
     * not named. Empty: nothing to say.
     */
    fun lockScreenStatus(call: GuestAlertState, radioRunning: Boolean, setup: SetupStep): List<Int> {
        val fix = lockScreenFix(setup)
        val open = call.phase != GuestPhase.IDLE
        if (fix == null) return if (open) listOf(subtitle(TileMode.READY, call, radioRunning)) else emptyList()
        val progress = when {
            !open -> null
            call.showFallback -> R.string.tile_no_answer
            call.phase == GuestPhase.SENT -> R.string.lock_not_sent
            call.phase == GuestPhase.RECEIVED -> R.string.tile_received
            call.phase == GuestPhase.RESOLVED -> R.string.tile_resolved
            else -> R.string.tile_coming
        }
        return listOfNotNull(progress, fix)
    }

    /** The setup problems that stop calls, as the lock screen says them; null for the rest, which are for the app. */
    private fun lockScreenFix(setup: SetupStep): Int? = when (setup) {
        SetupStep.PERMISSIONS -> R.string.lock_permissions
        SetupStep.LOCATION -> R.string.lock_location
        SetupStep.BLUETOOTH -> R.string.lock_bluetooth
        SetupStep.BATTERY, SetupStep.VENDOR, SetupStep.READY -> null
    }
}
