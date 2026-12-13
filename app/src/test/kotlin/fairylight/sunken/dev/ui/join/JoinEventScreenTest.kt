package fairylight.sunken.dev.ui.join

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.sunken.dev.event.EventMode
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class JoinEventScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val calls = mutableListOf<String>()

    @Test
    fun offers_scanning_practice_and_organizing() {
        rule.setContent {
            FairylightTheme {
                JoinEventScreen(
                    onScan = { calls += "scan" },
                    onPractice = { calls += "practice" },
                    onOrganize = { calls += "organize" },
                    onOpenSettings = {},
                )
            }
        }
        rule.onNodeWithText("Join tonight's event").assertIsDisplayed()
        rule.onNodeWithText("Scan the code").performScrollTo().performClick()
        rule.onNodeWithText("Practise first").performScrollTo().performClick()
        rule.onNodeWithText("Organize an event").performScrollTo().performClick()
        assertEquals(listOf("scan", "practice", "organize"), calls)
    }

    @Test
    fun home_depends_on_the_event() {
        assertEquals(Home.JOIN, homeFor(EventMode.None))
    }
}
