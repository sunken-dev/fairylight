package fairylight.sunken.dev.wifi

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.wifi.aware.WifiAwareManager
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import fairylight.core.aware.AwareLink
import fairylight.sunken.dev.collectEach
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/** Whether the mesh may use Wi-Fi Aware: Android 13 or later, the hardware, NEARBY_WIFI_DEVICES granted and the setting on. */
fun wifiAwareUsable(sdkInt: Int, hasFeature: Boolean, permissionGranted: Boolean, settingOn: Boolean): Boolean =
    sdkInt >= Build.VERSION_CODES.TIRAMISU && hasFeature && permissionGranted && settingOn

fun hasWifiAware(pm: PackageManager): Boolean = pm.hasSystemFeature(PackageManager.FEATURE_WIFI_AWARE)

/**
 * Runs [link] between [start] and [stop] (with the mesh) while [wifiAwareUsable] and Wi-Fi Aware
 * is [available]; on Android 12 or older and without the hardware it does nothing. Every
 * ACTION_WIFI_AWARE_STATE_CHANGED ends the link's sessions, which no longer work, and starts it
 * afresh while Aware is available. Granting the permission sends no broadcast, so a missing one
 * is checked again every [PERMISSION_RECHECK_MILLIS]. [state] is for the debug screen: "off",
 * "not supported", "no permission", "unavailable" (Wi-Fi Aware cannot be used right now, e.g.
 * with Wi-Fi off) or "running".
 */
class WifiAwareRunner<R>(
    private val context: Context,
    private val link: AwareLink<R>,
    private val setting: Flow<Boolean>,
    private val scope: CoroutineScope,
    private val log: (String) -> Unit,
    /** Whether Wi-Fi Aware can be used right now; [WifiAwareManager.isAvailable] by default. */
    private val available: () -> Boolean = awareAvailability(context),
) {
    private val sdkInt = Build.VERSION.SDK_INT
    private val hasFeature = hasWifiAware(context.packageManager)

    /** Whether this phone can run the Wi-Fi range extender at all: Android 13 or later with Wi-Fi Aware. */
    internal val supported = sdkInt >= Build.VERSION_CODES.TIRAMISU && hasFeature
    private val idle = if (supported) OFF else NOT_SUPPORTED

    private val _state = MutableStateFlow(idle)
    val state: StateFlow<String> = _state.asStateFlow()

    /** Bumped to check the conditions again. */
    private val checks = MutableStateFlow(0)

    /** Set by the state broadcast: the link's sessions no longer work. */
    private val sessionsLost = AtomicBoolean(false)
    private var job: Job? = null
    private var receiverRegistered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            sessionsLost.set(true)
            recheck()
        }
    }

    /** Starts following the conditions; while started, it checks them again. */
    @Synchronized
    fun start() {
        if (!supported) return
        val previous = job
        if (previous?.isActive == true) {
            recheck()
            return
        }
        // Registered before availability is first checked: the broadcast is not sticky (WifiAwareManager reference).
        registerReceiver()
        job = scope.launch {
            previous?.join()
            follow()
        }
    }

    /** Stops the link and no longer follows the conditions. */
    @Synchronized
    fun stop() {
        job?.cancel()
        unregisterReceiver()
        _state.value = idle
    }

    private suspend fun follow() {
        try {
            coroutineScope {
                launch { recheckWhileWithoutPermission() }
                combine(setting, checks) { on, _ -> on }
                    .collectEach({ e -> log("wifi check failed: " + e.javaClass.simpleName) }, ::reconcile)
            }
        } finally {
            withContext(NonCancellable) {
                link.stop()
                _state.value = idle
            }
        }
    }

    /** Runs or stops the link as the conditions say; sessions a state broadcast ended are stopped first. */
    private suspend fun reconcile(settingOn: Boolean) {
        val granted = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && nearbyWifiGranted()
        val run = wifiAwareUsable(sdkInt, hasFeature, granted, settingOn) && available()
        if (sessionsLost.getAndSet(false) || !run) link.stop()
        if (run) link.start()
        val next = when {
            !settingOn -> OFF
            !granted -> NO_PERMISSION
            !run -> UNAVAILABLE
            else -> RUNNING
        }
        if (next != _state.value) log("wifi state: " + next)
        _state.value = next
    }

    private suspend fun recheckWhileWithoutPermission() {
        while (true) {
            delay(PERMISSION_RECHECK_MILLIS)
            if (_state.value == NO_PERMISSION) recheck()
        }
    }

    private fun recheck() = checks.update { it + 1 }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun nearbyWifiGranted(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.NEARBY_WIFI_DEVICES) == PackageManager.PERMISSION_GRANTED

    private fun registerReceiver() {
        if (receiverRegistered) return
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(WifiAwareManager.ACTION_WIFI_AWARE_STATE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        receiverRegistered = true
    }

    private fun unregisterReceiver() {
        if (!receiverRegistered) return
        context.unregisterReceiver(receiver)
        receiverRegistered = false
    }

    private companion object {
        const val OFF = "off"
        const val NOT_SUPPORTED = "not supported"
        const val NO_PERMISSION = "no permission"
        const val UNAVAILABLE = "unavailable"
        const val RUNNING = "running"
        const val PERMISSION_RECHECK_MILLIS = 10_000L
    }
}

/** [WifiAwareManager.isAvailable]; false without the manager, and without the Wi-Fi state permission, which makes it throw. */
@SuppressLint("MissingPermission") // Without ACCESS_WIFI_STATE isAvailable throws, caught below.
private fun awareAvailability(context: Context): () -> Boolean {
    val manager = context.getSystemService(WifiAwareManager::class.java)
    return {
        try {
            manager?.isAvailable == true
        } catch (_: SecurityException) {
            false
        }
    }
}
