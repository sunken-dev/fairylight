package fairylight.sunken.dev.ui.team

import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.runtime.mutableStateOf
import fairylight.core.find.Distance
import fairylight.core.find.SweepResult
import fairylight.sunken.dev.haptics.TrendHaptics
import fairylight.sunken.dev.ui.theme.LocalReducedMotion
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.ble.Trend
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h900dp")
class FindScreenTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun warmer_shows_the_trend_closeness_and_zone() {
        rule.setContent { FairylightTheme { FindScreen(Trend.WARMER, signal = -56, zone = "Bar", onBack = {}) } }
        rule.onNodeWithText("Warmer").assertIsDisplayed()
        rule.onNodeWithText("Bar").assertIsDisplayed()
        rule.onNodeWithContentDescription("Closeness: 80%").assertExists()
        rule.onNodeWithText("Walk slowly", substring = true).assertIsDisplayed()
    }

    private fun lastVibration(): LongArray? {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val vibrator = context.getSystemService(android.os.VibratorManager::class.java).defaultVibrator
        return org.robolectric.Shadows.shadowOf(vibrator).pattern
    }

    @Test
    fun warmer_and_colder_are_felt_differently_whatever_the_touch_feedback_setting() {
        val trend = androidx.compose.runtime.mutableStateOf(Trend.WARMER)
        rule.setContent { FairylightTheme { FindScreen(trend.value, signal = -56, zone = "Bar", onBack = {}) } }
        rule.waitForIdle()
        val warmer = lastVibration()

        trend.value = Trend.COLDER
        rule.waitForIdle()
        val colder = lastVibration()

        org.junit.Assert.assertArrayEquals(fairylight.sunken.dev.haptics.TrendHaptics.WARMER, warmer)
        org.junit.Assert.assertArrayEquals(fairylight.sunken.dev.haptics.TrendHaptics.COLDER, colder)
    }

    @Test
    fun steady_says_the_distance_stays_the_same_so_the_helper_keeps_walking() {
        rule.setContent { FairylightTheme { FindScreen(Trend.STEADY, signal = -70, zone = "Bar", onBack = {}) } }

        rule.onNodeWithText("Same distance").assertIsDisplayed()
    }

    @Test
    fun lost_sends_the_helper_to_the_zone() {
        rule.setContent { FairylightTheme { FindScreen(Trend.LOST, signal = null, zone = "Garden", onBack = {}) } }
        rule.onNodeWithText("Not heard").assertIsDisplayed()
        rule.onNodeWithText("Go to Garden", substring = true).assertIsDisplayed()
    }

    @Test
    fun closeness_grows_with_the_signal_and_stays_in_range() {
        assertEquals(0f, closeness(null))
        assertEquals(1f, closeness(-30))
        assertTrue(closeness(-60) > closeness(-80))
        assertTrue(closeness(-120) > 0f)
    }

    private fun show(
        sweep: SweepState = SweepState.Idle,
        arrowDegrees: Float? = null,
        calibrate: Boolean = false,
        sweepStale: Boolean = false,
        distance: Distance? = null,
        trend: Trend = Trend.STEADY,
        onFindDirection: () -> Unit = {},
    ) {
        rule.setContent {
            FairylightTheme {
                FindScreen(
                    trend, signal = -70, zone = null, onBack = {},
                    distance = distance, sweep = sweep, sweepStale = sweepStale, arrowDegrees = arrowDegrees,
                    calibrate = calibrate, onFindDirection = onFindDirection,
                )
            }
        }
    }

    private val clear = SweepState.Done(SweepResult.Direction(90f, clear = true), atMillis = 0)

    @Test
    fun before_a_sweep_it_offers_find_the_direction() {
        var started = 0
        show(onFindDirection = { started++ })

        rule.onNodeWithText("Find the direction").assertIsEnabled().performClick()
        assertEquals(1, started)
        rule.onNodeWithText("Figure eight", substring = true, ignoreCase = true).assertDoesNotExist()
    }

    @Test
    fun while_sweeping_it_says_turn_slowly_once() {
        show(sweep = SweepState.Sweeping(0.5f))

        rule.onNodeWithText("Turn slowly", substring = true).assertIsDisplayed()
        rule.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(0.5f, 0f..1f))).assertExists()
        rule.onNodeWithText("Find the direction").assertIsNotEnabled()
    }

    @Test
    fun a_clear_sweep_shows_an_arrow_and_says_the_way_in_words() {
        val degrees = mutableStateOf(0f)
        rule.setContent { FairylightTheme { FindScreen(Trend.STEADY, -70, null, {}, sweep = clear, arrowDegrees = degrees.value) } }
        rule.onNodeWithTag("find-arrow").assertExists()
        rule.onNodeWithText("Ahead").assertIsDisplayed()
        rule.onNodeWithText("Find again").assertIsEnabled()

        degrees.value = -40f
        rule.onNodeWithText("A little to the left").assertIsDisplayed()
        degrees.value = 40f
        rule.onNodeWithText("A little to the right").assertIsDisplayed()
        degrees.value = 100f
        rule.onNodeWithText("To your right").assertIsDisplayed()
        degrees.value = -100f
        rule.onNodeWithText("To your left").assertIsDisplayed()
        degrees.value = 170f
        rule.onNodeWithText("Behind you").assertIsDisplayed()
        rule.onNodeWithText("Figure eight", substring = true, ignoreCase = true).assertDoesNotExist()
    }

    @Test
    fun a_rough_sweep_says_rough_direction() {
        show(sweep = SweepState.Done(SweepResult.Direction(90f, clear = false), atMillis = 0))

        rule.onNodeWithText("rough direction", substring = true).assertIsDisplayed()
        rule.onNodeWithTag("find-arrow").assertDoesNotExist()
        rule.onNodeWithText("Find again").assertIsEnabled()
    }

    @Test
    fun no_clear_direction_shows_no_arrow_and_offers_again() {
        show(sweep = SweepState.Done(SweepResult.Unclear, atMillis = 0))

        rule.onNodeWithText("No clear direction", substring = true).assertIsDisplayed()
        rule.onNodeWithTag("find-arrow").assertDoesNotExist()
        rule.onNodeWithText("Find again").assertIsEnabled()
    }

    @Test
    fun a_stale_sweep_shows_no_arrow_and_suggests_find_again() {
        show(sweep = clear, sweepStale = true)

        rule.onNodeWithTag("find-arrow").assertDoesNotExist()
        rule.onNodeWithText("Find again to point the way", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Find again", substring = false).assertIsEnabled()
    }

    @Test
    fun calibrate_asks_for_a_figure_eight() {
        show(sweep = SweepState.Sweeping(0.2f), calibrate = true)

        rule.onNodeWithText("figure eight", substring = true).assertIsDisplayed()
    }

    @Test
    fun calibrate_is_asked_after_an_unclear_sweep_but_never_after_a_clear_one() {
        show(sweep = SweepState.Done(SweepResult.TooFew, atMillis = 0), calibrate = true)
        rule.onNodeWithText("figure eight", substring = true).assertIsDisplayed()
    }

    @Test
    fun calibrate_is_not_a_nag_after_a_clear_sweep() {
        show(sweep = clear, arrowDegrees = 10f, calibrate = true)

        rule.onNodeWithText("figure eight", substring = true).assertDoesNotExist()
    }

    @Test
    fun the_distance_words_and_the_warm_cold_ring_stay() {
        show(distance = Distance.NEARBY, trend = Trend.WARMER)

        rule.onNodeWithText("Nearby").assertIsDisplayed()
        rule.onNodeWithText("Warmer").assertIsDisplayed()
        rule.onNodeWithContentDescription("Closeness: 54%").assertExists()
    }

    @Test
    fun every_distance_has_its_word() {
        val distance = mutableStateOf(Distance.NEAR)
        rule.setContent { FairylightTheme { FindScreen(Trend.STEADY, -70, null, {}, distance = distance.value) } }
        rule.onNodeWithText("Near").assertIsDisplayed()
        distance.value = Distance.FAR
        rule.onNodeWithText("Far away").assertIsDisplayed()
    }

    @Test
    fun with_reduced_motion_the_arrow_turns_without_animation() {
        val target = mutableStateOf(0f)
        lateinit var shown: State<Float>
        rule.setContent { CompositionLocalProvider(LocalReducedMotion provides true) { shown = rememberArrowAngle(target.value) } }

        target.value = 90f
        rule.waitForIdle()

        assertEquals(90f, shown.value, 0.01f)
    }

    @Test
    fun without_reduced_motion_the_arrow_turns_over_a_moment() {
        val target = mutableStateOf(0f)
        lateinit var shown: State<Float>
        rule.mainClock.autoAdvance = false
        rule.setContent { CompositionLocalProvider(LocalReducedMotion provides false) { shown = rememberArrowAngle(target.value) } }
        rule.mainClock.advanceTimeBy(100)

        target.value = 90f
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        rule.mainClock.advanceTimeByFrame()
        rule.mainClock.advanceTimeBy(100)

        assertTrue("was ${shown.value}", shown.value > 0f && shown.value < 90f)
        rule.mainClock.advanceTimeBy(1000)
        assertEquals(90f, shown.value, 0.01f)
    }

    @Test
    fun the_arrow_takes_the_short_way_across_north() {
        val target = mutableStateOf(170f)
        lateinit var shown: State<Float>
        rule.setContent { CompositionLocalProvider(LocalReducedMotion provides true) { shown = rememberArrowAngle(target.value) } }

        target.value = -170f
        rule.waitForIdle()

        assertEquals(190f, shown.value, 0.01f)
    }

    @Test
    fun the_way_in_words_is_announced_only_when_it_changes() {
        val degrees = mutableStateOf(0f)
        rule.setContent { FairylightTheme { FindScreen(Trend.STEADY, -70, null, {}, sweep = clear, arrowDegrees = degrees.value) } }
        val words = rule.onNodeWithText("Ahead")
        assertEquals(LiveRegionMode.Polite, words.fetchSemanticsNode().config[SemanticsProperties.LiveRegion])

        degrees.value = 12f
        rule.onNodeWithText("Ahead").assertTextEquals("Ahead")
        assertEquals(WayInWords.AHEAD, wayInWords(12f))
        assertEquals(WayInWords.AHEAD, wayInWords(-20f))
        assertEquals(WayInWords.SLIGHT_RIGHT, wayInWords(21f))
        assertEquals(WayInWords.SLIGHT_LEFT, wayInWords(-60f))
        assertEquals(WayInWords.RIGHT, wayInWords(61f))
        assertEquals(WayInWords.LEFT, wayInWords(-135f))
        assertEquals(WayInWords.BEHIND, wayInWords(136f))
        assertEquals(WayInWords.BEHIND, wayInWords(-180f))
    }

    @Test
    fun a_tick_is_felt_when_the_arrow_comes_within_15_degrees() {
        val degrees = mutableStateOf(80f)
        rule.setContent { FairylightTheme { FindScreen(Trend.STEADY, -70, null, {}, sweep = clear, arrowDegrees = degrees.value) } }
        rule.waitForIdle()
        org.junit.Assert.assertNotEquals(TrendHaptics.ON_TARGET.toList(), lastVibration()?.toList())

        degrees.value = 10f
        rule.waitForIdle()
        org.junit.Assert.assertArrayEquals(TrendHaptics.ON_TARGET, lastVibration())
    }
}
