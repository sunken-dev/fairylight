package fairylight.sunken.dev.ui.team

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.sunken.dev.ui.theme.FairylightTheme
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AnchorScreenTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun shows_zone_and_phones_and_can_stop() {
        var stopped = 0
        rule.setContent { FairylightTheme { AnchorScreen(zone = "Bar", phonesInRange = 4, charging = false, onStop = { stopped++ }) } }
        rule.onNodeWithText("Bar", substring = true).assertIsDisplayed()
        rule.onNodeWithText("4", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Plug in", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Stop being a beacon").performClick()
        assertEquals(1, stopped)
    }

    @Test
    fun warns_when_the_beacon_can_no_longer_pass_calls_on() {
        var fixed = 0
        rule.setContent {
            FairylightTheme {
                AnchorScreen(zone = "Bar", phonesInRange = 0, charging = true, onStop = {}, banner = {
                    fairylight.sunken.dev.ui.setup.SetupBanner(fairylight.sunken.dev.setup.SetupStep.BLUETOOTH, onFix = { fixed++ })
                })
            }
        }

        rule.onNodeWithText("Bluetooth is off", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Fix").performClick()

        assertEquals(1, fixed)
    }

    @Test
    @org.robolectric.annotation.Config(qualifiers = "w360dp-h640dp")
    fun stays_clear_of_the_system_bars_when_it_scrolls() {
        var view: android.view.View? = null
        rule.setContent {
            view = androidx.compose.ui.platform.LocalView.current
            val density = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, 2f)) {
                FairylightTheme { AnchorScreen(zone = "Bar", phonesInRange = 3, charging = false, onStop = {}, beaconCode = "FLB1:00000000000000ff") }
            }
        }
        rule.runOnIdle {
            val bars = androidx.core.graphics.Insets.of(0, 96, 0, 144)
            val insets = androidx.core.view.WindowInsetsCompat.Builder().setInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars(), bars).build()
            androidx.core.view.ViewCompat.dispatchApplyWindowInsets(view!!, insets)
        }
        val root = rule.onRoot().getBoundsInRoot()
        val bottomBar = with(rule.density) { 144.toDp() }
        val topBar = with(rule.density) { 96.toDp() }

        val stop = rule.onNodeWithText("Stop being a beacon").performScrollTo().getBoundsInRoot()
        val title = rule.onNodeWithText("Beacon · Bar").performScrollTo().getBoundsInRoot()

        assertTrue("stop above the navigation bar: $stop", stop.bottom <= root.bottom - bottomBar + 0.5.dp)
        assertTrue("title below the status bar: $title", title.top >= topBar - 0.5.dp)
    }

    @Test
    fun shows_its_beacon_code_permanently() {
        rule.setContent { FairylightTheme { AnchorScreen(zone = "Bar", phonesInRange = 0, charging = true, onStop = {}, beaconCode = "FLB1:00000000000000ff") } }
        rule.onNodeWithContentDescription("Beacon code", substring = true).assertExists()
    }
}
