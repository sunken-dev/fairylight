package fairylight.sunken.dev.team

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.media.AudioAttributes
import android.media.AudioManager
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.MessageId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class AlertRingerTest {
    private val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val manager = app.getSystemService(NotificationManager::class.java)
    private val ringer = AlertRinger(app)

    @Before
    fun grant() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    @Test
    fun rings_insistently_on_an_alarm_channel() {
        ringer.update(MessageId(1), place = "Bar")
        val posted = shadowOf(manager).allNotifications.single()
        assertTrue("repeats until stopped", posted.flags and Notification.FLAG_INSISTENT != 0)
        assertEquals(Notification.CATEGORY_ALARM, posted.category)
        val channel = manager.getNotificationChannel(posted.channelId)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.importance)
        assertEquals(AudioAttributes.USAGE_ALARM, channel.audioAttributes.usage)
        assertEquals("by default the app's own alarm sound", AlertRinger.appSound(app), channel.sound)
        assertTrue(channel.shouldVibrate())
        assertTrue(shadowOf(posted).contentText.toString().contains("Bar"))
    }

    @Test
    fun the_ringing_notification_offers_mute_for_the_alert_it_rings_for() {
        val asked = mutableListOf<MessageId>()
        val intent = android.app.PendingIntent.getBroadcast(app, 0, android.content.Intent("mute"), android.app.PendingIntent.FLAG_IMMUTABLE)
        AlertRinger(app, muteIntent = { asked += it; intent }).update(MessageId(7), place = "Bar")
        val action = shadowOf(manager).allNotifications.single().actions.single()
        assertEquals("Mute 1 min", action.title.toString())
        assertEquals(intent, action.actionIntent)
        assertEquals(listOf(MessageId(7)), asked)
    }

    @Test
    fun a_muted_alert_rings_with_sound_again_after_another_alert_rang_meanwhile() {
        val muted = MessageId(2)
        val other = MessageId(1)
        ringer.update(muted, place = "Bar")
        val first = shadowOf(manager).allNotifications.single()
        ringer.update(muted, place = "Bar", quiet = setOf(muted))
        val mutingDidNotAlert = shadowOf(manager).allNotifications.single() === first
        ringer.update(other, place = "Garden", quiet = setOf(muted))
        ringer.update(other, place = "Garden")

        ringer.update(muted, place = "Bar")

        assertTrue("the alert still shown while Mute is tapped is not posted again", mutingDidNotAlert)
        assertEquals(0, shadowOf(manager).allNotifications.single().flags and Notification.FLAG_ONLY_ALERT_ONCE)
    }

    @Test
    fun an_alert_shown_again_without_having_been_quiet_does_not_ring_twice() {
        ringer.update(MessageId(2), place = "Bar")
        ringer.update(MessageId(1), place = "Garden")
        ringer.update(MessageId(2), place = "Bar")
        assertTrue(shadowOf(manager).allNotifications.single().flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
    }

    @Test
    fun without_a_mute_intent_the_ringing_notification_has_no_action() {
        ringer.update(MessageId(1), place = "Bar")
        assertNull(shadowOf(manager).allNotifications.single().actions)
    }

    @Test
    fun vibrate_only_rings_on_a_channel_without_sound() {
        AlertRinger(app, prefs = { AlertPrefs(sound = AlertSound.VIBRATE_ONLY) }).update(MessageId(1), place = "Bar")
        val channel = manager.getNotificationChannel(shadowOf(manager).allNotifications.single().channelId)
        assertNull(channel.sound)
        assertTrue(channel.shouldVibrate())
    }

    @Test
    fun a_silenced_phone_only_vibrates_unless_alerts_may_ring_in_silent_mode() {
        app.getSystemService(AudioManager::class.java).ringerMode = AudioManager.RINGER_MODE_SILENT
        AlertRinger(app, prefs = { AlertPrefs(ringWhenSilent = false) }).update(MessageId(1), place = null)
        assertNull(manager.getNotificationChannel(shadowOf(manager).allNotifications.single().channelId).sound)
        manager.cancelAll()
        AlertRinger(app, prefs = { AlertPrefs(ringWhenSilent = true) }).update(MessageId(2), place = null)
        assertNotNull(manager.getNotificationChannel(shadowOf(manager).allNotifications.single().channelId).sound)
    }

    @Test
    fun full_volume_raises_the_alarm_volume_while_ringing_and_restores_it() {
        val audio = app.getSystemService(AudioManager::class.java)
        audio.setStreamVolume(AudioManager.STREAM_ALARM, 2, 0)
        val loud = AlertRinger(app, prefs = { AlertPrefs(sound = AlertSound.FULL_VOLUME) })
        loud.update(MessageId(1), place = null)
        assertEquals(audio.getStreamMaxVolume(AudioManager.STREAM_ALARM), audio.getStreamVolume(AudioManager.STREAM_ALARM))
        loud.update(null, place = null)
        assertEquals(2, audio.getStreamVolume(AudioManager.STREAM_ALARM))
    }

    @Test
    fun alarm_volume_at_zero_is_raised_to_the_lowest_step_while_ringing_and_restored() {
        val audio = app.getSystemService(AudioManager::class.java)
        audio.setStreamVolume(AudioManager.STREAM_ALARM, 0, 0)
        val ringer = AlertRinger(app, prefs = { AlertPrefs(sound = AlertSound.ALARM_VOLUME) })
        ringer.update(MessageId(1), place = null)
        assertEquals("Android plays no notification sound at volume 0", 1, audio.getStreamVolume(AudioManager.STREAM_ALARM))
        ringer.update(MessageId(2), place = null)
        assertEquals("a second alert keeps it audible", 1, audio.getStreamVolume(AudioManager.STREAM_ALARM))
        ringer.update(null, place = null)
        assertEquals(0, audio.getStreamVolume(AudioManager.STREAM_ALARM))
    }

    @Test
    fun vibrate_only_leaves_an_alarm_volume_of_zero_alone() {
        val audio = app.getSystemService(AudioManager::class.java)
        audio.setStreamVolume(AudioManager.STREAM_ALARM, 0, 0)
        AlertRinger(app, prefs = { AlertPrefs(sound = AlertSound.VIBRATE_ONLY) }).update(MessageId(1), place = null)
        assertEquals(0, audio.getStreamVolume(AudioManager.STREAM_ALARM))
    }

    @Test
    fun a_chosen_sound_rings_on_its_own_channel_and_the_old_one_goes() {
        val first = android.net.Uri.parse("content://media/internal/audio/media/11")
        val second = android.net.Uri.parse("content://media/internal/audio/media/12")
        var uri = first.toString()
        val ringer = AlertRinger(app, prefs = { AlertPrefs(soundUri = uri) })
        ringer.update(MessageId(1), place = null)
        val firstChannel = shadowOf(manager).allNotifications.single().channelId
        assertEquals(first, manager.getNotificationChannel(firstChannel).sound)
        ringer.update(null, place = null)
        uri = second.toString()
        ringer.update(MessageId(2), place = null)
        val secondChannel = shadowOf(manager).allNotifications.single().channelId
        assertEquals(second, manager.getNotificationChannel(secondChannel).sound)
        assertNull("the channel of the earlier sound is removed", manager.getNotificationChannel(firstChannel))
    }

    @Test
    fun the_phones_alarm_sound_can_be_chosen_instead() {
        AlertRinger(app, prefs = { AlertPrefs(soundUri = AlertPrefs.PHONE_ALARM) }).update(MessageId(1), place = null)
        val channel = manager.getNotificationChannel(shadowOf(manager).allNotifications.single().channelId)
        assertEquals(android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM), channel.sound)
    }

    @Test
    fun alerts_without_zone_ring_too() {
        ringer.update(MessageId(1), place = null)
        assertEquals(1, shadowOf(manager).allNotifications.size)
    }

    @Test
    fun an_escalation_rings_the_same_call_again_once_at_full_volume() {
        val audio = app.getSystemService(AudioManager::class.java)
        audio.setStreamVolume(AudioManager.STREAM_ALARM, 2, 0)
        val prefs = AlertPrefs(sound = AlertSound.ALARM_VOLUME)
        val ringer = AlertRinger(app, prefs = { prefs }, escalatedPrefs = { prefs.escalatedWithin(null) })
        ringer.update(MessageId(1), place = null)
        assertEquals(2, audio.getStreamVolume(AudioManager.STREAM_ALARM))
        manager.cancelAll()
        ringer.update(MessageId(1), place = null)
        assertTrue("the same call is not posted twice", shadowOf(manager).allNotifications.isEmpty())
        ringer.update(MessageId(1), place = null, escalated = true)
        assertEquals(1, shadowOf(manager).allNotifications.size)
        assertEquals(audio.getStreamMaxVolume(AudioManager.STREAM_ALARM), audio.getStreamVolume(AudioManager.STREAM_ALARM))
        manager.cancelAll()
        ringer.update(MessageId(1), place = null, escalated = true)
        assertTrue("an escalation rings once", shadowOf(manager).allNotifications.isEmpty())
        ringer.update(null, place = null)
        assertEquals(2, audio.getStreamVolume(AudioManager.STREAM_ALARM))
    }

    @Test
    fun a_call_shown_again_after_another_one_is_updated_without_ringing_twice() {
        ringer.update(MessageId(1), place = "Bar")
        ringer.update(MessageId(2), place = "Garden")
        manager.cancelAll()
        ringer.update(MessageId(1), place = "Bar")
        val posted = shadowOf(manager).allNotifications.single()
        assertTrue(posted.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
        assertTrue(shadowOf(posted).contentText.toString().contains("Bar"))
    }

    @Test
    fun an_escalation_rings_with_sound_even_on_a_silenced_phone_set_to_vibrate() {
        val audio = app.getSystemService(AudioManager::class.java)
        audio.ringerMode = AudioManager.RINGER_MODE_SILENT
        audio.setStreamVolume(AudioManager.STREAM_ALARM, 2, 0)
        val quiet = AlertPrefs(ringWhenSilent = false, sound = AlertSound.VIBRATE_ONLY)
        AlertRinger(app, prefs = { quiet }, escalatedPrefs = { quiet.escalatedWithin(null) }).update(MessageId(1), place = null, escalated = true)
        assertNotNull(manager.getNotificationChannel(shadowOf(manager).allNotifications.single().channelId).sound)
        assertEquals(audio.getStreamMaxVolume(AudioManager.STREAM_ALARM), audio.getStreamVolume(AudioManager.STREAM_ALARM))
    }

    @Test
    fun an_escalation_under_silent_alarms_only_vibrates() {
        val audio = app.getSystemService(AudioManager::class.java)
        audio.setStreamVolume(AudioManager.STREAM_ALARM, 2, 0)
        val event = fairylight.core.event.EventInfo(fairylight.core.EventId(1), "Party", 0, 3_600_000, 1, listOf("Bar"), silentAlarms = true)
        AlertRinger(app, prefs = { AlertPrefs().within(event) }, escalatedPrefs = { AlertPrefs().escalatedWithin(event) }).update(MessageId(1), place = null, escalated = true)
        assertNull(manager.getNotificationChannel(shadowOf(manager).allNotifications.single().channelId).sound)
        assertEquals(2, audio.getStreamVolume(AudioManager.STREAM_ALARM))
    }

    @Test
    fun a_second_alert_rings_again() {
        ringer.update(MessageId(1), place = null)
        manager.cancelAll()
        ringer.update(MessageId(2), place = null)
        assertEquals(1, shadowOf(manager).allNotifications.size)
    }

    @Test
    fun a_ringing_notification_left_from_before_a_restart_is_removed() {
        AlertRinger(app).update(MessageId(1), place = "Bar")

        AlertRinger(app)

        assertTrue(shadowOf(manager).allNotifications.isEmpty())
    }

    @Test
    fun stops_when_nobody_needs_to_ring_and_stays_off_once_stopped() {
        ringer.update(MessageId(1), place = "Bar")
        ringer.update(null, place = null)
        assertTrue(shadowOf(manager).allNotifications.isEmpty())
        ringer.stop()
        ringer.update(MessageId(3), place = "Bar")
        assertTrue(shadowOf(manager).allNotifications.isEmpty())
    }
}
