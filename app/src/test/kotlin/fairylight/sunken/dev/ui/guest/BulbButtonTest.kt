package fairylight.sunken.dev.ui.guest

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions.OnClick
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.unit.height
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
    private val label = "Alert the awareness team"

    private fun show(enabled: Boolean = true) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            FairylightTheme { BulbButton(onTriggered = { triggered++ }, enabled = enabled, onHoldingChange = { holding += it }) }
        }
    }

    private val holding = mutableListOf<Boolean>()

    private fun bulb() = rule.onNodeWithContentDescription(label)

    private fun compositionChanges(): Long = Recomposer.runningRecomposers.value.sumOf { it.changeCount }

    @Test
    fun the_resting_glow_redraws_without_recomposing() {
        show()
        rule.mainClock.advanceTimeBy(100)
        val before = compositionChanges()

        rule.mainClock.advanceTimeBy(2_000)

        assertEquals(before, compositionChanges())
    }

    @Test
    fun it_tells_when_a_hold_starts_and_ends() {
        show()
        rule.mainClock.advanceTimeBy(100)
        bulb().performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(500)
        assertEquals(listOf(true), holding)
        bulb().performTouchInput { up() }
        rule.mainClock.advanceTimeBy(100)
        assertEquals(listOf(true, false), holding)
    }

    @Test
    fun it_counts_as_in_use_while_the_call_is_being_confirmed() {
        show()
        rule.mainClock.advanceTimeBy(100)
        bulb().performSemanticsAction(SemanticsActions.OnClick)
        rule.mainClock.advanceTimeBy(100)
        assertEquals(listOf(true), holding)
        rule.onNodeWithText("Cancel").performClick()
        rule.mainClock.advanceTimeBy(100)
        assertEquals(listOf(true, false), holding)
    }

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
    fun a_call_from_the_firefly_feels_like_one_from_the_lock_screen() {
        show()
        bulb().performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(2_100)
        bulb().performTouchInput { up() }
        rule.mainClock.advanceTimeBy(100)

        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val vibrator = context.getSystemService(android.os.VibratorManager::class.java).defaultVibrator
        org.junit.Assert.assertArrayEquals(fairylight.sunken.dev.haptics.SentHaptics.SENT, org.robolectric.Shadows.shadowOf(vibrator).pattern)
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
    fun accessibility_click_asks_for_confirmation_then_triggers() {
        show()
        bulb().performSemanticsAction(SemanticsActions.OnClick)
        rule.mainClock.advanceTimeBy(500)
        assertEquals(0, triggered)
        rule.onNodeWithText("Alert now").performClick()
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

    @Test
    fun disabling_mid_hold_does_not_trigger() {
        var enabled by mutableStateOf(true)
        rule.mainClock.autoAdvance = false
        rule.setContent { FairylightTheme { BulbButton(onTriggered = { triggered++ }, enabled = enabled) } }
        bulb().performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(1_000)
        enabled = false
        rule.mainClock.advanceTimeBy(3_000)
        assertEquals(0, triggered)
    }

    @Test
    fun scrolling_the_screen_over_the_bulb_does_not_trigger() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            FairylightTheme {
                Box(Modifier.height(400.dp)) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Spacer(Modifier.height(100.dp))
                        BulbButton(onTriggered = { triggered++ }, enabled = true)
                        Spacer(Modifier.height(1_000.dp))
                    }
                }
            }
        }
        bulb().performTouchInput { down(center) }
        repeat(12) {
            bulb().performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(0f, -15f)) }
            rule.mainClock.advanceTimeBy(250)
        }
        bulb().performTouchInput { up() }
        rule.mainClock.advanceTimeBy(100)
        assertEquals(0, triggered)
    }

    @Test
    fun a_held_finger_may_drift_a_little_even_on_a_scrolling_screen() {
        val scroll = androidx.compose.foundation.ScrollState(0)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            FairylightTheme {
                Box(Modifier.height(400.dp)) {
                    Column(Modifier.verticalScroll(scroll)) {
                        Spacer(Modifier.height(100.dp))
                        BulbButton(onTriggered = { triggered++ }, enabled = true)
                        Spacer(Modifier.height(1_000.dp))
                    }
                }
            }
        }
        val step = with(rule.density) { 10.dp.toPx() }
        bulb().performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(300)
        repeat(3) {
            bulb().performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(0f, step)) }
            rule.mainClock.advanceTimeBy(100)
        }
        rule.mainClock.advanceTimeBy(1_600)
        bulb().performTouchInput { up() }
        rule.mainClock.advanceTimeBy(100)

        assertEquals(1, triggered)
        assertEquals(0, scroll.value)
    }

    @Test
    fun drifting_far_from_where_the_hold_started_cancels() {
        show()
        val far = with(rule.density) { 60.dp.toPx() }
        bulb().performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(300)
        bulb().performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(far, 0f)) }
        rule.mainClock.advanceTimeBy(3_000)

        assertEquals(0, triggered)
    }

    @Test
    fun keyboard_enter_asks_for_confirmation() {
        show()
        bulb().requestFocus()
        bulb().assertIsFocused()
        bulb().performKeyInput { pressKey(Key.Enter) }
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("Alert now").assertIsDisplayed()
        assertEquals(0, triggered)
    }

    @Test
    fun disabled_bulb_offers_no_accessibility_action() {
        show(enabled = false)
        bulb().assert(SemanticsMatcher.keyNotDefined(OnClick))
    }

    @Test
    fun open_dialog_closes_when_bulb_becomes_disabled() {
        var enabled by mutableStateOf(true)
        rule.mainClock.autoAdvance = false
        rule.setContent { FairylightTheme { BulbButton(onTriggered = { triggered++ }, enabled = enabled) } }
        bulb().performSemanticsAction(SemanticsActions.OnClick)
        rule.mainClock.advanceTimeBy(500)
        enabled = false
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("Alert now").assertDoesNotExist()
        assertEquals(0, triggered)
    }

    @Test
    fun talkback_hears_what_double_tap_does() {
        show()
        val action = bulb().fetchSemanticsNode().config[SemanticsActions.OnClick]
        assertEquals("Alert the awareness team", action.label)
    }

    @Test
    fun holding_beside_the_firefly_still_counts() {
        show()
        bulb().performTouchInput { down(Offset(4f, 4f)) }
        rule.mainClock.advanceTimeBy(2_500)
        assertEquals(1, triggered)
    }

    @Test
    fun sliding_out_of_the_touch_area_cancels() {
        show()
        bulb().performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(500)
        bulb().performTouchInput { moveTo(Offset(-40f, -40f)) }
        rule.mainClock.advanceTimeBy(3_000)
        assertEquals(0, triggered)
    }

    @Test
    fun the_touch_area_is_larger_than_the_firefly() {
        show()
        val bounds = bulb().fetchSemanticsNode().boundsInRoot
        val density = rule.density.density
        assertEquals(true, bounds.height / density >= 300f && bounds.width / density > 280f)
    }

    private fun showIn(height: androidx.compose.ui.unit.Dp?) {
        rule.setContent {
            FairylightTheme {
                Box(if (height == null) Modifier.verticalScroll(rememberScrollState()) else Modifier.height(height)) {
                    BulbButton(onTriggered = {}, enabled = true, caption = { androidx.compose.material3.Text("Hold to alert") })
                }
            }
        }
    }

    @Test
    fun with_room_the_firefly_has_its_full_size() {
        showIn(null)

        val bounds = rule.onNodeWithContentDescription(label).getBoundsInRoot()
        val caption = rule.onNodeWithText("Hold to alert", useUnmergedTree = true).getBoundsInRoot()
        assertEquals("280 dp of firefly above the caption", 280f, (caption.top - bounds.top).value, 0.5f)
        assertEquals(bounds.bottom.value, caption.bottom.value, 0.5f)
    }

    @Test
    fun a_lower_room_makes_the_firefly_smaller_and_keeps_the_caption_whole() {
        showIn(200.dp)

        val bounds = rule.onNodeWithContentDescription(label).getBoundsInRoot()
        val caption = rule.onNodeWithText("Hold to alert", useUnmergedTree = true).getBoundsInRoot()
        assertEquals(200f, (bounds.bottom - bounds.top).value, 0.5f)
        assertEquals("the caption ends at the bottom of the room", bounds.bottom.value, caption.bottom.value, 0.5f)
    }
}
