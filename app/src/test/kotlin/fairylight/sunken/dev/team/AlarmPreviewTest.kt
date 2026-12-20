package fairylight.sunken.dev.team

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Before
import org.robolectric.shadows.util.DataSource
import org.robolectric.shadows.ShadowMediaPlayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AlarmPreviewTest {
    @Before
    fun theSoundCanBeLoaded() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        ShadowMediaPlayer.addMediaInfo(
            DataSource.toDataSource(context, AlertRinger.appSound(context)),
            ShadowMediaPlayer.MediaInfo(2000, 0),
        )
    }

    @Test
    fun the_preview_plays_on_the_alarm_volume_like_a_real_alert() {
        assertEquals("silent or vibrate mode must not mute it", AudioAttributes.USAGE_ALARM, AlarmPreview.ATTRIBUTES.usage)
    }

    @Test
    fun a_silent_alarm_volume_is_raised_while_the_preview_plays_and_restored_after() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val audio = context.getSystemService(AudioManager::class.java)
        audio.setStreamVolume(AudioManager.STREAM_ALARM, 0, 0)
        val preview = AlarmPreview(context)
        preview.play()
        assertTrue(audio.getStreamVolume(AudioManager.STREAM_ALARM) >= 1)
        preview.stop()
        assertEquals(0, audio.getStreamVolume(AudioManager.STREAM_ALARM))
    }

    @Test
    fun an_audible_alarm_volume_is_left_alone() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val audio = context.getSystemService(AudioManager::class.java)
        audio.setStreamVolume(AudioManager.STREAM_ALARM, 3, 0)
        val preview = AlarmPreview(context)
        preview.play()
        assertEquals(3, audio.getStreamVolume(AudioManager.STREAM_ALARM))
        preview.stop()
        assertEquals(3, audio.getStreamVolume(AudioManager.STREAM_ALARM))
    }

    @Test
    fun playing_twice_and_stopping_never_crashes() {
        val preview = AlarmPreview(ApplicationProvider.getApplicationContext())
        preview.play()
        preview.play()
        preview.stop()
    }
}
