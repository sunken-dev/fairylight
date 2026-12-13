package fairylight.sunken.dev.ui.team

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.EventId
import fairylight.core.event.EventInfo
import fairylight.sunken.dev.crypto.EventKeys
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TeamHomeScreenTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun lists_event_and_zones_and_opens_codes() {
        var codes = 0
        val team = EventKeys.newEvent(EventInfo(EventId(1), "Kellerparty", 0, 3_600_000, 2, listOf("Bar", "Garden")))
        rule.setContent {
            FairylightTheme { TeamHomeScreen(team = team, deviceSecure = true, onShowCodes = { codes++ }, onOpenSettings = {}, onSetScreenLock = {}) }
        }
        rule.onNodeWithText("Kellerparty", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Garden").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Show codes").performScrollTo().performClick()
        assertEquals(1, codes)
        rule.onNodeWithText("This phone has no screen lock", substring = true).assertDoesNotExist()
    }

    @Test
    fun warns_when_screen_lock_was_removed() {
        var lock = 0
        val team = EventKeys.newEvent(EventInfo(EventId(1), "Kellerparty", 0, 3_600_000, 2, listOf("Bar")))
        rule.setContent {
            FairylightTheme { TeamHomeScreen(team = team, deviceSecure = false, onShowCodes = {}, onOpenSettings = {}, onSetScreenLock = { lock++ }) }
        }
        rule.onNodeWithText("This phone has no screen lock", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Set a screen lock").performScrollTo().performClick()
        assertEquals(1, lock)
    }
}
