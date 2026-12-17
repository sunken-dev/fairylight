package fairylight.sunken.dev.ui.organizer

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.performTouchInput
import org.junit.Assert.assertTrue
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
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
                CodesContent(team = team, onShareEntrance = { calls += "share" }, onNewVersion = { calls += "new" }, onShareTeam = { calls += "team:" + it.take(4) })
            }
        }
    }

    @Test
    fun the_code_on_screen_is_offered_by_nfc_only_while_shown() {
        var shown by androidx.compose.runtime.mutableStateOf(true)
        val owner = TestOwner()
        rule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(androidx.lifecycle.compose.LocalLifecycleOwner provides owner) {
                FairylightTheme {
                    if (shown) CodesContent(team = team, onShareEntrance = {}, onNewVersion = {}, offerByNfc = true)
                }
            }
        }
        rule.onNodeWithText("Or hold both phones back to back (NFC).").performScrollTo()
        assertTrue(fairylight.sunken.dev.nfc.NfcInvite.offered!!.startsWith("https://fairylight.sunken.dev/e#"))
        // In the background (Home pressed, another app in front) nothing is offered.
        rule.runOnIdle { owner.registry.currentState = androidx.lifecycle.Lifecycle.State.STARTED }
        rule.waitForIdle()
        assertEquals(null, fairylight.sunken.dev.nfc.NfcInvite.offered)
        rule.runOnIdle { owner.registry.currentState = androidx.lifecycle.Lifecycle.State.RESUMED }
        rule.waitForIdle()
        rule.onNodeWithText("Team code").performClick()
        rule.waitForIdle()
        assertTrue(fairylight.sunken.dev.nfc.NfcInvite.offered!!.startsWith("FLT1:"))
        shown = false
        rule.waitForIdle()
        assertEquals(null, fairylight.sunken.dev.nfc.NfcInvite.offered)
    }

    @Test
    fun entrance_tab_shows_code_and_share_without_warning() {
        show()
        rule.onNodeWithContentDescription("Guest code for Kellerparty").assertIsDisplayed()
        rule.onNodeWithText("Share").performScrollTo().performClick()
        rule.onNodeWithText("Anyone with the code acts as the team", substring = true).assertDoesNotExist()
        assertEquals(listOf("share"), calls)
    }

    @Test
    fun team_code_is_shared_only_after_reading_the_warning_and_sliding_to_the_end() {
        show()
        rule.onNodeWithText("Team code").performClick()
        rule.onNodeWithText("Share or print the team code").performScrollTo().performClick()
        rule.onNodeWithText("Anyone with this code acts as your awareness team", substring = true).assertIsDisplayed()
        val slider = rule.onNodeWithContentDescription("Slide or hold to share")
        slider.performTouchInput { click(centerLeft + Offset(80f, 0f)) }
        slider.performTouchInput { swipe(centerLeft + Offset(40f, 0f), center, durationMillis = 400) }
        rule.waitForIdle()
        assertTrue("tapping or sliding halfway shares nothing", calls.isEmpty())
        slider.performTouchInput { swipe(centerLeft + Offset(40f, 0f), centerRight + Offset(40f, 0f), durationMillis = 400) }
        rule.waitForIdle()
        assertEquals(1, calls.size)
        assertTrue(calls.single().startsWith("team:"))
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
    fun a_new_version_needs_the_lock_out_warning_and_a_full_slide() {
        show()
        rule.onNodeWithText("Team code").performClick()
        rule.onNodeWithText("Anyone with the code acts as the team", substring = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Share").assertDoesNotExist()
        rule.onNodeWithText("Version 1", substring = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("New team code version").performScrollTo().performClick()
        rule.onNodeWithText("lose all team messages", substring = true).assertIsDisplayed()
        val slider = rule.onNodeWithContentDescription("Slide or hold to make a new version")
        slider.performTouchInput { swipe(centerLeft + Offset(40f, 0f), center, durationMillis = 400) }
        rule.waitForIdle()
        assertTrue("sliding halfway creates nothing", calls.isEmpty())
        slider.performTouchInput { swipe(centerLeft + Offset(40f, 0f), centerRight + Offset(40f, 0f), durationMillis = 400) }
        rule.waitForIdle()
        assertEquals(listOf("new"), calls)
    }

    private class TestOwner : androidx.lifecycle.LifecycleOwner {
        val registry = androidx.lifecycle.LifecycleRegistry.createUnsafe(this).apply { currentState = androidx.lifecycle.Lifecycle.State.RESUMED }
        override val lifecycle: androidx.lifecycle.Lifecycle get() = registry
    }
}
