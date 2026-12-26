package fairylight.sunken.dev.team

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Looper
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.util.DataSource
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

    private val phoneAlarm = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
    private val chosen = Uri.parse("content://media/internal/audio/media/11")
    private val players = mutableListOf<ShadowMediaPlayer>()
    private val media = mutableListOf<MediaPlayer>()

    @Before
    fun grant() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    @Before
    fun soundsCanBeLoaded() {
        ShadowMediaPlayer.setCreateListener { player, shadow ->
            media += player
            players += shadow
        }
        for (uri in listOf(AlertRinger.appSound(app), phoneAlarm, chosen)) {
            ShadowMediaPlayer.addMediaInfo(DataSource.toDataSource(app, uri), ShadowMediaPlayer.MediaInfo(2000, 0))
        }
    }

    /** The alert sound playing now, or null. */
    private fun sound(): ShadowMediaPlayer? = players.lastOrNull()?.takeIf { it.state != ShadowMediaPlayer.State.END }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Test
    fun rings_insistently_with_a_notification_that_only_vibrates() {
        ringer.update(MessageId(1), place = "Bar")
        val posted = shadowOf(manager).allNotifications.single()
        assertTrue("repeats until stopped", posted.flags and Notification.FLAG_INSISTENT != 0)
        assertEquals(Notification.CATEGORY_ALARM, posted.category)
        val channel = manager.getNotificationChannel(posted.channelId)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.importance)
        assertNull("the app plays the sound itself, so it never plays twice", channel.sound)
        assertTrue(channel.shouldVibrate())
        assertTrue(shadowOf(posted).contentText.toString().contains("Bar"))
    }

    @Test
    fun plays_the_apps_own_sound_as_an_alarm_in_a_loop() {
        ringer.update(MessageId(1), place = "Bar")
        idle()
        val sound = sound()!!
        assertEquals(AlertRinger.appSound(app), sound.sourceUri)
        assertEquals(AudioAttributes.USAGE_ALARM, sound.audioAttributes.usage)
        assertTrue(media.last().isLooping)
        assertEquals(ShadowMediaPlayer.State.STARTED, sound.state)
        assertEquals(AudioAttributes.USAGE_ALARM, shadowOf(app.getSystemService(AudioManager::class.java)).lastAudioFocusRequest.audioFocusRequest.audioAttributes.usage)
    }

    @Test
    fun the_sound_stops_on_every_way_ringing_ends() {
        val audio = shadowOf(app.getSystemService(AudioManager::class.java))
        ringer.update(MessageId(1), place = "Bar")
        ringer.update(null, place = null)
        assertNull("nobody needs to ring", sound())
        assertNotNull(audio.lastAbandonedAudioFocusRequest)

        ringer.update(MessageId(2), place = "Bar")
        ringer.stop()
        assertNull("the service ends", sound())
    }

    @Test
    fun a_new_alert_starts_the_sound_again_and_one_shown_again_keeps_it_going() {
        ringer.update(MessageId(1), place = "Bar")
        val first = sound()
        ringer.update(MessageId(2), place = "Garden")
        val second = sound()
        ringer.update(MessageId(1), place = "Bar")

        assertTrue(first !== second)
        assertTrue(second === sound())
    }

    @Test
    fun a_sound_that_cannot_be_opened_falls_back_to_the_apps_own_sound() {
        val missing = Uri.parse("content://media/internal/audio/media/99")
        ShadowMediaPlayer.addException(DataSource.toDataSource(app, missing), java.io.IOException("gone"))
        AlertRinger(app, prefs = { AlertPrefs(soundUri = missing.toString()) }).update(MessageId(1), place = null)
        assertEquals(AlertRinger.appSound(app), sound()!!.sourceUri)
    }

    @Test
    fun a_sound_that_fails_while_playing_falls_back_to_the_apps_own_sound_and_then_to_the_notification() {
        AlertRinger(app, prefs = { AlertPrefs(soundUri = chosen.toString()) }).update(MessageId(1), place = "Bar")
        players.single().invokeErrorListener(MediaPlayer.MEDIA_ERROR_UNKNOWN, 0)
        assertEquals(AlertRinger.appSound(app), sound()!!.sourceUri)
        sound()!!.invokeErrorListener(MediaPlayer.MEDIA_ERROR_UNKNOWN, 0)

        assertNull("the app plays nothing, so the sound is never heard twice", sound())
        val posted = shadowOf(manager).allNotifications.single()
        assertEquals("Android plays the chosen sound instead", chosen, manager.getNotificationChannel(posted.channelId).sound)
        assertEquals("it rings, not only updates", 0, posted.flags and Notification.FLAG_ONLY_ALERT_ONCE)
        assertTrue(posted.flags and Notification.FLAG_INSISTENT != 0)
        assertTrue(shadowOf(posted).contentText.toString().contains("Bar"))
    }

    @Test
    fun the_notification_carries_the_sound_when_the_app_sound_fails_and_cannot_start_again() {
        val ringer = AlertRinger(app, prefs = { AlertPrefs(soundUri = chosen.toString()) })
        ringer.update(MessageId(1), place = null)
        refuseAudioFocus()
        players.single().invokeErrorListener(MediaPlayer.MEDIA_ERROR_UNKNOWN, 0)
        assertNull(sound())
        assertEquals(chosen, manager.getNotificationChannel(shadowOf(manager).allNotifications.single().channelId).sound)
    }

    @Test
    fun a_sound_failing_after_ringing_stopped_posts_nothing() {
        ringer.update(MessageId(1), place = null)
        val failing = players.single()
        ringer.update(null, place = null)
        failing.invokeErrorListener(MediaPlayer.MEDIA_ERROR_UNKNOWN, 0)
        assertTrue(shadowOf(manager).allNotifications.isEmpty())
    }

    @Test
    fun the_old_vibrate_only_channel_is_removed() {
        manager.createNotificationChannel(android.app.NotificationChannel("alerts_vibrate", "old", NotificationManager.IMPORTANCE_HIGH))
        AlertRinger(app).update(MessageId(1), place = null)
        assertEquals(listOf(shadowOf(manager).allNotifications.single().channelId), manager.notificationChannels.map { it.id })
    }

    @Test
    fun sound_channels_left_from_an_earlier_version_get_the_current_name_and_keep_their_sound() {
        manager.createNotificationChannel(
            android.app.NotificationChannel("alerts", "Rufe fürs Team", NotificationManager.IMPORTANCE_HIGH).apply { setSound(phoneAlarm, AlertRinger.ALARM) },
        )
        AlertRinger(app)
        val channel = manager.getNotificationChannel("alerts")
        assertEquals("Alerts for the team (backup sound)", channel.name)
        assertEquals(phoneAlarm, channel.sound)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.importance)
    }

    private fun refuseAudioFocus() =
        shadowOf(app.getSystemService(AudioManager::class.java)).setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)

    @Test
    fun when_android_refuses_audio_focus_the_notification_rings_with_the_sound_instead() {
        refuseAudioFocus()
        ringer.update(MessageId(1), place = "Bar")
        val posted = shadowOf(manager).allNotifications.single()
        val channel = manager.getNotificationChannel(posted.channelId)
        assertNull("the app plays nothing, so the sound is never heard twice", sound())
        assertEquals(AlertRinger.appSound(app), channel.sound)
        assertEquals(AudioAttributes.USAGE_ALARM, channel.audioAttributes.usage)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.importance)
        assertTrue(channel.shouldVibrate())
        assertTrue("repeats until stopped", posted.flags and Notification.FLAG_INSISTENT != 0)
    }

    @Test
    fun the_notification_carries_the_chosen_sound_when_the_app_may_not_play_it() {
        refuseAudioFocus()
        var uri = AlertPrefs.PHONE_ALARM
        val ringer = AlertRinger(app, prefs = { AlertPrefs(soundUri = uri) })
        ringer.update(MessageId(1), place = null)
        val phoneChannel = shadowOf(manager).allNotifications.single().channelId
        assertEquals(phoneAlarm, manager.getNotificationChannel(phoneChannel).sound)
        ringer.update(null, place = null)

        refuseAudioFocus()
        uri = chosen.toString()
        ringer.update(MessageId(2), place = null)

        assertEquals(chosen, manager.getNotificationChannel(shadowOf(manager).allNotifications.single().channelId).sound)
        assertNull("the channel of the earlier sound is removed", manager.getNotificationChannel(phoneChannel))
    }

    @Test
    fun the_notification_rings_with_the_sound_when_no_sound_can_start_in_the_app() {
        ShadowMediaPlayer.addException(DataSource.toDataSource(app, AlertRinger.appSound(app)), java.io.IOException("unreadable"))
        ringer.update(MessageId(1), place = null)
        assertNull(sound())
        assertEquals(AlertRinger.appSound(app), manager.getNotificationChannel(shadowOf(manager).allNotifications.single().channelId).sound)
        assertNotNull("the focus asked for is given back", shadowOf(app.getSystemService(AudioManager::class.java)).lastAbandonedAudioFocusRequest)
    }

    @Test
    fun it_tells_when_it_got_audio_focus_but_no_sound_could_start() {
        ShadowMediaPlayer.addException(DataSource.toDataSource(app, AlertRinger.appSound(app)), java.io.IOException("unreadable"))
        var state = RingingState()
        AlertRinger(app, onState = { state = it }).update(MessageId(1), place = null)
        assertEquals(RingingState(RingingHow.NOTIFICATION_SOUND, audioFocus = AudioFocus.GRANTED_NOTHING_PLAYED), state)
    }

    @Test
    fun it_tells_when_it_got_audio_focus_but_every_sound_failed_while_playing() {
        var state = RingingState()
        AlertRinger(app, prefs = { AlertPrefs(soundUri = chosen.toString()) }, onState = { state = it }).update(MessageId(1), place = null)
        players.single().invokeErrorListener(MediaPlayer.MEDIA_ERROR_UNKNOWN, 0)
        assertEquals(AudioFocus.GRANTED, state.audioFocus)
        sound()!!.invokeErrorListener(MediaPlayer.MEDIA_ERROR_UNKNOWN, 0)
        assertEquals(RingingState(RingingHow.NOTIFICATION_SOUND, audioFocus = AudioFocus.GRANTED_NOTHING_PLAYED), state)
    }

    @Test
    fun with_audio_focus_the_app_plays_and_the_notification_only_vibrates() {
        ringer.update(MessageId(1), place = null)
        assertNotNull(sound())
        assertNull(manager.getNotificationChannel(shadowOf(manager).allNotifications.single().channelId).sound)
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
    fun a_muted_alert_stays_in_the_notifications_quietly_with_its_place_and_when_it_rings_again() {
        val audio = app.getSystemService(AudioManager::class.java)
        audio.setStreamVolume(AudioManager.STREAM_ALARM, 2, 0)
        val ringer = AlertRinger(app, prefs = { AlertPrefs(sound = AlertSound.FULL_VOLUME) })
        ringer.update(MessageId(1), place = "Bar")
        val ringsAgainAt = 1_700_000_000_000L

        ringer.showMuted(MessageId(1), place = "Bar", teammate = null, ringsAgainAt = ringsAgainAt)

        val posted = shadowOf(manager).allNotifications.single()
        val text = shadowOf(posted).contentText.toString()
        assertTrue(text, text.contains("Bar") && text.contains("Muted here"))
        assertTrue(text, text.contains(android.text.format.DateFormat.getTimeFormat(app).format(java.util.Date(ringsAgainAt))))
        assertEquals("no repeating vibration", 0, posted.flags and Notification.FLAG_INSISTENT)
        assertEquals("silent: no sound or vibration", Notification.GROUP_ALERT_SUMMARY, posted.groupAlertBehavior)
        assertNotNull(posted.group)
        assertNull("the app's sound stops", sound())
        assertEquals("the volume goes back", 2, audio.getStreamVolume(AudioManager.STREAM_ALARM))
        assertNull(posted.actions)
    }

    @Test
    fun a_muted_alert_rings_with_sound_again_when_its_minute_is_over() {
        ringer.update(MessageId(1), place = "Bar")
        ringer.showMuted(MessageId(1), place = "Bar", teammate = null, ringsAgainAt = 0)

        ringer.update(MessageId(1), place = "Bar")

        val posted = shadowOf(manager).allNotifications.single()
        assertTrue(posted.flags and Notification.FLAG_INSISTENT != 0)
        assertEquals(0, posted.flags and Notification.FLAG_ONLY_ALERT_ONCE)
        assertNotNull(sound())
    }

    @Test
    fun a_muted_alert_shown_again_is_not_posted_again() {
        ringer.showMuted(MessageId(1), place = "Bar", teammate = null, ringsAgainAt = 60_000)
        val first = shadowOf(manager).allNotifications.single()
        ringer.showMuted(MessageId(1), place = "Bar", teammate = null, ringsAgainAt = 60_001)
        assertTrue(shadowOf(manager).allNotifications.single() === first)
    }

    @Test
    fun the_quiet_notification_of_a_muted_alert_goes_when_nothing_is_left_to_show() {
        ringer.showMuted(MessageId(1), place = null, teammate = "Kim", ringsAgainAt = 0)
        assertTrue(shadowOf(shadowOf(manager).allNotifications.single()).contentTitle.toString().contains("Kim"))

        ringer.update(null, place = null)

        assertTrue(shadowOf(manager).allNotifications.isEmpty())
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
    fun it_tells_how_it_rings_and_whether_it_got_audio_focus() {
        val states = mutableListOf<RingingState>()
        val ringer = AlertRinger(app, onState = { states += it })

        ringer.update(MessageId(1), place = "Bar")
        assertEquals(RingingState(RingingHow.APP_SOUND, audioFocus = AudioFocus.GRANTED), states.last())

        ringer.showMuted(MessageId(1), place = "Bar", teammate = null, ringsAgainAt = 0L)
        assertEquals(RingingHow.MUTED, states.last().how)

        refuseAudioFocus()
        ringer.update(MessageId(2), place = "Bar")
        assertEquals(RingingState(RingingHow.NOTIFICATION_SOUND, audioFocus = AudioFocus.REFUSED), states.last())

        ringer.update(null, place = null)
        assertEquals(RingingHow.QUIET, states.last().how)
        assertEquals("only changes are told", states.distinct(), states)
    }

    @Test
    fun it_tells_when_android_does_not_let_it_ring() {
        val states = mutableListOf<RingingState>()
        val ringer = AlertRinger(app, onState = { states += it })
        ringer.update(MessageId(1), place = "Bar")
        assertEquals(RingingHow.APP_SOUND, states.last().how)

        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        ringer.update(MessageId(2), place = "Bar")
        assertEquals(RingingHow.NOT_ALLOWED, states.last().how)

        ringer.showMuted(MessageId(2), place = "Bar", teammate = null, ringsAgainAt = 0L)
        assertEquals(RingingHow.NOT_ALLOWED, states.last().how)
    }

    @Test
    fun it_tells_when_it_only_vibrates() {
        var state = RingingState()
        AlertRinger(app, prefs = { AlertPrefs(sound = AlertSound.VIBRATE_ONLY) }, onState = { state = it }).update(MessageId(1), place = "Bar")
        assertEquals(RingingState(RingingHow.VIBRATION, audioFocus = null), state)
    }

    @Test
    fun the_ringing_channels_are_listed_with_their_importance() {
        assertEquals(emptyMap<String, Int>(), AlertRinger.channelImportances(manager))
        ringer.update(MessageId(1), place = "Bar")
        ringer.update(null, place = null)
        refuseAudioFocus()
        ringer.update(MessageId(2), place = "Bar")

        assertEquals(
            mapOf("alert_ringing" to NotificationManager.IMPORTANCE_HIGH, "alerts_app_sound" to NotificationManager.IMPORTANCE_HIGH),
            AlertRinger.channelImportances(manager),
        )
    }

    @Test
    fun vibrate_only_plays_no_sound() {
        AlertRinger(app, prefs = { AlertPrefs(sound = AlertSound.VIBRATE_ONLY) }).update(MessageId(1), place = "Bar")
        assertEquals(1, shadowOf(manager).allNotifications.size)
        assertNull(sound())
    }

    @Test
    fun a_silenced_phone_only_vibrates_unless_alerts_may_ring_in_silent_mode() {
        app.getSystemService(AudioManager::class.java).ringerMode = AudioManager.RINGER_MODE_SILENT
        AlertRinger(app, prefs = { AlertPrefs(ringWhenSilent = false) }).update(MessageId(1), place = null)
        assertNull(sound())
        AlertRinger(app, prefs = { AlertPrefs(ringWhenSilent = true) }).update(MessageId(2), place = null)
        assertNotNull(sound())
    }

    @Test
    fun switching_to_vibrate_only_while_ringing_stops_the_sound() {
        var prefs = AlertPrefs()
        val ringer = AlertRinger(app, prefs = { prefs })
        ringer.update(MessageId(1), place = null)
        prefs = AlertPrefs(sound = AlertSound.VIBRATE_ONLY)
        ringer.update(MessageId(2), place = null)
        assertNull(sound())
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
    fun a_chosen_sound_plays_instead() {
        AlertRinger(app, prefs = { AlertPrefs(soundUri = chosen.toString()) }).update(MessageId(1), place = null)
        assertEquals(chosen, sound()!!.sourceUri)
    }

    @Test
    fun the_phones_alarm_sound_can_be_chosen_instead() {
        AlertRinger(app, prefs = { AlertPrefs(soundUri = AlertPrefs.PHONE_ALARM) }).update(MessageId(1), place = null)
        assertEquals(phoneAlarm, sound()!!.sourceUri)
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
        assertNotNull(sound())
        assertEquals(audio.getStreamMaxVolume(AudioManager.STREAM_ALARM), audio.getStreamVolume(AudioManager.STREAM_ALARM))
    }

    @Test
    fun an_escalation_under_silent_alarms_only_vibrates() {
        val audio = app.getSystemService(AudioManager::class.java)
        audio.setStreamVolume(AudioManager.STREAM_ALARM, 2, 0)
        val event = fairylight.core.event.EventInfo(fairylight.core.EventId(1), "Party", 0, 3_600_000, 1, listOf("Bar"), silentAlarms = true)
        AlertRinger(app, prefs = { AlertPrefs().within(event) }, escalatedPrefs = { AlertPrefs().escalatedWithin(event) }).update(MessageId(1), place = null, escalated = true)
        assertEquals(1, shadowOf(manager).allNotifications.size)
        assertNull(sound())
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

    private val vibrator = shadowOf(app.getSystemService(android.os.Vibrator::class.java))

    @Test
    fun always_vibrating_is_done_by_the_app_as_an_alarm_until_ringing_stops() {
        for (prefs in listOf(AlertPrefs(sound = AlertSound.VIBRATE_ONLY), AlertPrefs(alwaysVibrate = true), AlertPrefs(ringWhenSilent = false, alwaysVibrate = true))) {
            val ringer = AlertRinger(app, prefs = { prefs })
            ringer.update(MessageId(1), place = "Bar")

            assertTrue("$prefs", vibrator.isVibrating)
            assertEquals("$prefs repeats", 0, vibrator.repeat)
            assertEquals(android.os.VibrationAttributes.USAGE_ALARM, (vibrator.vibrationAttributesFromLastVibration as android.os.VibrationAttributes).usage)
            val channel = manager.getNotificationChannel(shadowOf(manager).allNotifications.single().channelId)
            assertEquals("not twice at once", false, channel.shouldVibrate())

            ringer.update(null, place = null)
            assertEquals("$prefs", false, vibrator.isVibrating)
        }
    }

    @Test
    fun without_always_vibrating_the_notification_vibrates_as_the_phone_allows() {
        AlertRinger(app).update(MessageId(1), place = "Bar")

        assertEquals(false, vibrator.isVibrating)
        assertTrue(manager.getNotificationChannel(shadowOf(manager).allNotifications.single().channelId).shouldVibrate())
    }

    @Test
    fun a_silent_alert_can_be_muted_and_then_no_longer_vibrates() {
        val intent = android.app.PendingIntent.getActivity(app, 1, android.content.Intent("mute"), android.app.PendingIntent.FLAG_IMMUTABLE)
        val ringer = AlertRinger(app, prefs = { AlertPrefs(sound = AlertSound.VIBRATE_ONLY) }, muteIntent = { intent })
        ringer.update(MessageId(1), place = "Bar")
        assertEquals("Mute", shadowOf(manager).allNotifications.single().actions.single().title.toString().take(4))

        ringer.showMuted(MessageId(1), place = "Bar", teammate = null, ringsAgainAt = 60_000)

        assertEquals(false, vibrator.isVibrating)
    }
}
