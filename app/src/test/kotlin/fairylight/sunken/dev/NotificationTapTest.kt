package fairylight.sunken.dev

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.MessageId
import fairylight.sunken.dev.event.EventEndedNotifier
import fairylight.core.GuestPhase
import fairylight.sunken.dev.guest.ReplyNotifier
import fairylight.sunken.dev.team.AlertRinger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/** Every notification opens the screen it is about; the dismissable ones go away when tapped. */
@RunWith(AndroidJUnit4::class)
class NotificationTapTest {
    private val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val manager = app.getSystemService(NotificationManager::class.java)

    @Before
    fun grant() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun tapIntent(notification: Notification): Intent = shadowOf(notification.contentIntent).savedIntent

    private fun only(): Notification = shadowOf(manager).allNotifications.single()

    @Test
    fun a_ringing_alert_opens_the_team_alerts() {
        AlertRinger(app).update(MessageId(1), place = "Bar")
        val intent = tapIntent(only())
        assertEquals(MainActivity::class.java.name, intent.component?.className)
        assertEquals(OpenTarget.TEAM_ALERTS, OpenTarget.from(intent))
    }

    @Test
    fun a_reply_to_a_guest_opens_the_guest_screen_and_goes_away() {
        ReplyNotifier(app).show(GuestPhase.RECEIVED)
        val notification = only()
        assertEquals(OpenTarget.HOME, OpenTarget.from(tapIntent(notification)))
        assertTrue(notification.flags and Notification.FLAG_AUTO_CANCEL != 0)
    }

    @Test
    fun the_end_of_the_event_opens_the_home_screen_and_goes_away() {
        EventEndedNotifier(app).show("Kellerparty")
        val notification = only()
        assertEquals(OpenTarget.HOME, OpenTarget.from(tapIntent(notification)))
        assertTrue(notification.flags and Notification.FLAG_AUTO_CANCEL != 0)
    }

    @Test
    fun team_news_is_shown_with_its_tap_and_removed_when_over() {
        val event = fairylight.core.event.EventInfo(fairylight.core.EventId(1), "Party", 0, 3_600_000, 1, listOf("Bar"))
        val poster = fairylight.sunken.dev.team.NotePoster(app) { event }
        val person = fairylight.core.team.MissingPerson(MessageId(9), "Alex", "", "Sam", 10)
        val chat = fairylight.core.team.TeamMessage.Broadcast(MessageId(3), 10, "Meet at the bar", "Kim", member = 3)
        poster.apply(listOf(
            fairylight.sunken.dev.team.NoteChange.Show(fairylight.sunken.dev.team.MissingNote(person)),
            fairylight.sunken.dev.team.NoteChange.Show(fairylight.sunken.dev.team.ChatNote(listOf(chat))),
        ))
        val targets = shadowOf(manager).allNotifications.map { OpenTarget.from(tapIntent(it)) }.toSet()
        assertEquals(setOf(OpenTarget.TEAM_ALERTS, OpenTarget.TEAM_CHAT), targets)
        poster.apply(listOf(fairylight.sunken.dev.team.NoteChange.Cancel("missing:9")))
        assertEquals(listOf(OpenTarget.TEAM_CHAT), shadowOf(manager).allNotifications.map { OpenTarget.from(tapIntent(it)) })
        poster.clearAll()
        assertTrue("leaving the event removes them all", shadowOf(manager).allNotifications.isEmpty())
    }

    @Test
    fun notifications_with_different_targets_keep_their_own_tap() {
        AlertRinger(app).update(MessageId(1), place = "Bar")
        ReplyNotifier(app).show(GuestPhase.RECEIVED)
        val targets = shadowOf(manager).allNotifications.map { OpenTarget.from(tapIntent(it)) }.toSet()
        assertEquals(setOf(OpenTarget.TEAM_ALERTS, OpenTarget.HOME), targets)
    }
}
