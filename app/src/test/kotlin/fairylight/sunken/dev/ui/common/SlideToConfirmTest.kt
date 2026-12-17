package fairylight.sunken.dev.ui.common

import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Besides sliding, holding still confirms (WCAG 2.5.7: an alternative to dragging), but never a tap. */
@RunWith(AndroidJUnit4::class)
class SlideToConfirmTest {
    @get:Rule
    val rule = createComposeRule()

    private var confirmed = 0

    private fun show() {
        rule.mainClock.autoAdvance = false
        rule.setContent { FairylightTheme { SlideToConfirm("Slide or hold to share", onConfirmed = { confirmed++ }) } }
    }

    private fun slider() = rule.onNodeWithContentDescription("Slide or hold to share")

    @Test
    fun holding_without_dragging_confirms_once() {
        show()

        slider().performTouchInput { down(centerLeft + androidx.compose.ui.geometry.Offset(40f, 0f)) }
        rule.mainClock.advanceTimeBy(3_500)
        slider().performTouchInput { up() }
        rule.mainClock.advanceTimeBy(1_000)

        assertEquals(1, confirmed)
    }

    private val onHandle get() = androidx.compose.ui.geometry.Offset(40f, 0f)

    @Test
    fun a_small_drift_while_holding_still_confirms() {
        show()

        slider().performTouchInput { down(centerLeft + onHandle) }
        rule.mainClock.advanceTimeBy(250)
        slider().performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(30f, 12f)) }
        rule.mainClock.advanceTimeBy(3_500)
        slider().performTouchInput { up() }
        rule.mainClock.advanceTimeBy(1_000)

        assertEquals(1, confirmed)
    }

    @Test
    fun drifting_far_off_a_hold_confirms_nothing() {
        show()

        slider().performTouchInput { down(centerLeft + onHandle) }
        rule.mainClock.advanceTimeBy(250)
        slider().performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(0f, 200f)) }
        rule.mainClock.advanceTimeBy(3_500)
        slider().performTouchInput { up() }
        rule.mainClock.advanceTimeBy(1_000)

        assertEquals(0, confirmed)
    }

    @Test
    fun dragging_the_handle_to_the_end_confirms() {
        show()

        slider().performTouchInput {
            down(centerLeft + onHandle)
            moveTo(centerRight, delayMillis = 50)
            up()
        }
        rule.mainClock.advanceTimeBy(1_000)

        assertEquals(1, confirmed)
    }

    @Test
    fun letting_go_of_a_hold_early_confirms_nothing() {
        show()

        slider().performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(1_000)
        slider().performTouchInput { up() }
        rule.mainClock.advanceTimeBy(3_000)

        assertEquals(0, confirmed)
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun keyboard_focus_is_visible() {
        val keyboard = object : androidx.compose.ui.input.InputModeManager {
            override val inputMode = androidx.compose.ui.input.InputMode.Keyboard
            override fun requestInputMode(inputMode: androidx.compose.ui.input.InputMode) = true
        }
        rule.mainClock.autoAdvance = false
        rule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalInputModeManager provides keyboard) {
                FairylightTheme { SlideToConfirm("Slide or hold to share", onConfirmed = { confirmed++ }) }
            }
        }
        val unfocused = slider().captureToImage().asAndroidBitmap()

        slider().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
        rule.mainClock.advanceTimeBy(500)
        val focused = slider().captureToImage().asAndroidBitmap()

        org.junit.Assert.assertFalse("focus changes how it looks", unfocused.sameAs(focused))
    }

    @Test
    fun a_tap_confirms_nothing() {
        show()

        slider().performTouchInput { click(center) }
        rule.mainClock.advanceTimeBy(3_000)

        assertEquals(0, confirmed)
    }
}
