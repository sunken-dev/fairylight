package fairylight.sunken.dev.setup

import android.Manifest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupStatusTest {
    private val ok = SetupStatus(
        missingPermissions = emptyList(),
        bluetoothOn = true,
        locationOn = true,
        batteryUnrestricted = true,
        vendorStepNeeded = false,
    )

    @Test
    fun permissions_by_sdk() {
        assertEquals(listOf(Manifest.permission.ACCESS_FINE_LOCATION), requiredPermissions(26))
        assertEquals(listOf(Manifest.permission.ACCESS_FINE_LOCATION), requiredPermissions(30))
        val bt = listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_ADVERTISE, Manifest.permission.BLUETOOTH_CONNECT)
        assertEquals(bt, requiredPermissions(31))
        assertEquals(bt + Manifest.permission.POST_NOTIFICATIONS, requiredPermissions(33))
        assertEquals(bt + Manifest.permission.POST_NOTIFICATIONS, requiredPermissions(37))
    }

    @Test
    fun uwb_ranging_is_asked_only_on_phones_with_uwb() {
        assertFalse(Manifest.permission.UWB_RANGING in requiredPermissions(33, hasUwb = false))
        assertFalse(Manifest.permission.UWB_RANGING in requiredPermissions(33))
        assertFalse(Manifest.permission.UWB_RANGING in requiredPermissions(30, hasUwb = true))
        assertTrue(Manifest.permission.UWB_RANGING in requiredPermissions(31, hasUwb = true))
        assertTrue(Manifest.permission.UWB_RANGING in requiredPermissions(37, hasUwb = true))
    }

    @Test
    fun the_mesh_does_not_wait_for_uwb_ranging() {
        assertFalse(Manifest.permission.UWB_RANGING in meshPermissions(33, hasUwb = true))
    }

    @Test
    fun nearby_wifi_is_asked_on_android_13_with_wifi_aware() {
        assertTrue(Manifest.permission.NEARBY_WIFI_DEVICES in requiredPermissions(33, hasWifiAware = true))
        assertTrue(Manifest.permission.NEARBY_WIFI_DEVICES in requiredPermissions(37, hasWifiAware = true))
    }

    @Test
    fun nearby_wifi_is_never_asked_below_android_13_or_without_the_feature() {
        assertFalse(Manifest.permission.NEARBY_WIFI_DEVICES in requiredPermissions(33))
        assertFalse(Manifest.permission.NEARBY_WIFI_DEVICES in requiredPermissions(33, hasWifiAware = false))
        assertFalse(Manifest.permission.NEARBY_WIFI_DEVICES in requiredPermissions(32, hasWifiAware = true))
        assertFalse(Manifest.permission.NEARBY_WIFI_DEVICES in requiredPermissions(26, hasWifiAware = true))
    }

    @Test
    fun the_mesh_does_not_wait_for_nearby_wifi() {
        assertFalse(Manifest.permission.NEARBY_WIFI_DEVICES in meshPermissions(33, hasUwb = true, hasWifiAware = true))
    }

    @Test
    fun next_step_order() {
        val all = ok.copy(
            missingPermissions = listOf("x"),
            bluetoothOn = false,
            locationOn = false,
            batteryUnrestricted = false,
            vendorStepNeeded = true,
        )
        assertEquals(SetupStep.PERMISSIONS, nextStep(all, 30))
        assertEquals(SetupStep.LOCATION, nextStep(all.copy(missingPermissions = emptyList()), 30))
        assertEquals(SetupStep.BLUETOOTH, nextStep(all.copy(missingPermissions = emptyList(), locationOn = true), 30))
        assertEquals(SetupStep.BATTERY, nextStep(ok.copy(batteryUnrestricted = false, vendorStepNeeded = true), 30))
        assertEquals(SetupStep.VENDOR, nextStep(ok.copy(vendorStepNeeded = true), 30))
    }

    @Test
    fun location_step_only_up_to_api_30() {
        assertEquals(SetupStep.LOCATION, nextStep(ok.copy(locationOn = false), 30))
        assertEquals(SetupStep.READY, nextStep(ok.copy(locationOn = false), 31))
    }

    @Test
    fun ready_when_everything_ok() {
        assertEquals(SetupStep.READY, nextStep(ok, 37))
    }

    @Test
    fun the_guide_shows_location_only_up_to_api_30() {
        assertEquals(SetupStep.entries, guideSteps(30, VendorFamily.SAMSUNG))
        assertEquals(
            listOf(SetupStep.PERMISSIONS, SetupStep.BLUETOOTH, SetupStep.BATTERY, SetupStep.VENDOR, SetupStep.READY),
            guideSteps(31, VendorFamily.SAMSUNG),
        )
    }

    @Test
    fun the_guide_shows_the_makers_battery_setting_only_on_phones_that_have_one() {
        assertEquals(
            listOf(SetupStep.PERMISSIONS, SetupStep.BLUETOOTH, SetupStep.BATTERY, SetupStep.READY),
            guideSteps(36, VendorFamily.OTHER),
        )
        assertTrue(SetupStep.VENDOR in guideSteps(36, VendorFamily.XIAOMI))
    }

    @Test
    fun each_step_is_done_on_its_own() {
        val status = ok.copy(missingPermissions = listOf("x"), batteryUnrestricted = false)
        assertFalse(status.isDone(SetupStep.PERMISSIONS, 37))
        assertTrue(status.isDone(SetupStep.LOCATION, 37))
        assertTrue(status.isDone(SetupStep.BLUETOOTH, 37))
        assertFalse(status.isDone(SetupStep.BATTERY, 37))
        assertTrue(status.isDone(SetupStep.VENDOR, 37))
        assertFalse(ok.copy(vendorStepNeeded = true).isDone(SetupStep.VENDOR, 37))
        assertFalse(ok.copy(bluetoothOn = false).isDone(SetupStep.BLUETOOTH, 37))
        assertFalse(ok.copy(locationOn = false).isDone(SetupStep.LOCATION, 30))
    }

    @Test
    fun location_needs_nothing_where_android_does_not_ask_for_it() {
        assertTrue(ok.copy(locationOn = false).isDone(SetupStep.LOCATION, 31))
    }

    @Test
    fun ready_is_done_once_nothing_else_is_missing() {
        assertTrue(ok.isDone(SetupStep.READY, 37))
        assertTrue(ok.copy(locationOn = false).isDone(SetupStep.READY, 31))
        assertFalse(ok.copy(locationOn = false).isDone(SetupStep.READY, 30))
        assertFalse(ok.copy(vendorStepNeeded = true).isDone(SetupStep.READY, 37))
    }

    @Test
    fun vendor_list_case_insensitive() {
        assertTrue(vendorNeedsExtraStep("samsung"))
        assertTrue(vendorNeedsExtraStep("Xiaomi"))
        assertTrue(vendorNeedsExtraStep("OnePlus"))
        assertTrue(vendorNeedsExtraStep("HUAWEI"))
        assertFalse(vendorNeedsExtraStep("Google"))
        assertFalse(vendorNeedsExtraStep(""))
    }

    @Test
    fun vendor_family_groups_brands() {
        assertEquals(VendorFamily.XIAOMI, vendorFamily("POCO"))
        assertEquals(VendorFamily.OPPO, vendorFamily("realme"))
        assertEquals(VendorFamily.OTHER, vendorFamily("Fairphone"))
    }
}
