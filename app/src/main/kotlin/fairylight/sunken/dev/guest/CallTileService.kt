package fairylight.sunken.dev.guest

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import fairylight.core.GuestPhase
import fairylight.sunken.dev.FairylightApp
import fairylight.sunken.dev.R
import fairylight.sunken.dev.event.EventMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Quick Settings tile to call the team without unlocking: a tap opens the call screen over the lock
 * screen, where the firefly has to be held (CallTile). Nothing shows beyond the tile's own text.
 */
class CallTileService : TileService() {
    private val container get() = (application as FairylightApp).container
    private var watching: Job? = null

    override fun onStartListening() {
        watching?.cancel()
        watching = mainScope().launch {
            combine(container.realTracker.state, container.radio.state, container.events.mode) { _, _, _ -> }.collect { refresh() }
        }
    }

    override fun onStopListening() {
        watching?.cancel()
        watching = null
    }

    /** Right after a cold start the stored event is read first, so a tap is never taken for "no event". */
    override fun onClick() {
        if (container.ready.value) {
            open()
        } else {
            mainScope().launch {
                container.awaitReady()
                open()
            }
        }
    }

    private fun mainScope() = CoroutineScope(container.appScope.coroutineContext + Dispatchers.Main)

    private fun open() {
        if (CallTile.onTap(mode()) != TapResult.OPEN) {
            refresh()
            return
        }
        val screen = Intent(this, LockScreenCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, screen, PendingIntent.FLAG_IMMUTABLE))
        } else {
            startOnOlderAndroid(screen)
        }
    }

    /** Before Android 14 the Intent variant is the only one there is. */
    @SuppressLint("StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    private fun startOnOlderAndroid(screen: Intent) = startActivityAndCollapse(screen)

    private fun mode(): TileMode = when (container.events.mode.value) {
        is EventMode.Guest -> TileMode.READY
        is EventMode.Team -> TileMode.TEAM
        EventMode.None -> TileMode.NO_CODE
    }

    private fun refresh() {
        val tile = qsTile ?: return
        val mode = mode()
        val call = container.realTracker.state.value
        val subtitle = getString(CallTile.subtitle(mode, call, container.radio.state.value.running))
        tile.state = when {
            mode != TileMode.READY -> Tile.STATE_UNAVAILABLE
            call.phase != GuestPhase.IDLE -> Tile.STATE_ACTIVE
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
}
