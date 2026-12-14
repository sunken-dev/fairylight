package fairylight.sunken.dev.team

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.media.AudioAttributes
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
        assertTrue(channel.shouldVibrate())
        assertTrue(shadowOf(posted).contentText.toString().contains("Bar"))
    }

    @Test
    fun alerts_without_zone_ring_too() {
        ringer.update(MessageId(1), place = null)
        assertEquals(1, shadowOf(manager).allNotifications.size)
    }

    @Test
    fun a_second_alert_rings_again() {
        ringer.update(MessageId(1), place = null)
        manager.cancelAll()
        ringer.update(MessageId(2), place = null)
        assertEquals(1, shadowOf(manager).allNotifications.size)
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
