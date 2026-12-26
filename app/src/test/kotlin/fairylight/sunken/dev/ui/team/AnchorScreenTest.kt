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
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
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
        rule.onNodeWithText("This phone leaves the event.", substring = true).assertIsDisplayed()
        assertEquals(0, stopped)
        rule.onNodeWithText("Leave").performClick()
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
                FairylightTheme { AnchorScreen(zone = "Bar", phonesInRange = 3, charging = false, onStop = {}, beaconCode = "FLB2:AAECAwQFBgcICQoLDA0ODwABAgMEBQYHCAkKCwwNDg8AAQIDBAUGBwgJCgsMDQ4PAAECAwQFBgcICQoLDA0ODw") }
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

    private fun held_sideways_shows_the_whole_code_left_of_everything_else(fontScale: Float) {
        var stopped = 0
        rule.setContent {
            val density = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, fontScale)) {
                FairylightTheme {
                    AnchorScreen(zone = "Bar", phonesInRange = 3, charging = false, onStop = { stopped++ }, beaconCode = "FLB2:AAECAwQFBgcICQoLDA0ODwABAgMEBQYHCAkKCwwNDg8AAQIDBAUGBwgJCgsMDQ4PAAECAwQFBgcICQoLDA0ODw", banner = {
                        fairylight.sunken.dev.ui.setup.SetupBanner(fairylight.sunken.dev.setup.SetupStep.BLUETOOTH, onFix = {})
                    })
                }
            }
        }
        val root = rule.onRoot().getBoundsInRoot()

        val code = rule.onNodeWithContentDescription("Beacon code", substring = true).getBoundsInRoot()

        assertTrue("code wholly on screen: $code, $root", code.top >= root.top - 0.5.dp && code.bottom <= root.bottom + 0.5.dp)
        assertEquals("square", code.width.value, code.height.value, 0.5f)
        // Only the screen's margins and the code's white border lie around it.
        assertTrue("code fills the height: $code, $root", code.height >= root.height - 56.dp - 0.5.dp)
        for (text in listOf("Bluetooth is off", "Beacon · Bar", "Stop being a beacon")) {
            val node = rule.onNodeWithText(text, substring = true).performScrollTo().assertIsDisplayed().getBoundsInRoot()
            assertTrue("$text right of the code: $code, $node", code.right <= node.left)
        }
        rule.onNodeWithText("Stop being a beacon").performClick()
        rule.onNodeWithText("This phone leaves the event.", substring = true).assertIsDisplayed()
        assertEquals(0, stopped)
        rule.onNodeWithText("Leave").performClick()
        assertEquals(1, stopped)
    }

    @Test
    @org.robolectric.annotation.Config(qualifiers = "w800dp-h360dp-land")
    fun held_sideways_the_whole_code_sits_left_of_everything_else() = held_sideways_shows_the_whole_code_left_of_everything_else(1f)

    @Test
    @org.robolectric.annotation.Config(qualifiers = "w640dp-h360dp-land")
    fun held_sideways_on_a_small_phone_the_whole_code_sits_left_of_everything_else() = held_sideways_shows_the_whole_code_left_of_everything_else(1f)

    @Test
    @org.robolectric.annotation.Config(qualifiers = "w800dp-h360dp-land")
    fun held_sideways_with_large_text_the_whole_code_stays_on_screen_and_stop_in_reach() = held_sideways_shows_the_whole_code_left_of_everything_else(2f)

    @Test
    @org.robolectric.annotation.Config(qualifiers = "w640dp-h360dp-land")
    fun held_sideways_on_a_small_phone_with_large_text_the_whole_code_stays_on_screen() = held_sideways_shows_the_whole_code_left_of_everything_else(2f)

    @Test
    fun upright_the_code_sits_between_the_title_and_stop() {
        rule.setContent { FairylightTheme { AnchorScreen(zone = "Bar", phonesInRange = 0, charging = true, onStop = {}, beaconCode = "FLB2:AAECAwQFBgcICQoLDA0ODwABAgMEBQYHCAkKCwwNDg8AAQIDBAUGBwgJCgsMDQ4PAAECAwQFBgcICQoLDA0ODw") } }

        val title = rule.onNodeWithText("Beacon · Bar").getBoundsInRoot()
        val code = rule.onNodeWithContentDescription("Beacon code", substring = true).getBoundsInRoot()
        val stop = rule.onNodeWithText("Stop being a beacon").performScrollTo().getBoundsInRoot()

        assertTrue("title above the code: $title, $code", title.bottom <= code.top)
        assertTrue("stop below the code: $code, $stop", code.bottom <= stop.top)
    }

    @Test
    fun shows_its_beacon_code_permanently() {
        rule.setContent { FairylightTheme { AnchorScreen(zone = "Bar", phonesInRange = 0, charging = true, onStop = {}, beaconCode = "FLB2:AAECAwQFBgcICQoLDA0ODwABAgMEBQYHCAkKCwwNDg8AAQIDBAUGBwgJCgsMDQ4PAAECAwQFBgcICQoLDA0ODw") } }
        rule.onNodeWithContentDescription("Beacon code", substring = true).assertExists()
    }
}
