package fairylight.sunken.dev.ui.setup

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionsDeniedForGoodTest {
    private val scan = "android.permission.BLUETOOTH_SCAN"
    private val connect = "android.permission.BLUETOOTH_CONNECT"

    @Test
    fun permissions_never_asked_for_are_not_denied_for_good() {
        val denied = permissionsDeniedForGood(asked = false, missing = listOf(scan), showsRationale = { false })

        assertFalse(denied)
    }

    @Test
    fun permissions_granted_after_asking_are_not_denied_for_good() {
        val denied = permissionsDeniedForGood(asked = true, missing = emptyList(), showsRationale = { false })

        assertFalse(denied)
    }

    @Test
    fun a_missing_permission_android_still_explains_can_be_asked_again() {
        val denied = permissionsDeniedForGood(asked = true, missing = listOf(scan, connect), showsRationale = { it == connect })

        assertFalse(denied)
    }

    @Test
    fun missing_permissions_without_any_explanation_after_asking_are_denied_for_good() {
        val denied = permissionsDeniedForGood(asked = true, missing = listOf(scan, connect), showsRationale = { false })

        assertTrue(denied)
    }
}
