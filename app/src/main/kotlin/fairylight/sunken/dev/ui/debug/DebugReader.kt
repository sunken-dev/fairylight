package fairylight.sunken.dev.ui.debug

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.NotificationManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.nfc.NfcAdapter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import fairylight.sunken.dev.AppContainer
import fairylight.sunken.dev.BuildConfig
import fairylight.sunken.dev.setup.hasUwb
import fairylight.sunken.dev.setup.requiredPermissions
import fairylight.sunken.dev.team.AlertRinger
import fairylight.sunken.dev.wifi.hasWifiAware
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Reads [DebugFacts] from the app's state holders and from Android, each time [read] is called. The
 * Android calls are binder calls to the system, so [read] makes them on [dispatcher], off the main thread.
 */
class DebugReader(context: Context, private val container: AppContainer, private val dispatcher: CoroutineDispatcher = Dispatchers.Default) {
    private val context = context.applicationContext
    private val packageManager = context.packageManager
    private val sdk = Build.VERSION.SDK_INT
    private val hasUwb = hasUwb(packageManager)
    private val hasWifiAware = hasWifiAware(packageManager)
    private val power = context.getSystemService(PowerManager::class.java)
    private val battery = context.getSystemService(BatteryManager::class.java)
    private val audio = context.getSystemService(AudioManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val nfc: NfcAdapter? = NfcAdapter.getDefaultAdapter(context)

    suspend fun read(): DebugFacts = withContext(dispatcher) { readNow() }

    @SuppressLint("InlinedApi") // UWB_RANGING is checked only on Android 12 and later.
    private suspend fun readNow(): DebugFacts {
        val settings = container.settings
        val vendorStepConfirmed = settings.vendorStepConfirmed.first()
        val mode = container.events.mode.value
        return DebugFacts(
            wallNow = container.wallClock(),
            device = DeviceFacts(Build.MANUFACTURER, Build.MODEL, Build.VERSION.RELEASE, sdk, "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"),
            mode = mode,
            anchorZone = container.anchorZone.value,
            serviceRunning = container.serviceRunning.value,
            service = settings.service.first(),
            setup = SetupFacts(
                status = container.setupChecker.status(vendorStepConfirmed),
                permissions = requiredPermissions(sdk, hasUwb, hasWifiAware).associateWith(::granted),
                vendor = container.setupChecker.vendor,
                setupDone = settings.setupDone.first(),
                vendorStepConfirmed = vendorStepConfirmed,
                uwbPermissionAsked = settings.uwbPermissionAsked.first(),
                wifiPermissionAsked = settings.wifiPermissionAsked.first(),
            ),
            bluetooth = BluetoothFacts(
                radio = container.radio.state.value,
                transmitFailures = container.radio.transmitFailures.value,
                fastScan = container.radio.state.value.running && container.radio.wantsLowLatencyScan(),
                phonesInRange = container.radio.peers.value.size,
                storedMessages = container.realNode.storedCount,
                digest = container.realNode.digest.value,
            ),
            wifi = WifiFacts(
                supported = container.wifiRunner.supported,
                setting = container.wifiRangeExtender?.value,
                runner = container.wifiRunner.state.value,
                sessions = container.wifiSessions(),
                stats = container.wifiLink.stats.value,
            ),
            nfc = NfcFacts(
                hardware = nfc != null,
                on = nfc?.isEnabled == true,
                cardEmulation = packageManager.hasSystemFeature(PackageManager.FEATURE_NFC_HOST_CARD_EMULATION),
            ),
            uwb = UwbFacts(
                hardware = hasUwb,
                permission = sdk >= Build.VERSION_CODES.S && granted(Manifest.permission.UWB_RANGING),
                beingFound = container.uwbResponder.beingFound.value,
            ),
            power = powerFacts(),
            alarm = AlarmFacts(
                prefs = container.alertPrefs.value,
                ringing = container.ringingState.value,
                alarmVolume = audio.getStreamVolume(AudioManager.STREAM_ALARM),
                alarmVolumeMax = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM),
                ringerMode = audio.ringerMode,
                interruptionFilter = notifications.currentInterruptionFilter,
                notificationsAllowed = notifications.areNotificationsEnabled(),
                channels = AlertRinger.channelImportances(notifications),
            ),
            team = container.team.value?.let { session ->
                val now = container.clock.nowMillis()
                TeamFacts(mutedFor = session.muted.value.values.map { (it - now).coerceAtLeast(0) }, silenced = session.silenced.value.size)
            },
        )
    }

    private fun powerFacts(): PowerFacts {
        return PowerFacts(
            batteryPercent = battery?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 },
            charging = battery?.isCharging == true,
            powerSave = power.isPowerSaveMode,
            deviceIdle = power.isDeviceIdleMode,
            standbyBucket = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) context.getSystemService(UsageStatsManager::class.java)?.appStandbyBucket else null,
            backgroundRestricted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) context.getSystemService(ActivityManager::class.java)?.isBackgroundRestricted else null,
        )
    }

    private fun granted(permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}
