package fairylight.sunken.dev.ui.organizer

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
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
class CodesScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val team = EventKeys.newEvent(EventInfo(EventId(1), "Kellerparty", 0, 3_600_000, 1, listOf("Bar")))
    private val calls = mutableListOf<String>()

    private fun show() {
        rule.setContent {
            FairylightTheme {
                CodesContent(team = team, onShareEntrance = { calls += "share" }, onNewVersion = { calls += "new" })
            }
        }
    }

    @Test
    fun entrance_tab_shows_code_and_share_without_warning() {
        show()
        rule.onNodeWithContentDescription("Entrance code for Kellerparty").assertIsDisplayed()
        rule.onNodeWithText("Share").performScrollTo().performClick()
        rule.onNodeWithText("Only show this code on screen", substring = true).assertDoesNotExist()
        assertEquals(listOf("share"), calls)
    }

    @Test
    fun go_to_event_is_always_offered() {
        rule.setContent {
            FairylightTheme { CodesScreen(team = team, onNewVersion = {}, onBack = { calls += "back" }, onGoToEvent = { calls += "event" }) }
        }
        rule.onNodeWithText("Go to event").assertIsDisplayed().performClick()
        assertEquals(listOf("event"), calls)
    }

    @Test
    fun team_tab_warns_and_offers_a_new_version_after_confirming() {
        show()
        rule.onNodeWithText("Team code").performClick()
        rule.onNodeWithText("Only show this code on screen", substring = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Share").assertDoesNotExist()
        rule.onNodeWithText("Version 1", substring = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("New team code version").performScrollTo().performClick()
        rule.onNodeWithText("Create new version").performClick()
        assertEquals(listOf("new"), calls)
    }
}
