package fairylight.sunken.dev.ui.guest

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.event.GuestIdentity
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WristNumberFieldTest {
    @get:Rule
    val rule = createComposeRule()

    private val sent = mutableListOf<String>()

    @Test
    fun the_wristband_number_is_no_password() {
        rule.setContent { FairylightTheme { WristNumberField(onSubmit = { sent += it }, identity = GuestIdentity.WRIST_NUMBER) } }

        val field = rule.onNode(hasSetTextAction()).fetchSemanticsNode().config

        assertFalse("marked as password", field.contains(SemanticsProperties.Password))
        assertFalse("filled as password", field.getOrNull(SemanticsProperties.ContentType) == androidx.compose.ui.autofill.ContentType.Password)
    }
}
