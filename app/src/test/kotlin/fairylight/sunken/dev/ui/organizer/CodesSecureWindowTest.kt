package fairylight.sunken.dev.ui.organizer

import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
class CodesSecureWindowTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun secure() = rule.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE

    @Test
    fun team_code_blocks_screenshots_only_while_shown() {
        val team = EventKeys.newEvent(EventInfo(EventId(1), "Kellerparty", 0, 3_600_000, 1, listOf("Bar")))
        rule.setContent { FairylightTheme { CodesContent(team = team, onShareEntrance = {}, onNewVersion = {}) } }
        assertEquals(0, secure())
        rule.onNodeWithText("Team code").performClick()
        rule.waitForIdle()
        assertEquals(WindowManager.LayoutParams.FLAG_SECURE, secure())
        rule.onNodeWithText("Entrance code").performClick()
        rule.waitForIdle()
        assertEquals(0, secure())
    }
}
