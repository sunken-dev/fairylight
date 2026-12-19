package fairylight.sunken.dev.setup

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat

/** UWB ranging is asked for once per install, at the event home; [alreadyAsked] is null until that is known. */
fun shouldAskForUwb(alreadyAsked: Boolean?, missing: Boolean): Boolean = alreadyAsked == false && missing

/** Reads what Android reports about permissions, Bluetooth, location and battery. */
class SetupChecker(private val context: Context) {
    val vendor: VendorFamily = vendorFamily(Build.MANUFACTURER)

    private val hasUwb: Boolean = hasUwb(context.packageManager)

    private fun notGranted(permissions: List<String>) = permissions.filter {
        ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
    }

    /** Finding by UWB needs this on a UWB phone with Android 12 or later; it is the only thing that does. */
    fun uwbPermissionMissing(): Boolean = hasUwb && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.UWB_RANGING) != PackageManager.PERMISSION_GRANTED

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
