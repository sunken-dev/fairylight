package fairylight.sunken.dev.ui.team

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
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
        rule.onNodeWithText("Stop being an anchor").performClick()
        assertEquals(1, stopped)
    }

    @Test
    fun shows_its_beacon_code_permanently() {
        rule.setContent { FairylightTheme { AnchorScreen(zone = "Bar", phonesInRange = 0, charging = true, onStop = {}, beaconCode = "FLB1:00000000000000ff") } }
        rule.onNodeWithContentDescription("Beacon code", substring = true).assertExists()
    }
}
