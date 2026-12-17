package fairylight.sunken.dev.guest

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fairylight.sunken.dev.FairylightApp
import fairylight.sunken.dev.haptics.TileHaptics
import fairylight.sunken.dev.service.MeshService
import fairylight.sunken.dev.ui.guest.HOLD_START_MILLIS
import fairylight.sunken.dev.ui.guest.LockScreenCallScreen
import fairylight.sunken.dev.ui.theme.FairylightTheme
import fairylight.sunken.dev.ui.theme.enableDarkEdgeToEdge
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Shown over the lock screen when the tile is tapped: hold the firefly to call (LockScreenCallScreen).
 * Not in recents and gone once the phone is locked again or the screen is left.
 */
class LockScreenCallActivity : ComponentActivity() {
    private val container get() = (application as FairylightApp).container
    private val haptics by lazy { TileHaptics(applicationContext) }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableDarkEdgeToEdge()
        super.onCreate(savedInstanceState)
        // The manifest covers Android 8.1+; Android 8.0 has only the window flag.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }
        val timing = holdTiming(getSystemService(AccessibilityManager::class.java))
        setContent {
            FairylightTheme {
                val call by container.realTracker.state.collectAsStateWithLifecycle()
                val radio by container.radio.state.collectAsStateWithLifecycle()
                val ready by container.ready.collectAsStateWithLifecycle()
                LockScreenCallScreen(
                    call = call,
                    // Right after a cold start the firefly takes the hold already; the call waits until the stored event is read.
                    canCall = !ready || container.guestCaller.canCall(),
                    radioRunning = radio.running,
                    keepOpen = timing.keepOpen,
                    holdStartMillis = timing.startMillis,
                    onCall = { container.appScope.launch { call() } },
                    onClose = ::finish,
                )
            }
        }
    }

    /**
     * The mesh only runs in its service, which a phone restart, the system or "Switch off" may have
     * stopped: the call starts it, and only a running radio earns the "sent" vibration. Otherwise the
     * screen says to open the app, which sends the stored call.
     */
    private suspend fun call() {
        container.awaitReady()
        container.settings.clearSwitchOff()
        try {
            MeshService.start(applicationContext)
        } catch (_: IllegalStateException) {
            // Android may refuse to start the service; the app sends the call when opened.
        }
        if (!container.guestCaller.call()) return
        val running = withTimeoutOrNull(RADIO_WAIT_MILLIS) { container.radio.state.first { it.running } } != null
        if (running) haptics.sent()
    }

    private companion object {
        const val RADIO_WAIT_MILLIS = 3_000L
    }
}

/** Whether the call screen waits for a hold at all ([keepOpen]) and otherwise how long ([startMillis]). */
internal data class HoldTiming(val keepOpen: Boolean, val startMillis: Long)

/**
 * Users of any assistive service (TalkBack, Switch Access, Voice Access, …) need longer than a few
 * seconds to start a hold: for them the screen stays until closed. Everyone else gets the hold
 * window, stretched to the phone's "Time to take action" setting (API 29+).
 */
internal fun holdTiming(accessibility: AccessibilityManager): HoldTiming {
    val keepOpen = accessibility.isTouchExplorationEnabled || accessibility.isEnabled
    val recommended = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        accessibility.getRecommendedTimeoutMillis(
            HOLD_START_MILLIS.toInt(),
            AccessibilityManager.FLAG_CONTENT_CONTROLS or AccessibilityManager.FLAG_CONTENT_ICONS,
        ).toLong()
    } else {
        HOLD_START_MILLIS
    }
    return HoldTiming(keepOpen, maxOf(HOLD_START_MILLIS, recommended))
}
