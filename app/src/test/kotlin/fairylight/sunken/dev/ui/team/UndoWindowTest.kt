package fairylight.sunken.dev.ui.team

import android.view.accessibility.AccessibilityManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class UndoWindowTest {
    private val accessibility = ApplicationProvider.getApplicationContext<android.content.Context>().getSystemService(AccessibilityManager::class.java)

    @Test
    fun the_undo_offer_lasts_five_seconds_by_default() {
        assertEquals(TeamViewModel.UNDO_MILLIS, undoWindowMillis(accessibility))
    }

    @Test
    fun the_undo_offer_lasts_as_long_as_the_phones_time_to_take_action() {
        shadowOf(accessibility).setInteractiveUiTimeout(30_000)

        assertEquals(30_000L, undoWindowMillis(accessibility))
    }
}
