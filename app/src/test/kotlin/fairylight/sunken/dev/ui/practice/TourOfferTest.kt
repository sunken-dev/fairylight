package fairylight.sunken.dev.ui.practice

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TourOfferTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun offers_the_tour_and_says_nothing_is_sent() {
        val answers = mutableListOf<String>()
        rule.setContent { FairylightTheme { TourOffer(team = false, onStart = { answers += "start" }, onLater = { answers += "later" }) } }
        rule.onNodeWithText("Take a quick tour?").assertIsDisplayed()
        rule.onNodeWithText("Nothing is sent", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Start tour").performClick()
        assertEquals(listOf("start"), answers)
    }

    @Test
    fun the_team_tour_names_the_team_side() {
        val answers = mutableListOf<String>()
        rule.setContent { FairylightTheme { TourOffer(team = true, onStart = {}, onLater = { answers += "later" }) } }
        rule.onNodeWithText("alerts, reports and the chat", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Not now").performClick()
        assertEquals(listOf("later"), answers)
    }
}
