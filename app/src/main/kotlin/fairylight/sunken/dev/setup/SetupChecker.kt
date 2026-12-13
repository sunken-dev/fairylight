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

    fun status(vendorStepConfirmed: Boolean): SetupStatus = SetupStatus(
        missingPermissions = requiredPermissions(Build.VERSION.SDK_INT).filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        },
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
