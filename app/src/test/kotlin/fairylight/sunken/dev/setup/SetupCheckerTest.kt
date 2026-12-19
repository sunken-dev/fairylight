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
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowBuild
import org.robolectric.util.ReflectionHelpers
import fairylight.sunken.dev.ui.setup.permissionsDeniedForGood

@RunWith(AndroidJUnit4::class)
class SetupCheckerTest {
    private val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val permissions = requiredPermissions(Build.VERSION.SDK_INT)
    private val imageSdk = Build.VERSION.SDK_INT

    @After
    fun restoreSdk() = runningOn(imageSdk)

    private fun runningOn(sdk: Int) = ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", sdk)

    private fun withUwb(has: Boolean) = shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_UWB, has)

    private fun withWifiAware(has: Boolean) =
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_WIFI_AWARE, has)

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
        runningOn(Build.VERSION_CODES.S)
        withUwb(true)
        shadowOf(app).grantPermissions(*requiredPermissions(Build.VERSION_CODES.S).toTypedArray())
        val checker = SetupChecker(app)

        val status = checker.status(vendorStepConfirmed = true)

        assertEquals(emptyList<String>(), status.missingPermissions)
        assertEquals(listOf(Manifest.permission.UWB_RANGING), checker.permissionsToAsk())
    }

    @Test
    fun permissions_to_ask_have_no_uwb_on_phones_without_it() {
        runningOn(Build.VERSION_CODES.S)
        withUwb(false)

        assertFalse(Manifest.permission.UWB_RANGING in SetupChecker(app).permissionsToAsk())
    }

    @Test
    fun uwb_is_missing_only_on_a_uwb_phone_on_android_12_without_the_permission() {
        runningOn(Build.VERSION_CODES.S)
        withUwb(true)
        assertTrue(SetupChecker(app).uwbPermissionMissing())

        shadowOf(app).grantPermissions(Manifest.permission.UWB_RANGING)
        assertFalse(SetupChecker(app).uwbPermissionMissing())
    }

    @Test
    fun uwb_is_not_missing_without_uwb_or_below_android_12() {
        runningOn(Build.VERSION_CODES.S)
        withUwb(false)
        assertFalse(SetupChecker(app).uwbPermissionMissing())

        runningOn(Build.VERSION_CODES.R)
        withUwb(true)
        assertFalse(SetupChecker(app).uwbPermissionMissing())
    }

    @Test
    fun a_missing_wifi_permission_never_blocks_setup() {
        runningOn(Build.VERSION_CODES.TIRAMISU)
        withWifiAware(true)
        shadowOf(app).grantPermissions(*requiredPermissions(Build.VERSION_CODES.TIRAMISU).toTypedArray())
        val checker = SetupChecker(app)

        val status = checker.status(vendorStepConfirmed = true)

        assertEquals(emptyList<String>(), status.missingPermissions)
        assertEquals(listOf(Manifest.permission.NEARBY_WIFI_DEVICES), checker.permissionsToAsk())
    }

    @Test
    fun permissions_to_ask_have_no_wifi_without_the_feature_or_below_android_13() {
        runningOn(Build.VERSION_CODES.TIRAMISU)
        withWifiAware(false)
        assertFalse(Manifest.permission.NEARBY_WIFI_DEVICES in SetupChecker(app).permissionsToAsk())

        runningOn(Build.VERSION_CODES.S)
        withWifiAware(true)
        assertFalse(Manifest.permission.NEARBY_WIFI_DEVICES in SetupChecker(app).permissionsToAsk())
    }

    @Test
    fun wifi_is_missing_only_with_the_feature_on_android_13_without_the_permission() {
        runningOn(Build.VERSION_CODES.TIRAMISU)
        withWifiAware(true)
        assertTrue(SetupChecker(app).wifiPermissionMissing())

        shadowOf(app).grantPermissions(Manifest.permission.NEARBY_WIFI_DEVICES)
        assertFalse(SetupChecker(app).wifiPermissionMissing())
    }

    @Test
    fun wifi_is_not_missing_without_the_feature_or_below_android_13() {
        runningOn(Build.VERSION_CODES.TIRAMISU)
        withWifiAware(false)
        assertFalse(SetupChecker(app).wifiPermissionMissing())

        runningOn(Build.VERSION_CODES.S)
        withWifiAware(true)
        assertFalse(SetupChecker(app).wifiPermissionMissing())
    }

    @Test
    fun each_optional_radio_permission_is_asked_once_when_missing_and_never_again_after() {
        val uwb = Manifest.permission.UWB_RANGING
        val wifi = Manifest.permission.NEARBY_WIFI_DEVICES
        assertEquals(listOf(uwb), optionalRadioPermissionsToAsk(uwbAsked = false, uwbMissing = true, wifiAsked = true, wifiMissing = true))
        assertEquals(listOf(wifi), optionalRadioPermissionsToAsk(uwbAsked = true, uwbMissing = true, wifiAsked = false, wifiMissing = true))
        assertEquals(listOf(uwb, wifi), optionalRadioPermissionsToAsk(uwbAsked = false, uwbMissing = true, wifiAsked = false, wifiMissing = true))
        assertEquals(emptyList<String>(), optionalRadioPermissionsToAsk(uwbAsked = true, uwbMissing = true, wifiAsked = true, wifiMissing = true))
        assertEquals(emptyList<String>(), optionalRadioPermissionsToAsk(uwbAsked = false, uwbMissing = false, wifiAsked = false, wifiMissing = false))
        assertEquals(emptyList<String>(), optionalRadioPermissionsToAsk(uwbAsked = null, uwbMissing = true, wifiAsked = false, wifiMissing = true))
        assertEquals(emptyList<String>(), optionalRadioPermissionsToAsk(uwbAsked = false, uwbMissing = true, wifiAsked = null, wifiMissing = true))
    }

    @Test
    fun a_denied_uwb_permission_is_not_a_permanent_denial_of_setup_permissions() {
        runningOn(Build.VERSION_CODES.S)
        withUwb(true)
        shadowOf(app).grantPermissions(*requiredPermissions(Build.VERSION_CODES.S).toTypedArray())

        val missing = SetupChecker(app).status(vendorStepConfirmed = true).missingPermissions

        assertFalse(permissionsDeniedForGood(asked = true, missing = missing) { false })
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
