package fairylight.sunken.dev.setup

import android.Manifest
import android.annotation.SuppressLint
import android.os.Build

/**
 * Runtime permissions the mesh needs on this Android version (plan: setup guide step 1).
 * The newer constants are compile-time strings and only returned for [sdkInt] that has them.
 */
@SuppressLint("InlinedApi")
fun requiredPermissions(sdkInt: Int): List<String> = buildList {
    if (sdkInt <= Build.VERSION_CODES.R) {
        add(Manifest.permission.ACCESS_FINE_LOCATION)
    } else {
        add(Manifest.permission.BLUETOOTH_SCAN)
        add(Manifest.permission.BLUETOOTH_ADVERTISE)
        add(Manifest.permission.BLUETOOTH_CONNECT)
    }
    if (sdkInt >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
}

/** What the background mesh itself needs; notifications are optional for it. */
@SuppressLint("InlinedApi")
fun meshPermissions(sdkInt: Int): List<String> = requiredPermissions(sdkInt) - Manifest.permission.POST_NOTIFICATIONS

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
