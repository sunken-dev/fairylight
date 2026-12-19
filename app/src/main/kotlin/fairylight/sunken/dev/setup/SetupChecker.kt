package fairylight.sunken.dev.setup

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import fairylight.sunken.dev.wifi.hasWifiAware

/**
 * The optional radio permissions to ask for at the event home, in one request. Each is asked once
 * per install; an `...Asked` flag is null until it is known, and nothing is asked before both are.
 */
@SuppressLint("InlinedApi")
fun optionalRadioPermissionsToAsk(uwbAsked: Boolean?, uwbMissing: Boolean, wifiAsked: Boolean?, wifiMissing: Boolean): List<String> {
    if (uwbAsked == null || wifiAsked == null) return emptyList()
    return buildList {
        if (uwbMissing && !uwbAsked) add(Manifest.permission.UWB_RANGING)
        if (wifiMissing && !wifiAsked) add(Manifest.permission.NEARBY_WIFI_DEVICES)
    }
}

/** Reads what Android reports about permissions, Bluetooth, location and battery. */
class SetupChecker(private val context: Context) {
    val vendor: VendorFamily = vendorFamily(Build.MANUFACTURER)

    private val hasUwb: Boolean = hasUwb(context.packageManager)
    private val hasWifiAware: Boolean = hasWifiAware(context.packageManager)

    private fun notGranted(permissions: List<String>) = permissions.filter {
        ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
    }

    /** Finding by UWB needs this on a UWB phone with Android 12 or later; it is the only thing that does. */
    fun uwbPermissionMissing(): Boolean = hasUwb && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.UWB_RANGING) != PackageManager.PERMISSION_GRANTED

    /** The Wi-Fi range extender needs this on a Wi-Fi Aware phone with Android 13 or later; it is the only thing that does. */
    fun wifiPermissionMissing(): Boolean = hasWifiAware && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.NEARBY_WIFI_DEVICES) != PackageManager.PERMISSION_GRANTED

    /** What the permission dialog asks for: the missing ones, with UWB ranging and nearby Wi-Fi devices where this phone can use them. */
    fun permissionsToAsk(): List<String> = notGranted(requiredPermissions(Build.VERSION.SDK_INT, hasUwb, hasWifiAware))

    /** UWB ranging and nearby Wi-Fi devices are left out: only finding by UWB and the Wi-Fi link need them, so they never hold up setup. */
    fun status(vendorStepConfirmed: Boolean): SetupStatus = SetupStatus(
        missingPermissions = notGranted(requiredPermissions(Build.VERSION.SDK_INT)),
        bluetoothOn = bluetoothOn(),
        locationOn = LocationManagerCompat.isLocationEnabled(context.getSystemService(LocationManager::class.java)),
        batteryUnrestricted = context.getSystemService(PowerManager::class.java)
            .isIgnoringBatteryOptimizations(context.packageName),
        vendorStepNeeded = vendor != VendorFamily.OTHER && !vendorStepConfirmed,
    )

    private fun bluetoothOn(): Boolean = try {
        context.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true
    } catch (_: SecurityException) {
        false
    }
}
