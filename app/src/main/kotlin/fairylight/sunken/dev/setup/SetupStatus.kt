package fairylight.sunken.dev.setup

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.os.Build

/**
 * Runtime permissions this phone is asked for on this Android version (plan: setup guide step 1).
 * The newer constants are compile-time strings and only returned for [sdkInt] that has them.
 * UWB ranging is asked for only on phones with UWB ([hasUwb]) on Android 12 and later, and nearby
 * Wi-Fi devices only on phones with Wi-Fi Aware ([hasWifiAware]) on Android 13 and later; both are optional.
 */
@SuppressLint("InlinedApi")
fun requiredPermissions(sdkInt: Int, hasUwb: Boolean = false, hasWifiAware: Boolean = false): List<String> = buildList {
    if (sdkInt <= Build.VERSION_CODES.R) {
        add(Manifest.permission.ACCESS_FINE_LOCATION)
    } else {
        add(Manifest.permission.BLUETOOTH_SCAN)
        add(Manifest.permission.BLUETOOTH_ADVERTISE)
        add(Manifest.permission.BLUETOOTH_CONNECT)
    }
    if (sdkInt >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
    if (hasUwb && sdkInt >= Build.VERSION_CODES.S) add(Manifest.permission.UWB_RANGING)
    if (hasWifiAware && sdkInt >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.NEARBY_WIFI_DEVICES)
}

/** What the background mesh itself needs; notifications, UWB ranging and nearby Wi-Fi devices are optional for it. */
@SuppressLint("InlinedApi")
fun meshPermissions(sdkInt: Int, hasUwb: Boolean = false, hasWifiAware: Boolean = false): List<String> =
    requiredPermissions(sdkInt, hasUwb, hasWifiAware) - Manifest.permission.POST_NOTIFICATIONS -
        Manifest.permission.UWB_RANGING - Manifest.permission.NEARBY_WIFI_DEVICES

/** The constant is inlined at compile time, so older Android versions simply report no such feature. */
@SuppressLint("InlinedApi")
fun hasUwb(packageManager: PackageManager): Boolean = packageManager.hasSystemFeature(PackageManager.FEATURE_UWB)

data class SetupStatus(
    val missingPermissions: List<String>,
    val bluetoothOn: Boolean,
    val locationOn: Boolean,
    val batteryUnrestricted: Boolean,
    val vendorStepNeeded: Boolean,
)

enum class SetupStep { PERMISSIONS, LOCATION, BLUETOOTH, BATTERY, VENDOR, READY }

/** The first thing still missing, in the order the setup guide asks for it. */
fun nextStep(status: SetupStatus, sdkInt: Int): SetupStep = when {
    status.missingPermissions.isNotEmpty() -> SetupStep.PERMISSIONS
    sdkInt <= Build.VERSION_CODES.R && !status.locationOn -> SetupStep.LOCATION
    !status.bluetoothOn -> SetupStep.BLUETOOTH
    !status.batteryUnrestricted -> SetupStep.BATTERY
    status.vendorStepNeeded -> SetupStep.VENDOR
    else -> SetupStep.READY
}

/**
 * The steps the setup guide shows on [sdkInt] and a phone by [vendor], in order: location only where
 * Android needs it to find devices, the maker's battery setting only on phones that have one.
 */
fun guideSteps(sdkInt: Int, vendor: VendorFamily): List<SetupStep> = SetupStep.entries.filter {
    when (it) {
        SetupStep.LOCATION -> sdkInt <= Build.VERSION_CODES.R
        SetupStep.VENDOR -> vendor != VendorFamily.OTHER
        else -> true
    }
}

/** Whether [step] needs nothing more; [SetupStep.READY] once every other step is done. */
fun SetupStatus.isDone(step: SetupStep, sdkInt: Int): Boolean = when (step) {
    SetupStep.PERMISSIONS -> missingPermissions.isEmpty()
    SetupStep.LOCATION -> locationOn || sdkInt > Build.VERSION_CODES.R
    SetupStep.BLUETOOTH -> bluetoothOn
    SetupStep.BATTERY -> batteryUnrestricted
    SetupStep.VENDOR -> !vendorStepNeeded
    SetupStep.READY -> nextStep(this, sdkInt) == SetupStep.READY
}
