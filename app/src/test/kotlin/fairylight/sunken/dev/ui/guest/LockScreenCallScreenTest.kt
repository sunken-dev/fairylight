package fairylight.sunken.dev.ui.guest

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.GuestAlertState
import fairylight.core.GuestPhase
import fairylight.sunken.dev.ui.theme.FairylightTheme
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onRoot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.junit.Rule
import org.junit.Test
import fairylight.sunken.dev.ui.common.controlsInLiveRegions
import fairylight.sunken.dev.ui.common.said
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LockScreenCallScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private var calls = 0
    private var closed = 0

    private val call = androidx.compose.runtime.mutableStateOf(GuestAlertState())

    private fun show(
        start: GuestAlertState = GuestAlertState(),
        canCall: Boolean = true,
        keepOpen: Boolean = false,
        holdStartMillis: Long = HOLD_START_MILLIS,
        setupStep: fairylight.sunken.dev.setup.SetupStep = fairylight.sunken.dev.setup.SetupStep.READY,
        radioRunning: Boolean = true,
    ) {
        call.value = start
        rule.mainClock.autoAdvance = false
        rule.setContent {
            FairylightTheme {
                LockScreenCallScreen(
                    call = call.value,
                    canCall = canCall,
                    radioRunning = radioRunning,
                    keepOpen = keepOpen,
                    setupStep = setupStep,
                    holdStartMillis = holdStartMillis,
                    onCall = {
                        calls++
                        call.value = GuestAlertState(phase = GuestPhase.SENT)
                    },
                    onClose = { closed++ },
                )
            }
        }
    }

    private fun firefly() = rule.onNodeWithContentDescription("Alert the awareness team")

    @Test
    fun it_closes_when_no_hold_starts_within_three_seconds() {
        show()
        rule.mainClock.advanceTimeBy(2_900)
        assertEquals(0, closed)
        rule.mainClock.advanceTimeBy(300)
        assertEquals(1, closed)
        assertEquals(0, calls)
    }

    @Test
    fun a_longer_time_to_act_from_the_phone_settings_keeps_it_open_longer() {
        show(holdStartMillis = 10_000)
        rule.mainClock.advanceTimeBy(9_900)
        assertEquals(0, closed)
        rule.mainClock.advanceTimeBy(300)
        assertEquals(1, closed)
    }

    private fun liveRegion() = rule.onNode(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.LiveRegion))

    private fun liveRegionOf(text: String) =
        rule.onNode(fairylight.sunken.dev.ui.common.liveAreaSaying(text)).fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.LiveRegion]

    @Test
    fun the_first_status_of_a_call_is_announced_by_the_live_region_that_was_already_there() {
        show()
        val before = liveRegion().fetchSemanticsNode().id

        call.value = GuestAlertState(phase = GuestPhase.SENT)
        rule.mainClock.advanceTimeBy(100)

        val region = rule.onNode(fairylight.sunken.dev.ui.common.liveAreaSaying("Sent")).fetchSemanticsNode()
        assertEquals(before, region.id)
    }

    @Test
    fun the_live_region_stays_the_same_node_while_the_status_changes() {
        show(GuestAlertState(phase = GuestPhase.SENT))
        val before = liveRegion().fetchSemanticsNode().id

        call.value = GuestAlertState(phase = GuestPhase.COMING)
        rule.mainClock.advanceTimeBy(100)

        val region = rule.onNode(fairylight.sunken.dev.ui.common.liveAreaSaying("Someone is coming")).fetchSemanticsNode()
        assertEquals(before, region.id)
        assertEquals("Someone is coming", region.said())
    }

    @Test
    fun the_call_status_holds_no_controls_of_the_screen() {
        show(GuestAlertState(phase = GuestPhase.SENT, noPeersNearby = true))

        assertEquals(emptyList<String>(), rule.controlsInLiveRegions())
    }

    @Test
    fun a_problem_with_the_call_is_announced_at_once_like_on_the_home_screen() {
        show(GuestAlertState(phase = GuestPhase.SENT, noPeersNearby = true))

        assertEquals(androidx.compose.ui.semantics.LiveRegionMode.Assertive, liveRegionOf("Team not reachable yet"))
    }

    @Test
    fun not_reachable_and_no_answer_show_as_one_status_announced_at_once() {
        show(GuestAlertState(phase = GuestPhase.SENT, noPeersNearby = true, showFallback = true))

        rule.onNodeWithText("Team not reachable, no answer yet").assertExists()
        rule.onNodeWithText("No answer yet").assertDoesNotExist()
        assertEquals(androidx.compose.ui.semantics.LiveRegionMode.Assertive, liveRegionOf("Team not reachable, no answer yet"))
    }

    @Test
    fun with_bluetooth_off_it_says_so_and_how_to_fix_it_from_the_lock_screen_not_to_open_the_app() {
        show(GuestAlertState(phase = GuestPhase.SENT), setupStep = fairylight.sunken.dev.setup.SetupStep.BLUETOOTH, radioRunning = false)

        rule.onNodeWithText("Not sent yet. Bluetooth is off. Turn it on in Quick Settings.").assertExists()
        rule.onNodeWithText("Open Fairylight", substring = true).assertDoesNotExist()
        assertEquals(androidx.compose.ui.semantics.LiveRegionMode.Assertive, liveRegionOf("Not sent yet. Bluetooth is off. Turn it on in Quick Settings."))
    }

    @Test
    fun before_a_call_a_setup_problem_shows_and_keeps_the_screen_open() {
        show(setupStep = fairylight.sunken.dev.setup.SetupStep.BLUETOOTH)

        rule.mainClock.advanceTimeBy(10_000)

        rule.onNodeWithText("Bluetooth is off. Turn it on in Quick Settings.").assertExists()
        assertEquals(0, closed)
    }

    @Test
    fun a_battery_hint_is_left_to_the_app() {
        show(setupStep = fairylight.sunken.dev.setup.SetupStep.BATTERY)

        rule.mainClock.advanceTimeBy(3_200)

        rule.onNodeWithText("Battery", substring = true).assertDoesNotExist()
        assertEquals(1, closed)
    }

    @Test
    fun without_a_running_radio_the_call_is_not_sent_yet() {
        show(GuestAlertState(phase = GuestPhase.SENT), radioRunning = false)

        rule.onNodeWithText("Not sent yet. Open Fairylight.").assertExists()
    }

    @Test
    fun someone_coming_is_announced_at_once() {
        show(GuestAlertState(phase = GuestPhase.COMING))

        assertEquals(androidx.compose.ui.semantics.LiveRegionMode.Assertive, liveRegionOf("Someone is coming"))
    }

    @Test
    fun progress_is_announced_politely() {
        show(GuestAlertState(phase = GuestPhase.SENT))

        assertEquals(androidx.compose.ui.semantics.LiveRegionMode.Polite, liveRegionOf("Sent"))
    }

    @Test
    @org.robolectric.annotation.Config(qualifiers = "w320dp-h480dp")
    fun with_large_text_on_a_small_screen_the_call_status_can_be_scrolled_to() {
        call.value = GuestAlertState(phase = GuestPhase.SENT, noPeersNearby = true)
        rule.setContent {
            val density = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, 2f)) {
                FairylightTheme { LockScreenCallScreen(call = call.value, canCall = true, radioRunning = true, keepOpen = true, onCall = {}, onClose = {}) }
            }
        }

        rule.onNodeWithText("Team not reachable yet").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun a_hold_starting_at_the_last_moment_still_counts() {
        show()
        rule.mainClock.advanceTimeBy(2_990)
        firefly().performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(2_100)
        assertEquals(0, closed)
        assertEquals(1, calls)
    }

    @Test
    fun after_calling_it_stays_and_shows_the_call() {
        show()
        firefly().performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(2_100)
        firefly().performTouchInput { up() }
        rule.mainClock.advanceTimeBy(10_000)
        assertEquals(1, calls)
        assertEquals(0, closed)
        rule.onNodeWithText("Sent").assertExists()
    }

    @Test
    fun it_stays_open_while_the_call_is_being_confirmed() {
        show()
        firefly().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        rule.mainClock.advanceTimeBy(10_000)
        assertEquals(0, closed)
        rule.onNodeWithText("Cancel").performClick()
        rule.mainClock.advanceTimeBy(3_100)
        assertEquals(1, closed)
    }

    @Test
    fun a_hold_that_starts_in_time_calls_after_two_seconds() {
        show()
        rule.mainClock.advanceTimeBy(2_500)
        firefly().performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(2_100)
        assertEquals(1, calls)
        assertEquals("starting in time is enough", 0, closed)
    }

    @Test
    fun letting_go_early_gives_three_new_seconds() {
        show()
        rule.mainClock.advanceTimeBy(1_000)
        firefly().performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(1_000)
        firefly().performTouchInput { up() }
        rule.mainClock.advanceTimeBy(2_900)
        assertEquals(0, closed)
        rule.mainClock.advanceTimeBy(300)
        assertEquals(1, closed)
        assertEquals(0, calls)
    }

    @Test
    fun with_a_call_open_it_stays_and_shows_how_the_call_is_going() {
        show(start = GuestAlertState(phase = GuestPhase.RECEIVED), canCall = false)
        rule.mainClock.advanceTimeBy(10_000)
        assertEquals(0, closed)
        rule.onNodeWithText("The team got your alert").assertExists()
    }

    private fun captions(tag: String) = rule.onAllNodes(
        androidx.compose.ui.test.hasTestTag(tag) and androidx.compose.ui.test.SemanticsMatcher("is placed") { it.layoutInfo.isPlaced },
        useUnmergedTree = true,
    ).fetchSemanticsNodes().size

    @Test
    fun after_calling_the_status_takes_the_place_of_the_holding_instruction() {
        show(keepOpen = true)
        assertEquals(1, captions(LOCK_CAPTION_TAG))
        val before = firefly().getBoundsInRoot()

        call.value = GuestAlertState(phase = GuestPhase.SENT)
        rule.mainClock.advanceTimeBy(1_000)

        assertEquals(0, captions(LOCK_CAPTION_TAG))
        assertEquals(before, firefly().getBoundsInRoot())
    }

    @Test
    fun without_an_answer_it_says_that_holding_the_firefly_alerts_again() {
        show(start = GuestAlertState(phase = GuestPhase.SENT))
        assertEquals(0, captions(HOLD_CAPTION_TAG))

        call.value = GuestAlertState(phase = GuestPhase.SENT, showFallback = true)
        rule.mainClock.advanceTimeBy(1_000)

        assertEquals(1, captions(HOLD_CAPTION_TAG))
    }

    @Test
    fun with_talkback_it_does_not_close_by_itself() {
        show(keepOpen = true)
        rule.mainClock.advanceTimeBy(10_000)
        assertEquals(0, closed)
    }

    @Test
    fun it_can_be_closed_by_hand() {
        show()
        rule.onNodeWithContentDescription("Close").performTouchInput { down(center); up() }
        rule.mainClock.advanceTimeBy(200)
        assertEquals(1, closed)
    }

    @Test
    @Config(qualifiers = "w914dp-h411dp-land")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun held_sideways_what_to_do_and_how_the_alert_goes_sit_beside_the_firefly() {
        show(keepOpen = true)

        val root = rule.onRoot().getBoundsInRoot()
        val firefly = rule.onNodeWithContentDescription("Alert the awareness team").getBoundsInRoot()
        val caption = rule.onNode(androidx.compose.ui.test.hasTestTag(LOCK_CAPTION_TAG) and androidx.compose.ui.test.SemanticsMatcher("is placed") { it.layoutInfo.isPlaced }, useUnmergedTree = true).assertIsDisplayed().getBoundsInRoot()
        assertTrue("$caption beside $firefly", caption.left >= firefly.right)
        assertTrue("$caption in the right half of $root", caption.left >= root.right / 2)
        assertTrue("$firefly in the left half of $root", firefly.right <= root.right / 2)
    }
}
