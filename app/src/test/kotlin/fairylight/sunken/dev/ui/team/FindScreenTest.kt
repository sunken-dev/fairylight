package fairylight.sunken.dev.ui.team

import androidx.compose.ui.test.assertIsDisplayed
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

@RunWith(AndroidJUnit4::class)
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
}
