package fairylight.sunken.dev.guest

import android.content.ComponentName
import android.content.pm.ActivityInfo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LockScreenCallActivityTest {
    private val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val info: ActivityInfo = app.packageManager.getActivityInfo(ComponentName(app, LockScreenCallActivity::class.java), 0)

    @Test
    fun the_manifest_lets_the_system_show_it_over_the_lock_screen() {
        // Android 14+ starts it from the tile through the system UI, which only reads the manifest.
        val showWhenLocked = ActivityInfo::class.java.getField("FLAG_SHOW_WHEN_LOCKED").getInt(null)
        assertTrue(info.flags and showWhenLocked != 0)
    }

    @Test
    fun it_stays_out_of_recents_and_history_and_turns_with_the_phone() {
        assertTrue(info.flags and ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS != 0)
        assertTrue(info.flags and ActivityInfo.FLAG_NO_HISTORY != 0)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, info.screenOrientation)
        assertEquals(false, info.exported)
    }

    private val accessibility = app.getSystemService(android.view.accessibility.AccessibilityManager::class.java)

    @Test
    fun without_assistive_services_a_hold_has_to_start_within_three_seconds() {
        val timing = holdTiming(accessibility)

        assertEquals(HoldTiming(keepOpen = false, startMillis = fairylight.sunken.dev.ui.guest.HOLD_START_MILLIS), timing)
    }

    @Test
    fun any_assistive_service_keeps_the_call_screen_open() {
        org.robolectric.Shadows.shadowOf(accessibility).setEnabled(true)

        val timing = holdTiming(accessibility)

        assertTrue(timing.keepOpen)
    }

    @get:org.junit.Rule
    val compose = androidx.compose.ui.test.junit4.createEmptyComposeRule()

    @Test
    fun the_call_screen_names_what_the_setup_still_needs_to_pass_calls_on() {
        androidx.test.core.app.ActivityScenario.launch(LockScreenCallActivity::class.java).use {
            compose.onNode(androidx.compose.ui.test.hasText("A permission is missing", substring = true)).assertExists()
        }
    }

    @Test
    fun the_main_screens_turn_with_the_phone() {
        val main = app.packageManager.getActivityInfo(ComponentName(app, fairylight.sunken.dev.MainActivity::class.java), 0)

        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, main.screenOrientation)
    }
}
