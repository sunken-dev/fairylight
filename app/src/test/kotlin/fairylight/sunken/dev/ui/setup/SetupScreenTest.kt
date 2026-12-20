package fairylight.sunken.dev.ui.setup

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.sunken.dev.setup.SetupStep
import fairylight.sunken.dev.setup.VendorFamily
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SetupScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val calls = mutableListOf<String>()

    private fun showStep(step: SetupStep, permanentlyDenied: Boolean = false) {
        rule.setContent {
            FairylightTheme {
                SetupStepContent(
                    step = step,
                    permissionsPermanentlyDenied = permanentlyDenied,
                    vendor = VendorFamily.SAMSUNG,
                    onPrimary = { calls += "primary" },
                    onOpenAppSettings = { calls += "appSettings" },
                    onOpenHelp = { calls += "help" },
                )
            }
        }
    }

    @Test
    fun opened_on_top_of_another_screen_it_has_a_back_arrow() {
        rule.setContent {
            FairylightTheme {
                SetupStepContent(
                    step = SetupStep.BLUETOOTH,
                    permissionsPermanentlyDenied = false,
                    vendor = VendorFamily.SAMSUNG,
                    onPrimary = {},
                    onOpenAppSettings = {},
                    onOpenHelp = {},
                    onBack = { calls += "back" },
                )
            }
        }

        rule.onNodeWithContentDescription("Back").performClick()

        assertEquals(listOf("back"), calls)
    }

    @Test
    fun permissions_step_asks_to_allow() {
        showStep(SetupStep.PERMISSIONS)
        rule.onNodeWithText("Allow").performClick()
        assertEquals(listOf("primary"), calls)
    }

    @Test
    fun permanently_denied_permissions_lead_to_app_settings() {
        showStep(SetupStep.PERMISSIONS, permanentlyDenied = true)
        rule.onNodeWithText("Open app settings").performClick()
        assertEquals(listOf("appSettings"), calls)
    }

    @Test
    fun bluetooth_step_has_one_action() {
        showStep(SetupStep.BLUETOOTH)
        rule.onNodeWithText("Turn on Bluetooth").performClick()
        assertEquals(listOf("primary"), calls)
    }

    @Test
    fun vendor_step_names_the_maker_setting() {
        showStep(SetupStep.VENDOR)
        rule.onNodeWithText("Samsung", substring = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Done").performClick()
        assertEquals(listOf("primary"), calls)
    }

    @Test
    fun ready_step_continues() {
        showStep(SetupStep.READY)
        rule.onNodeWithText("You're ready").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Continue").performClick()
        assertEquals(listOf("primary"), calls)
    }

    @Test
    fun banner_visible_when_gap_and_fix_navigates() {
        rule.setContent {
            FairylightTheme { SetupBanner(step = SetupStep.BLUETOOTH, onFix = { calls += "fix" }) }
        }
        rule.onNodeWithText("Bluetooth is off. Alerts cannot be passed on.").assertIsDisplayed()
        rule.onNodeWithText("Fix").performClick()
        assertEquals(listOf("fix"), calls)
    }

    @Test
    fun no_banner_when_ready() {
        rule.setContent {
            FairylightTheme { SetupBanner(step = SetupStep.READY, onFix = {}) }
        }
        rule.onNodeWithText("Fix").assertDoesNotExist()
    }
}
