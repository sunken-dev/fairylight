package fairylight.sunken.dev.guest

import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import fairylight.core.GuestPhase
import fairylight.sunken.dev.FairylightApp
import fairylight.sunken.dev.R
import fairylight.sunken.dev.event.EventMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Quick Settings tile to call the team without unlocking: tap once to arm, again within 4 s to
 * call (CallTile). Nothing shows on the lock screen beyond the tile's own text.
 */
class CallTileService : TileService() {
    private val container get() = (application as FairylightApp).container
    private val caller by lazy { GuestCaller(container.realNode, container.realTracker, { container.currentEventId.value }, container.radio::strongestAnchorZone) }
    private val handler = Handler(Looper.getMainLooper())
    private var armedUntil: Long? = null
    private var watching: Job? = null

    override fun onStartListening() {
        watching = CoroutineScope(container.appScope.coroutineContext + kotlinx.coroutines.Dispatchers.Main).launch {
            container.realTracker.state.collect { refresh() }
        }
    }

    override fun onStopListening() {
        watching?.cancel()
        watching = null
    }

    override fun onClick() {
        val now = SystemClock.elapsedRealtime()
        when (CallTile.onTap(mode(), callOpen = !caller.canCall(), armedUntil, now)) {
            TapResult.ARM -> {
                armedUntil = now + CallTile.ARM_MILLIS
                vibrate(longArrayOf(0, 40))
                handler.postDelayed({ refresh() }, CallTile.ARM_MILLIS + 50)
            }
            TapResult.CALL -> {
                armedUntil = null
                container.appScope.launch { if (caller.call()) vibrate(longArrayOf(0, 80, 120, 80)) }
            }
            TapResult.NOTHING -> Unit
        }
        refresh()
    }

    private fun mode(): TileMode = when (container.events.mode.value) {
        is EventMode.Guest -> TileMode.READY
        is EventMode.Team -> TileMode.TEAM
        EventMode.None -> TileMode.NO_CODE
    }

    private fun refresh() {
        val tile = qsTile ?: return
        val mode = mode()
        val armed = armedUntil?.let { SystemClock.elapsedRealtime() <= it } == true
        if (!armed) armedUntil = null
        val phase = container.realTracker.state.value.phase
        tile.label = getString(R.string.tile_label)
        tile.state = when {
            mode != TileMode.READY -> Tile.STATE_UNAVAILABLE
            armed || phase != GuestPhase.IDLE -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) tile.subtitle = getString(CallTile.subtitle(mode, phase, armed))
        tile.updateTile()
    }

    private fun vibrate(pattern: LongArray) {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Vibrator::class.java)
        }
        if (vibrator.hasVibrator()) vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
    }
}
