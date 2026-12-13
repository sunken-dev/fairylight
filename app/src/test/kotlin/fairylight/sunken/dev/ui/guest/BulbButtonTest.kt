package fairylight.sunken.dev.ui.guest

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class BulbButtonTest {
    @get:Rule
    val rule = createComposeRule()

    private var triggered = 0
    private val label = "Hold for 2 seconds to call the awareness team"

    private fun show(enabled: Boolean = true) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            FairylightTheme { BulbButton(onTriggered = { triggered++ }, enabled = enabled) }
        }
    }

    private fun bulb() = rule.onNodeWithContentDescription(label)

    @Test
    fun hold_two_seconds_triggers_once() {
        show()
        bulb().performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(2_100)
        rule.mainClock.advanceTimeBy(3_000)
        bulb().performTouchInput { up() }
        rule.mainClock.advanceTimeBy(100)
        assertEquals(1, triggered)
    }

    @Test
    fun release_at_1900ms_does_not_trigger() {
        show()
        bulb().performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(1_900)
        bulb().performTouchInput { up() }
        rule.mainClock.advanceTimeBy(3_000)
        assertEquals(0, triggered)
    }

    @Test
    fun moving_out_of_bounds_cancels() {
        show()
        bulb().performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(500)
        bulb().performTouchInput { moveTo(Offset(-200f, -200f)) }
        rule.mainClock.advanceTimeBy(3_000)
        assertEquals(0, triggered)
    }

    @Test
    fun accessibility_action_asks_for_confirmation_then_triggers() {
        show()
        bulb().performCustomAccessibilityActionWithLabel("Call the awareness team")
        rule.mainClock.advanceTimeBy(500)
        assertEquals(0, triggered)
        rule.onNodeWithText("Call now").performClick()
        rule.mainClock.advanceTimeBy(500)
        assertEquals(1, triggered)
    }

    @Test
    fun accessibility_click_asks_for_confirmation_and_cancel_sends_nothing() {
        show()
        bulb().assertHasClickAction()
        bulb().performSemanticsAction(SemanticsActions.OnClick)
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("Cancel").performClick()
        rule.mainClock.advanceTimeBy(500)
        assertEquals(0, triggered)
    }

    @Test
    fun disabled_bulb_ignores_input() {
        show(enabled = false)
        bulb().performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(3_000)
        bulb().performTouchInput { up() }
        bulb().assertIsNotEnabled()
        assertEquals(0, triggered)
    }
}
