package fairylight.sunken.dev.ui.guest

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.event.GuestIdentity
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WristNumberFieldTest {
    @get:Rule
    val rule = createComposeRule()

    private val sent = mutableListOf<String>()

    @androidx.compose.runtime.Composable
    private fun Field() {
        var value by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
        WristNumberField(value = value, onValueChange = { value = it }, onSubmit = { sent += it }, identity = GuestIdentity.WRIST_NUMBER)
    }

    @Test
    fun the_wristband_number_is_no_password() {
        rule.setContent { FairylightTheme { Field() } }

        val field = rule.onNode(hasSetTextAction()).fetchSemanticsNode().config

        assertFalse("marked as password", field.contains(SemanticsProperties.Password))
        assertFalse("filled as password", field.getOrNull(SemanticsProperties.ContentType) == androidx.compose.ui.autofill.ContentType.Password)
    }

    @Test
    fun the_number_is_sent_with_one_send_button() {
        rule.setContent { FairylightTheme { Field() } }

        rule.onNode(hasSetTextAction()).performTextInput("1234")
        val sendActions = rule.onAllNodesWithText("Send number").fetchSemanticsNodes().size + 
            rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Send number")).fetchSemanticsNodes().size
        rule.onNodeWithContentDescription("Send number").performClick()

        assertEquals(1, sendActions)
        assertEquals(listOf("1234"), sent)
    }

    @Test
    fun the_field_has_no_remark_below_it() {
        rule.setContent { FairylightTheme { Field() } }

        assertEquals(0, rule.onAllNodesWithText("Only the team can read it.", substring = true).fetchSemanticsNodes().size)
    }
}
