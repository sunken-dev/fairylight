package fairylight.sunken.dev.team

import android.media.AudioAttributes
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AlarmPreviewTest {
    @Test
    fun the_preview_plays_on_the_alarm_volume_like_a_real_alert() {
        assertEquals("silent or vibrate mode must not mute it", AudioAttributes.USAGE_ALARM, AlarmPreview.ATTRIBUTES.usage)
    }

    @Test
    fun playing_twice_and_stopping_never_crashes() {
        val preview = AlarmPreview(ApplicationProvider.getApplicationContext())
        preview.play()
        preview.play()
        preview.stop()
    }
}
