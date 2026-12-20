package fairylight.sunken.dev.ui.welcome

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WelcomeScreenTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun a_short_sentence_and_a_button_that_starts_the_setup() {
        var started = 0
        rule.setContent { FairylightTheme { WelcomeScreen(onStart = { started++ }) } }

        rule.onNodeWithText("The awareness team comes to you.").assertIsDisplayed()
        rule.onNodeWithText("Start setup").performScrollTo().performClick()

        assertEquals(1, started)
    }
}
