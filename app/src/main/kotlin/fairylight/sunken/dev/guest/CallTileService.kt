package fairylight.sunken.dev.guest

import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import fairylight.core.GuestPhase
import fairylight.sunken.dev.FairylightApp
import fairylight.sunken.dev.R
import fairylight.sunken.dev.event.EventMode
import fairylight.sunken.dev.haptics.TileHaptics
import fairylight.sunken.dev.service.MeshService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Quick Settings tile to call the team without unlocking: tap once to arm, again within 4 s to
 * call (CallTile). Nothing shows on the lock screen beyond the tile's own text.
 */
class CallTileService : TileService() {
    private val container get() = (application as FairylightApp).container
    private val haptics by lazy { TileHaptics(this) }
    private val handler = Handler(Looper.getMainLooper())
    private var armedUntil: Long? = null
    private var watching: Job? = null

    override fun onStartListening() {
        watching?.cancel()
        watching = CoroutineScope(container.appScope.coroutineContext + Dispatchers.Main).launch {
            combine(container.realTracker.state, container.radio.state) { _, _ -> }.collect { refresh() }
        }
    }

    override fun onStopListening() {
        watching?.cancel()
        watching = null
        handler.removeCallbacksAndMessages(null)
    }

    override fun onClick() {
        val now = SystemClock.elapsedRealtime()
        when (CallTile.onTap(mode(), callOpen = !container.guestCaller.canCall(), armedUntil, now)) {
            TapResult.ARM -> {
                armedUntil = now + CallTile.ARM_MILLIS
                haptics.armed()
                handler.removeCallbacksAndMessages(null)
                handler.postDelayed({ refresh() }, CallTile.ARM_MILLIS + 50)
            }
            TapResult.CALL -> {
                armedUntil = null
                container.appScope.launch { call() }
            }
            TapResult.NOTHING -> Unit
        }
        refresh()
    }

    /**
     * The mesh only runs in its service, which a phone restart, the system or "Switch off" may have
     * stopped: the call starts it, and only a running radio earns the "sent" vibration. Otherwise the
     * tile asks to open the app, which sends the stored call.
     */
    private suspend fun call() {
        container.settings.clearSwitchOff()
        try {
            MeshService.start(this)
        } catch (_: IllegalStateException) {
            // Android may refuse to start a service from the background; the app sends the call when opened.
        }
        if (!container.guestCaller.call()) return
        val running = withTimeoutOrNull(RADIO_WAIT_MILLIS) { container.radio.state.first { it.running } } != null
        if (running) haptics.sent()
        withContext(Dispatchers.Main) { refresh() }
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
        val call = container.realTracker.state.value
        val subtitle = getString(CallTile.subtitle(mode, call, armed, container.radio.state.value.running))
        tile.state = when {
            mode != TileMode.READY -> Tile.STATE_UNAVAILABLE
            armed || call.phase != GuestPhase.IDLE -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.label = getString(R.string.tile_label)
            tile.subtitle = subtitle
        } else {
            // No subtitle before Android 10: the hint takes the label's place.
            tile.label = subtitle
        }
        tile.updateTile()
    }

    private companion object {
        const val RADIO_WAIT_MILLIS = 3_000L
    }
}
