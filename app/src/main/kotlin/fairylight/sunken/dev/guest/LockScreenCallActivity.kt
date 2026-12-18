package fairylight.sunken.dev.guest

import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fairylight.sunken.dev.AppContainer
import fairylight.sunken.dev.FairylightApp
import fairylight.sunken.dev.haptics.SentHaptics
import fairylight.sunken.dev.service.MeshService
import fairylight.sunken.dev.ui.guest.HOLD_START_MILLIS
import fairylight.sunken.dev.ui.guest.LockScreenCallScreen
import fairylight.sunken.dev.ui.theme.FairylightTheme
import fairylight.sunken.dev.ui.theme.enableDarkEdgeToEdge
import fairylight.sunken.dev.ui.setup.SetupStatusHolder
import fairylight.sunken.dev.ui.setup.rememberSetupStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Shown over the lock screen when the tile or the widget is tapped: hold the firefly to call (LockScreenCallScreen),
 * with what this phone's setup still needs to pass calls on. Not in recents and gone once the phone is locked again or
 * the screen is left.
 */
class LockScreenCallActivity : ComponentActivity() {
    private val container get() = (application as FairylightApp).container
    private val haptics by lazy { SentHaptics(applicationContext) }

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
                val setup = rememberSetupStatus(container.setupChecker, container.settings)
                RecheckOnSwitches(setup)
                LockScreenCallScreen(
                    call = call,
                    // Right after a cold start the firefly takes the hold already; the call waits until the stored event is read.
                    canCall = !ready || container.guestCaller.canCall(),
                    radioRunning = radio.running,
                    keepOpen = timing.keepOpen,
                    holdStartMillis = timing.startMillis,
                    setupStep = setup.step,
                    onCall = { container.appScope.launch { callFromLockScreen(container, { MeshService.start(applicationContext) }, haptics::sent) } },
                    onClose = ::finish,
                )
            }
        }
    }
}

/** Checks the setup again as soon as Bluetooth or location is switched, e.g. in quick settings over this screen. */
@Composable
private fun RecheckOnSwitches(setup: SetupStatusHolder) {
    val context = LocalContext.current
    DisposableEffect(setup) {
        val switched = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = setup.refresh()
        }
        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(LocationManager.PROVIDERS_CHANGED_ACTION)
        }
        ContextCompat.registerReceiver(context, switched, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(switched) }
    }
}

/**
 * The call from the lock screen. The mesh only runs in its service, which a phone restart, the
 * system or "Switch off" may have stopped: the call undoes the switch-off first (the service reads
 * it when it starts), starts the mesh with [startMesh], and only a running radio earns [onSent],
 * the "sent" vibration. Otherwise the screen says to open the app, which sends the stored call.
 */
internal suspend fun callFromLockScreen(container: AppContainer, startMesh: () -> Unit, onSent: () -> Unit) {
    container.awaitReady()
    container.settings.clearSwitchOff()
    try {
        startMesh()
    } catch (_: IllegalStateException) {
        // Android may refuse to start the service; the app sends the call when opened.
    }
    if (!container.guestCaller.call()) return
    val running = withTimeoutOrNull(RADIO_WAIT_MILLIS) { container.radio.state.first { it.running } } != null
    if (running) onSent()
}

private const val RADIO_WAIT_MILLIS = 3_000L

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
