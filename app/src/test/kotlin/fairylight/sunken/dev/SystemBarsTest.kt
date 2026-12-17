package fairylight.sunken.dev

import android.app.Activity
import androidx.core.view.WindowCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.sunken.dev.guest.LockScreenCallActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The app is dark only: system bar icons stay light even when the phone is in light mode. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "notnight")
class SystemBarsTest {
    private fun <A : Activity> assertLightIcons(activity: Class<A>) {
        ActivityScenario.launch(activity).use { scenario ->
            scenario.onActivity {
                val bars = WindowCompat.getInsetsController(it.window, it.window.decorView)
                assertFalse("status bar icons", bars.isAppearanceLightStatusBars)
                assertFalse("navigation bar icons", bars.isAppearanceLightNavigationBars)
            }
        }
    }

    @Test
    fun the_main_screens_keep_light_bar_icons_in_light_mode() = assertLightIcons(MainActivity::class.java)

    @Test
    fun the_lock_screen_call_draws_behind_the_bars_with_light_icons_in_light_mode() {
        // Only created: once shown, the glowing firefly never lets the test looper rest.
        val activity = org.robolectric.Robolectric.buildActivity(LockScreenCallActivity::class.java).create().get()

        val bars = WindowCompat.getInsetsController(activity.window, activity.window.decorView)

        assertFalse("status bar icons", bars.isAppearanceLightStatusBars)
        assertFalse("navigation bar icons", bars.isAppearanceLightNavigationBars)
        assertEquals(
            "drawn behind the system bars",
            android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS,
            activity.window.attributes.layoutInDisplayCutoutMode,
        )
    }
}
