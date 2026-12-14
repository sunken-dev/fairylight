package fairylight.sunken.dev.ui.profile

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.sunken.dev.profile.UserProfile
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProfileDialogTest {
    @get:Rule
    val rule = createComposeRule()

    private var saved: UserProfile? = null

    private fun show(initial: UserProfile? = null) = rule.setContent {
        FairylightTheme { ProfileDialog(initial = initial, onSave = { saved = it }, onDismiss = null) }
    }

    @Test
    fun says_it_can_be_a_nickname_and_saves_name_with_pronouns() {
        show()
        rule.onNodeWithText("does not have to be your real name", substring = true).assertExists()
        rule.onNodeWithText("Save").assertIsNotEnabled()
        rule.onNodeWithText("Name or nickname").performTextInput("Kim")
        rule.onNodeWithText("they/them").performScrollTo().performClick()
        rule.onNodeWithText("Save").assertIsEnabled().performClick()
        assertEquals(UserProfile("Kim", "they/them"), saved)
    }

    @Test
    fun pronouns_are_optional_and_can_be_typed() {
        show(UserProfile("Kim", null))
        rule.onNodeWithText("Other").performScrollTo().performClick()
        rule.onNodeWithText("Your pronouns").performTextInput("xe/xem")
        rule.onNodeWithText("Save").performClick()
        assertEquals(UserProfile("Kim", "xe/xem"), saved)
    }
}
