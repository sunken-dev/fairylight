package fairylight.sunken.dev.ui.team

import android.content.Context
import android.os.VibrationEffect
import android.os.VibratorManager
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.ble.Trend
import fairylight.core.find.Distance
import fairylight.core.find.SweepResult
import fairylight.sunken.dev.find.UwbState
import fairylight.sunken.dev.haptics.TrendHaptics
import fairylight.sunken.dev.ui.theme.FairylightTheme
import fairylight.sunken.dev.ui.theme.LocalReducedMotion
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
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
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vibrator = context.getSystemService(VibratorManager::class.java).defaultVibrator
        return shadowOf(vibrator).pattern
    }

    @Test
    fun warmer_and_colder_are_felt_differently_whatever_the_touch_feedback_setting() {
        val trend = mutableStateOf(Trend.WARMER)
        rule.setContent { FairylightTheme { FindScreen(trend.value, signal = -56, zone = "Bar", onBack = {}) } }
        rule.waitForIdle()
        val warmer = lastVibration()

        trend.value = Trend.COLDER
        rule.waitForIdle()
        val colder = lastVibration()

        assertArrayEquals(TrendHaptics.WARMER, warmer)
        assertArrayEquals(TrendHaptics.COLDER, colder)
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
        uwb: UwbState? = null,
        onFindDirection: () -> Unit = {},
    ) {
        rule.setContent {
            FairylightTheme {
                FindScreen(
                    trend, signal = -70, zone = null, onBack = {},
                    distance = distance, sweep = sweep, sweepStale = sweepStale, arrowDegrees = arrowDegrees,
                    calibrate = calibrate, uwb = uwb, onFindDirection = onFindDirection,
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

    private val rough = SweepState.Done(SweepResult.Direction(90f, clear = false), atMillis = 0)

    @Test
    fun a_rough_sweep_shows_a_faded_arrow_and_says_rough_direction() {
        show(sweep = rough, arrowDegrees = -100f)

        rule.onNodeWithTag("find-arrow").assertExists()
        rule.onNodeWithTag("find-arrow").assert(SemanticsMatcher.expectValue(ArrowRough, true))
        rule.onNodeWithText("To your left").assertIsDisplayed()
        rule.onNodeWithText("rough direction", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Find again").assertIsEnabled()
    }

    @Test
    fun a_clear_arrow_is_not_faded() {
        show(sweep = clear, arrowDegrees = -100f)

        rule.onNodeWithTag("find-arrow").assertExists()
        rule.onNodeWithTag("find-arrow").assert(SemanticsMatcher.expectValue(ArrowRough, false))
        rule.onNodeWithText("rough direction", substring = true).assertDoesNotExist()
    }

    @Test
    fun a_rough_sweep_without_its_arrow_still_says_rough_direction() {
        show(sweep = rough, sweepStale = true)

        rule.onNodeWithTag("find-arrow").assertDoesNotExist()
        rule.onNodeWithText("rough direction", substring = true).assertIsDisplayed()
    }

    @Test
    fun no_tick_is_felt_when_a_rough_arrow_comes_within_15_degrees() {
        val degrees = mutableStateOf(80f)
        rule.setContent { FairylightTheme { FindScreen(Trend.STEADY, -70, null, {}, sweep = rough, arrowDegrees = degrees.value) } }
        rule.waitForIdle()
        val before = lastVibration()?.toList()

        degrees.value = 10f
        rule.waitForIdle()

        rule.onNodeWithTag("find-arrow").assert(SemanticsMatcher.expectValue(ArrowRough, true))
        assertEquals(before, lastVibration()?.toList())
        assertNotEquals(TrendHaptics.ON_TARGET.toList(), lastVibration()?.toList())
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
    fun a_stale_sweep_neither_draws_its_arrow_nor_ticks() {
        show(sweep = clear, arrowDegrees = 10f, sweepStale = true)
        rule.waitForIdle()

        rule.onNodeWithTag("find-arrow").assertDoesNotExist()
        assertNotEquals(TrendHaptics.ON_TARGET.toList(), lastVibration()?.toList())
    }

    @Test
    fun calibrate_asks_for_a_figure_eight() {
        show(sweep = SweepState.Sweeping(0.2f), calibrate = true)

        rule.onNodeWithText("figure eight", substring = true).assertIsDisplayed()
    }

    @Test
    fun calibrate_is_asked_after_a_sweep_with_too_few_samples() {
        show(sweep = SweepState.Done(SweepResult.TooFew, atMillis = 0), calibrate = true)
        rule.onNodeWithText("figure eight", substring = true).assertIsDisplayed()
    }

    @Test
    fun a_fresh_sweep_kept_from_its_arrow_by_an_unsure_compass_asks_to_calibrate_not_to_find_again() {
        show(sweep = clear, arrowDegrees = null, calibrate = true)

        rule.onNodeWithTag("find-arrow").assertDoesNotExist()
        rule.onNodeWithText("figure eight", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Find again to point the way", substring = true).assertDoesNotExist()
    }

    @Test
    fun a_rough_sweep_kept_from_its_arrow_by_an_unsure_compass_asks_to_calibrate() {
        show(sweep = rough, arrowDegrees = null, calibrate = true)

        rule.onNodeWithText("figure eight", substring = true).assertIsDisplayed()
        rule.onNodeWithText("rough direction", substring = true).assertIsDisplayed()
    }

    @Test
    fun a_stale_sweep_with_an_unsure_compass_suggests_both_finding_again_and_calibrating() {
        show(sweep = clear, sweepStale = true, calibrate = true)

        rule.onNodeWithText("Find again to point the way", substring = true).assertIsDisplayed()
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
    fun uwb_metres_replace_the_distance_words() {
        val uwb = mutableStateOf<UwbState?>(UwbState.Ranging(3.4f, null))
        rule.setContent { FairylightTheme { FindScreen(Trend.STEADY, -70, null, {}, distance = Distance.NEARBY, uwb = uwb.value) } }
        rule.onNodeWithText("About 3 m").assertIsDisplayed()
        rule.onNodeWithText("Nearby").assertDoesNotExist()

        uwb.value = UwbState.Ranging(0.3f, null)
        rule.onNodeWithText("About 1 m").assertIsDisplayed()

        uwb.value = UwbState.Ranging(null, null)
        rule.onNodeWithText("Nearby").assertIsDisplayed()
        uwb.value = UwbState.Unavailable
        rule.onNodeWithText("Nearby").assertIsDisplayed()
        rule.onNodeWithText("About", substring = true).assertDoesNotExist()
    }

    @Test
    fun a_uwb_angle_replaces_the_sweep_arrow() {
        val uwb = mutableStateOf<UwbState?>(UwbState.Ranging(2f, -40f))
        rule.setContent { FairylightTheme { FindScreen(Trend.STEADY, -70, null, {}, sweep = clear, arrowDegrees = 100f, uwb = uwb.value) } }
        rule.onNodeWithTag("find-arrow").assertExists()
        rule.onNodeWithText("A little to the left").assertIsDisplayed()
        rule.onNodeWithText("To your right").assertDoesNotExist()

        uwb.value = UwbState.Ranging(2f, null)
        rule.onNodeWithText("To your right").assertIsDisplayed()
        rule.onNodeWithText("A little to the left").assertDoesNotExist()
    }

    @Test
    fun a_uwb_angle_points_the_way_without_a_sweep_or_a_compass() {
        show(sweep = SweepState.Sweeping(0.3f), calibrate = true, uwb = UwbState.Ranging(2f, 170f))

        rule.onNodeWithTag("find-arrow").assertExists()
        rule.onNodeWithText("Behind you").assertIsDisplayed()
        rule.onNodeWithText("figure eight", substring = true).assertDoesNotExist()
    }

    @Test
    fun a_tick_is_felt_when_the_uwb_arrow_comes_within_15_degrees() {
        val uwb = mutableStateOf<UwbState?>(UwbState.Ranging(2f, 80f))
        rule.setContent { FairylightTheme { FindScreen(Trend.STEADY, -70, null, {}, uwb = uwb.value) } }
        rule.waitForIdle()
        assertNotEquals(TrendHaptics.ON_TARGET.toList(), lastVibration()?.toList())

        uwb.value = UwbState.Ranging(2f, -10f)
        rule.waitForIdle()
        assertArrayEquals(TrendHaptics.ON_TARGET, lastVibration())
    }

    @Test
    fun busy_says_another_team_member_is_finding_precisely() {
        val uwb = mutableStateOf<UwbState?>(UwbState.Busy)
        rule.setContent { FairylightTheme { FindScreen(Trend.STEADY, -70, null, {}, distance = Distance.NEAR, uwb = uwb.value) } }
        rule.onNodeWithText("Another team member is finding precisely.").assertIsDisplayed()
        rule.onNodeWithText("Near").assertIsDisplayed()

        uwb.value = UwbState.Unavailable
        rule.onNodeWithText("Another team member", substring = true).assertDoesNotExist()
    }

    @Test
    fun the_busy_line_does_not_move_the_screen() {
        val uwb = mutableStateOf<UwbState?>(UwbState.Unavailable)
        rule.setContent { FairylightTheme { FindScreen(Trend.STEADY, -70, null, {}, distance = Distance.NEAR, uwb = uwb.value) } }
        fun top(text: String) = rule.onNodeWithText(text).getUnclippedBoundsInRoot().top
        val before = listOf(top("Same distance"), top("Near"), top("Find the direction"))

        uwb.value = UwbState.Busy
        rule.onNodeWithText("Another team member is finding precisely.").assertIsDisplayed()

        assertEquals(before, listOf(top("Same distance"), top("Near"), top("Find the direction")))
    }

    @Test
    fun held_flat_a_line_asks_to_hold_the_phone_upright_without_moving_the_screen() {
        val flat = mutableStateOf(false)
        rule.setContent {
            FairylightTheme {
                FindScreen(Trend.STEADY, -70, null, {}, sweep = clear, arrowDegrees = 100f, uwb = UwbState.Ranging(3f, null), holdUpright = flat.value)
            }
        }
        fun top(text: String) = rule.onNodeWithText(text).getUnclippedBoundsInRoot().top
        rule.onNodeWithText("Hold your phone upright", substring = true).assertDoesNotExist()
        val before = listOf(top("Same distance"), top("About 3 m"), top("To your right"), top("Find again"))

        flat.value = true

        rule.onNodeWithText("Hold your phone upright in portrait to see where they are.").assertIsDisplayed()
        rule.onNodeWithTag("find-arrow").assertExists()
        assertEquals(before, listOf(top("Same distance"), top("About 3 m"), top("To your right"), top("Find again")))
    }

    @Test
    fun the_busy_line_and_the_upright_line_share_one_place() {
        val uwb = mutableStateOf<UwbState?>(UwbState.Busy)
        val flat = mutableStateOf(false)
        rule.setContent { FairylightTheme { FindScreen(Trend.STEADY, -70, null, {}, distance = Distance.NEAR, uwb = uwb.value, holdUpright = flat.value) } }
        val busyTop = rule.onNodeWithText("Another team member is finding precisely.").getUnclippedBoundsInRoot().top
        val nearTop = rule.onNodeWithText("Near").getUnclippedBoundsInRoot().top

        uwb.value = UwbState.Ranging(null, null)
        flat.value = true

        rule.onNodeWithText("Another team member", substring = true).assertDoesNotExist()
        assertEquals(busyTop, rule.onNodeWithText("Hold your phone upright", substring = true).getUnclippedBoundsInRoot().top)
        assertEquals(nearTop, rule.onNodeWithText("Near").getUnclippedBoundsInRoot().top)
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
        Snapshot.sendApplyNotifications()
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
    fun the_way_in_words_are_a_polite_live_region_and_name_each_side() {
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
    fun the_way_in_words_changes_only_6_degrees_past_a_border() {
        var shown: WayInWords? = null
        fun at(degrees: Float) = wayInWords(degrees, shown).also { shown = it }

        assertEquals(WayInWords.AHEAD, at(0f))
        assertEquals(listOf(WayInWords.AHEAD), listOf(18f, 22f, 26f, 19f, 22f).map(::at).distinct())
        assertEquals(WayInWords.SLIGHT_RIGHT, at(26.5f))
        assertEquals(listOf(WayInWords.SLIGHT_RIGHT), listOf(22f, 18f, 14.5f, 21f).map(::at).distinct())
        assertEquals(WayInWords.AHEAD, at(14f))
        assertEquals(WayInWords.BEHIND, at(-170f))
        assertEquals(WayInWords.BEHIND, at(-130f))
        assertEquals(WayInWords.LEFT, at(-128f))
        assertEquals(WayInWords.LEFT, at(-140f))
        assertEquals(WayInWords.BEHIND, wayInWords(178f, shown = null))
    }

    @Test
    fun the_way_in_words_keep_their_word_while_the_arrow_wobbles_at_a_border() {
        val degrees = mutableStateOf(0f)
        rule.setContent { FairylightTheme { FindScreen(Trend.STEADY, -70, null, {}, sweep = clear, arrowDegrees = degrees.value) } }
        rule.onNodeWithText("Ahead").assertIsDisplayed()

        for (wobble in listOf(18f, 22f, 18f, 22f)) {
            degrees.value = wobble
            rule.onNodeWithText("Ahead").assertIsDisplayed()
        }
        degrees.value = 30f
        rule.onNodeWithText("A little to the right").assertIsDisplayed()
        for (wobble in listOf(22f, 18f, 22f, 18f)) {
            degrees.value = wobble
            rule.onNodeWithText("A little to the right").assertIsDisplayed()
        }
    }

    @Test
    fun pointing_the_way_starts_within_15_degrees_and_ends_only_past_21() {
        assertEquals(listOf(false, true, true, true, false, true), listOf(30f, 15f, 16f, 21f, 21.5f, -14f).runningFold(false) { pointed, degrees -> pointsTheWay(degrees, pointed) }.drop(1))
        assertEquals(false, pointsTheWay(null, pointed = true))
        assertEquals(false, pointsTheWay(null, pointed = false))
    }

    @Test
    fun the_tick_is_felt_again_when_an_arrow_comes_back_after_a_gap() {
        val stale = mutableStateOf(false)
        rule.setContent { FairylightTheme { FindScreen(Trend.STEADY, -70, null, {}, sweep = clear, arrowDegrees = 10f, sweepStale = stale.value) } }
        rule.waitForIdle()
        assertArrayEquals(TrendHaptics.ON_TARGET, lastVibration())
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSystemService(VibratorManager::class.java).defaultVibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 1), -1))

        stale.value = true
        rule.waitForIdle()
        stale.value = false
        rule.waitForIdle()

        assertArrayEquals(TrendHaptics.ON_TARGET, lastVibration())
    }

    @Test
    fun the_tick_is_felt_once_while_the_arrow_wobbles_at_15_degrees() {
        val degrees = mutableStateOf(14f)
        rule.setContent { FairylightTheme { FindScreen(Trend.STEADY, -70, null, {}, sweep = clear, arrowDegrees = degrees.value) } }
        rule.waitForIdle()
        assertArrayEquals(TrendHaptics.ON_TARGET, lastVibration())
        val context = ApplicationProvider.getApplicationContext<Context>()
        val marker = longArrayOf(0, 1)
        context.getSystemService(VibratorManager::class.java).defaultVibrator.vibrate(VibrationEffect.createWaveform(marker, -1))

        degrees.value = 16f
        rule.waitForIdle()
        degrees.value = 14f
        rule.waitForIdle()

        assertArrayEquals(marker, lastVibration())
    }

    @Test
    fun a_tick_is_felt_when_the_arrow_comes_within_15_degrees() {
        val degrees = mutableStateOf(80f)
        rule.setContent { FairylightTheme { FindScreen(Trend.STEADY, -70, null, {}, sweep = clear, arrowDegrees = degrees.value) } }
        rule.waitForIdle()
        assertNotEquals(TrendHaptics.ON_TARGET.toList(), lastVibration()?.toList())

        degrees.value = 10f
        rule.waitForIdle()
        assertArrayEquals(TrendHaptics.ON_TARGET, lastVibration())
    }
}
