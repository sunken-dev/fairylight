package fairylight.sunken.dev.ui.setup

import androidx.core.content.ContextCompat
import androidx.compose.runtime.DisposableEffect
import android.location.LocationManager
import android.content.IntentFilter
import android.content.BroadcastReceiver
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.core.app.ActivityCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fairylight.sunken.dev.settings.SettingsRepository
import fairylight.sunken.dev.ui.common.everyWhileStarted
import fairylight.sunken.dev.setup.DONT_KILL_MY_APP_URL
import fairylight.sunken.dev.setup.SetupChecker
import fairylight.sunken.dev.setup.SetupStatus
import fairylight.sunken.dev.setup.SetupStep
import fairylight.sunken.dev.setup.guideSteps
import fairylight.sunken.dev.setup.isDone
import fairylight.sunken.dev.setup.nextStep
import kotlinx.coroutines.launch

/**
 * Current setup status, read from Android each time the window gains focus (back from the system
 * settings, after the notification shade or a pop-up over the app), when Bluetooth or location is switched,
 * and every minute while the app is in front.
 */
class SetupStatusHolder(private val checker: SetupChecker) {
    var status by mutableStateOf<SetupStatus?>(null)
        private set
    private var vendorConfirmed = false

    fun refresh(vendorStepConfirmed: Boolean = vendorConfirmed) {
        vendorConfirmed = vendorStepConfirmed
        status = checker.status(vendorStepConfirmed)
    }

    /** Reads the status again unless nothing can have changed: only the window lost focus. */
    fun refreshIfStale(windowFocused: Boolean, vendorStepConfirmed: Boolean) {
        if (windowFocused || status == null || vendorStepConfirmed != vendorConfirmed) refresh(vendorStepConfirmed)
    }

    val step: SetupStep get() = status?.let { nextStep(it, Build.VERSION.SDK_INT) } ?: SetupStep.READY
}

@Composable
fun rememberSetupStatus(checker: SetupChecker, settings: SettingsRepository): SetupStatusHolder {
    val holder = remember(checker) { SetupStatusHolder(checker) }
    val vendorConfirmed by settings.vendorStepConfirmed.collectAsStateWithLifecycle(initialValue = false)
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(holder, vendorConfirmed, windowFocused) {
        holder.refreshIfStale(windowFocused, vendorConfirmed)
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(holder, vendorConfirmed, lifecycle) {
        lifecycle.everyWhileStarted(RECHECK_MILLIS) { holder.refresh(vendorConfirmed) }
    }
    RecheckOnSwitches(holder)
    return holder
}

/** Reads the status again as soon as Bluetooth or location is switched, also while the window keeps its focus. */
@Composable
private fun RecheckOnSwitches(holder: SetupStatusHolder) {
    val context = LocalContext.current
    DisposableEffect(holder) {
        val switched = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = holder.refresh()
        }
        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(LocationManager.PROVIDERS_CHANGED_ACTION)
        }
        ContextCompat.registerReceiver(context, switched, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(switched) }
    }
}

@Composable
fun SetupRoute(checker: SetupChecker, settings: SettingsRepository, onBack: (() -> Unit)? = null, onDone: () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val holder = rememberSetupStatus(checker, settings)
    val status = holder.status ?: return
    val step = holder.step
    var askedForPermissions by rememberSaveable { mutableStateOf(false) }

    // Read at once, with the answer: the focus that follows would come a frame after askedForPermissions,
    // and the old status would briefly count the just-granted permissions as denied for good.
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        askedForPermissions = true
        holder.refresh()
    }
    // Coming back from the system settings gives the window focus again, which reads the status.
    val settingsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {}
    val permanentlyDenied = activity != null &&
        permissionsDeniedForGood(askedForPermissions, status.missingPermissions) { ActivityCompat.shouldShowRequestPermissionRationale(activity, it) }

    fun launch(intent: Intent) {
        try {
            settingsLauncher.launch(intent)
        } catch (_: ActivityNotFoundException) {
            settingsLauncher.launch(appDetails(context))
        } catch (_: SecurityException) {
            settingsLauncher.launch(appDetails(context))
        }
    }

    val steps = remember(checker) { guideSteps(Build.VERSION.SDK_INT, checker.vendor) }
    val done = remember(steps, status) { steps.filterTo(mutableSetOf()) { status.isDone(it, Build.VERSION.SDK_INT) } }
    SetupGuideContent(
        steps = steps,
        current = step,
        done = done,
        permissionsPermanentlyDenied = permanentlyDenied,
        vendor = checker.vendor,
        onPrimary = {
            when (step) {
                SetupStep.PERMISSIONS -> permissionLauncher.launch(checker.permissionsToAsk().toTypedArray())
                SetupStep.LOCATION -> launch(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                SetupStep.BLUETOOTH -> launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                SetupStep.BATTERY -> launch(batteryExemption(context))
                SetupStep.VENDOR -> scope.launch { settings.setVendorStepConfirmed(true) }
                SetupStep.READY -> onDone()
            }
        },
        onOpenAppSettings = { launch(appDetails(context)) },
        onOpenHelp = { uriHandler.openUri(DONT_KILL_MY_APP_URL) },
        onBack = onBack,
    )
}

/**
 * Android stops showing the permission dialog once permissions were denied for good: they were
 * asked for, some are still missing, and Android offers an explanation for none of them.
 */
internal fun permissionsDeniedForGood(asked: Boolean, missing: List<String>, showsRationale: (String) -> Boolean): Boolean =
    asked && missing.isNotEmpty() && missing.none(showsRationale)

/**
 * The direct exemption dialog the plan asks for. Google Play only allows it for some app
 * categories (spec: to be checked before release); [SetupRoute] falls back to app details.
 */
@SuppressLint("BatteryLife")
private fun batteryExemption(context: Context) =
    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.fromParts("package", context.packageName, null))

private fun appDetails(context: Context) =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))

private const val RECHECK_MILLIS = 60_000L

