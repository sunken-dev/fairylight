package fairylight.sunken.dev.team

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.os.Looper
import java.time.Duration
import org.junit.Before
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.util.DataSource
import org.robolectric.shadows.ShadowMediaPlayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun playing_is_reported_until_stopped() {
        val preview = AlarmPreview(ApplicationProvider.getApplicationContext())
        assertFalse(preview.playing.value)
        preview.play()
        assertTrue(preview.playing.value)
        assertEquals(0f, preview.progress(), 0f)
        preview.stop()
        assertFalse(preview.playing.value)
    }

    private val players = mutableListOf<ShadowMediaPlayer>()

    @Before
    fun collectPlayers() {
        ShadowMediaPlayer.setCreateListener { _, shadow -> players += shadow }
    }

    @Test
    fun the_preview_ends_by_itself_when_the_sound_has_played() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val audio = context.getSystemService(AudioManager::class.java)
        audio.setStreamVolume(AudioManager.STREAM_ALARM, 0, 0)
        val preview = AlarmPreview(context)
        preview.play()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(preview.playing.value)
        players.single().invokeCompletionListener()
        assertFalse(preview.playing.value)
        assertEquals(0, audio.getStreamVolume(AudioManager.STREAM_ALARM))
    }

    @Test
    fun playing_twice_and_stopping_never_crashes() {
        val preview = AlarmPreview(ApplicationProvider.getApplicationContext())
        preview.play()
        preview.play()
        preview.stop()
    }

    @Test
    fun reading_the_progress_only_reads() {
        val preview = AlarmPreview(ApplicationProvider.getApplicationContext())
        preview.play()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1000))
        val halfway = preview.progress()
        val again = preview.progress()
        assertEquals(0.5f, halfway, 0.05f)
        assertEquals(halfway, again, 0.05f)
        assertTrue(preview.playing.value)
        preview.stop()
    }

    @Test
    fun a_sound_that_cannot_play_ends_the_preview() {
        val preview = AlarmPreview(ApplicationProvider.getApplicationContext())
        preview.play()
        players.single().invokeErrorListener(android.media.MediaPlayer.MEDIA_ERROR_UNKNOWN, 0)
        assertFalse(preview.playing.value)
    }

    @Test
    fun an_alert_ringing_during_the_preview_keeps_its_volume_and_the_users_silent_volume_comes_back() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        shadowOf(context as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val audio = context.getSystemService(AudioManager::class.java)
        audio.setStreamVolume(AudioManager.STREAM_ALARM, 0, 0)
        val preview = AlarmPreview(context)
        val ringer = AlertRinger(context, prefs = { AlertPrefs(sound = AlertSound.FULL_VOLUME) }, beforeRinging = preview::stop)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)

        preview.play()
        ringer.update(fairylight.core.MessageId(1), place = "Bar")
        val whileRinging = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        preview.stop()
        val afterPreviewEnded = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        ringer.update(null, place = null)

        assertFalse("ringing stops the preview", preview.playing.value)
        assertEquals(max, whileRinging)
        assertEquals("the preview ending leaves the ringing alert's volume alone", max, afterPreviewEnded)
        assertEquals(0, audio.getStreamVolume(AudioManager.STREAM_ALARM))
    }

    @Test
    fun the_preview_leaves_an_alarm_volume_changed_while_it_played_alone() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val audio = context.getSystemService(AudioManager::class.java)
        audio.setStreamVolume(AudioManager.STREAM_ALARM, 0, 0)
        val preview = AlarmPreview(context)
        preview.play()
        audio.setStreamVolume(AudioManager.STREAM_ALARM, 5, 0)
        preview.stop()
        assertEquals(5, audio.getStreamVolume(AudioManager.STREAM_ALARM))
    }
}
