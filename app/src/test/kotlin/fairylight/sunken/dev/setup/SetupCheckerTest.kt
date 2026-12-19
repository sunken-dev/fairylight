package fairylight.sunken.dev.setup

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.PowerManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowBuild

@RunWith(AndroidJUnit4::class)
class SetupCheckerTest {
    private val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val permissions = requiredPermissions(Build.VERSION.SDK_INT)

    @Test
    fun permissions_not_granted_are_missing() {
        val status = SetupChecker(app).status(vendorStepConfirmed = false)

        assertEquals(permissions, status.missingPermissions)
    }

    @Test
    fun granted_permissions_are_not_missing() {
        shadowOf(app).grantPermissions(*permissions.toTypedArray())

        val status = SetupChecker(app).status(vendorStepConfirmed = false)

        assertEquals(emptyList<String>(), status.missingPermissions)
    }

    @Test
    fun a_missing_uwb_permission_never_blocks_setup() {
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_UWB, true)
        shadowOf(app).grantPermissions(*permissions.toTypedArray())
        val checker = SetupChecker(app)

        val status = checker.status(vendorStepConfirmed = true)

        assertEquals(emptyList<String>(), status.missingPermissions)
        assertEquals(listOf(Manifest.permission.UWB_RANGING), checker.permissionsToAsk())
    }

    @Test
    fun permissions_to_ask_have_no_uwb_on_phones_without_it() {
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_UWB, false)

        assertFalse(Manifest.permission.UWB_RANGING in SetupChecker(app).permissionsToAsk())
    }

    @Test
    fun bluetooth_switched_on_is_read() {
        shadowOf(app.getSystemService(BluetoothManager::class.java).adapter).setState(BluetoothAdapter.STATE_ON)

        val status = SetupChecker(app).status(vendorStepConfirmed = false)

        assertTrue(status.bluetoothOn)
    }

    @Test
    fun bluetooth_switched_off_is_read() {
        shadowOf(app.getSystemService(BluetoothManager::class.java).adapter).setState(BluetoothAdapter.STATE_OFF)

        val status = SetupChecker(app).status(vendorStepConfirmed = false)

        assertFalse(status.bluetoothOn)
    }

    @Test
    fun location_switched_off_is_read() {
        shadowOf(app.getSystemService(LocationManager::class.java)).setLocationEnabled(false)

        val status = SetupChecker(app).status(vendorStepConfirmed = false)

        assertFalse(status.locationOn)
    }

    @Test
    fun location_switched_on_is_read() {
        shadowOf(app.getSystemService(LocationManager::class.java)).setLocationEnabled(true)

        val status = SetupChecker(app).status(vendorStepConfirmed = false)

        assertTrue(status.locationOn)
    }

    @Test
    fun an_exemption_from_battery_optimization_is_read() {
        shadowOf(app.getSystemService(PowerManager::class.java)).setIgnoringBatteryOptimizations(app.packageName, true)

        val status = SetupChecker(app).status(vendorStepConfirmed = false)

        assertTrue(status.batteryUnrestricted)
    }

    @Test
    fun battery_optimization_is_read() {
        shadowOf(app.getSystemService(PowerManager::class.java)).setIgnoringBatteryOptimizations(app.packageName, false)

        val status = SetupChecker(app).status(vendorStepConfirmed = false)

        assertFalse(status.batteryUnrestricted)
    }

    @Test
    fun phones_of_strict_makers_need_the_makers_battery_step() {
        ShadowBuild.setManufacturer("samsung")

        val status = SetupChecker(app).status(vendorStepConfirmed = false)

        assertTrue(status.vendorStepNeeded)
    }

    @Test
    fun a_confirmed_makers_battery_step_is_not_needed_again() {
        ShadowBuild.setManufacturer("Xiaomi")

        val status = SetupChecker(app).status(vendorStepConfirmed = true)

        assertFalse(status.vendorStepNeeded)
    }

    @Test
    fun other_makers_need_no_makers_battery_step() {
        ShadowBuild.setManufacturer("Google")

        val status = SetupChecker(app).status(vendorStepConfirmed = false)

        assertFalse(status.vendorStepNeeded)
    }
}
