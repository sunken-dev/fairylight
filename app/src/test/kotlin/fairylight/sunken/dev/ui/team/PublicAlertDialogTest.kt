package fairylight.sunken.dev.ui.team

import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.sunken.dev.ui.common.assertBetween
import fairylight.sunken.dev.ui.common.openKeyboard
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PublicAlertDialogTest {
    @get:Rule
    val rule = createComposeRule()

    private var sent: String? = null

    private fun show() = rule.setContent { FairylightTheme { PublicAlertDialog(onSend = { sent = it }, onDismiss = {}) } }

    @Test
    @Config(qualifiers = "w360dp-h640dp-mdpi")
    fun on_a_small_screen_the_buttons_stay_above_the_keyboard_while_typing() {
        show()
        rule.onNode(hasSetTextAction()).assertIsFocused().performTextInput("Exit B is closed")

        rule.openKeyboard(300)

        rule.assertBetween("Cancel", 0f, 340f)
        rule.assertBetween("Next", 0f, 340f)
        rule.onNodeWithText("Next").performClick()
        rule.onNodeWithText("Send to all guests").performClick()
        assertEquals("Exit B is closed", sent)
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land-mdpi")
    fun held_sideways_the_buttons_can_be_scrolled_to_above_the_keyboard() {
        show()
        rule.onNode(hasSetTextAction()).performTextInput("Exit B is closed")

        rule.openKeyboard(290)

        rule.onNodeWithText("Next").performScrollTo()
        rule.assertBetween("Next", 0f, 121f)
    }
}
