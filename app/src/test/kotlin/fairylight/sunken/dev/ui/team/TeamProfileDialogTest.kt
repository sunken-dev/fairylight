package fairylight.sunken.dev.ui.team

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.ZoneId
import fairylight.sunken.dev.team.TeamProfile
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TeamProfileDialogTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun save_needs_a_name_and_a_zone() {
        var saved: TeamProfile? = null
        rule.setContent {
            FairylightTheme { TeamProfileDialog(zones = listOf("Bar", "Main room"), initial = null, onSave = { saved = it }, onDismiss = null) }
        }
        rule.onNodeWithText("Save").assertIsNotEnabled()
        rule.onNodeWithText("Your name for the team").performTextInput("Kim")
        rule.onNodeWithText("Save").assertIsNotEnabled()
        rule.onNodeWithText("Main room").performClick()
        rule.onNodeWithText("Save").assertIsEnabled().performClick()
        assertEquals(TeamProfile("Kim", ZoneId(1)), saved)
    }
}
