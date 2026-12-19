package fairylight.sunken.dev.setup

import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat

/** Reads what Android reports about permissions, Bluetooth, location and battery. */
class SetupChecker(private val context: Context) {
    val vendor: VendorFamily = vendorFamily(Build.MANUFACTURER)

    private val hasUwb: Boolean = hasUwb(context.packageManager)

    private fun notGranted(permissions: List<String>) = permissions.filter {
        ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
    }

    /** What the permission dialog asks for: the missing ones, with UWB ranging where this phone has UWB. */
    fun permissionsToAsk(): List<String> = notGranted(requiredPermissions(Build.VERSION.SDK_INT, hasUwb))

    /** UWB ranging is left out: only finding by UWB needs it, so it never holds up setup. */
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
