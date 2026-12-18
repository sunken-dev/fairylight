package fairylight.sunken.dev.nav

import androidx.navigation3.runtime.NavKey
import fairylight.sunken.dev.OpenTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackStackRulesTest {
    private val code = "FLT1:secret"

    @Test
    fun a_notification_tap_during_the_first_setup_keeps_the_setup_in_front() {
        val stack = mutableListOf<NavKey>(Route.Welcome, Route.Setup)

        val opened = stack.openTarget(OpenTarget.HOME)

        assertFalse(opened)
        assertEquals(listOf(Route.Welcome, Route.Setup), stack)
    }

    @Test
    fun a_notification_tap_leads_to_the_home_of_the_phones_mode() {
        val stack = mutableListOf<NavKey>(Route.GuestHome, Route.Settings, Route.AlertSettings)

        val opened = stack.openTarget(OpenTarget.HOME)

        assertTrue(opened)
        assertEquals(listOf(Route.GuestHome), stack)
    }

    @Test
    fun the_scan_target_opens_the_code_scanner_over_the_home() {
        val stack = mutableListOf<NavKey>(Route.GuestHome, Route.Settings)

        val opened = stack.openTarget(OpenTarget.SCAN)

        assertTrue(opened)
        assertEquals(listOf(Route.GuestHome, Route.Scan), stack)
    }

    @Test
    fun the_scan_target_during_the_first_setup_keeps_the_setup_in_front() {
        val stack = mutableListOf<NavKey>(Route.Welcome, Route.Setup)

        val opened = stack.openTarget(OpenTarget.SCAN)

        assertFalse(opened)
        assertEquals(listOf(Route.Welcome, Route.Setup), stack)
    }

    @Test
    fun a_shared_code_opens_its_import_screen_on_top() {
        val stack = mutableListOf<NavKey>(Route.GuestHome)
        val pending = mutableMapOf<Long, String>()

        stack.openImport(code, pending, id = 7)

        assertEquals(listOf(Route.GuestHome, Route.ImportCode(7)), stack)
        assertEquals(mapOf(7L to code), pending)
    }

    @Test
    fun a_shared_code_stays_out_of_the_back_stack() {
        val stack = mutableListOf<NavKey>(Route.GuestHome)

        stack.openImport(code, mutableMapOf(), id = 7)

        assertTrue(stack.none { it.toString().contains(code) })
    }
}
