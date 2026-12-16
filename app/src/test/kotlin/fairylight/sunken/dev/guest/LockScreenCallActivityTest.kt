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
    fun it_stays_out_of_recents_and_history_and_keeps_portrait() {
        assertTrue(info.flags and ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS != 0)
        assertTrue(info.flags and ActivityInfo.FLAG_NO_HISTORY != 0)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, info.screenOrientation)
        assertEquals(false, info.exported)
    }
}
