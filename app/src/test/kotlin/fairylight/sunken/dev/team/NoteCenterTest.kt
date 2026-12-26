package fairylight.sunken.dev.team

import android.Manifest
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.MessageId
import fairylight.core.ZoneId
import fairylight.core.team.ChatMessage
import fairylight.core.team.MemberStatus
import fairylight.core.team.MissingPerson
import fairylight.core.team.SightingEntry
import fairylight.core.team.TeamAlert
import fairylight.core.team.TeamAlertPhase
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class NoteCenterTest {
    private val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val manager = app.getSystemService(NotificationManager::class.java)
    private var now = 0L
    private val everything = TeamState(
        alerts = listOf(TeamAlert(MessageId(1), ZoneId(0), 0, TeamAlertPhase.COMING, comingIsMe = false, guest = null, hasEventCode = true, resolvedBy = null, comingBy = "Kim")),
        sightings = listOf(SightingEntry(MessageId(2), "17", ZoneId(0), "Sam", 10)),
        missing = listOf(MissingPerson(MessageId(3), "Alex", "", "Sam", 10)),
        broadcasts = listOf(ChatMessage(MessageId(4), 10, "Meet at the bar", "Kim", member = 3)),
        statuses = listOf(MemberStatus(3, "Kim", false, 10)),
    )

    @Before
    fun grant() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun center() = NoteCenter(NotePoster(app) { null }, now = { now })

    private fun showing() = manager.activeNotifications.map { it.tag }.toSet()

    private fun NoteCenter.announceEverything() {
        startTeam(myMember = 7) { false }
        now += NoteCenter.SETTLE_MILLIS
        onTeamState(TeamState())
        onTeamState(everything)
    }

    @Test
    fun looking_at_a_tab_removes_all_its_notifications_and_no_others() {
        val center = center()
        center.announceEverything()
        val before = showing()

        center.visibleTab = NoteTab.ALERTS
        val afterAlerts = showing()
        center.visibleTab = NoteTab.TEAM
        val afterPeople = showing()
        center.visibleTab = NoteTab.CHAT

        assertEquals(setOf("alert:1", "report:2", "missing:3", "chat", "status:3"), before)
        assertEquals(setOf("chat", "status:3"), afterAlerts)
        assertEquals(setOf("chat"), afterPeople)
        assertEquals(emptySet<String>(), showing())
    }

    @Test
    fun notifications_from_before_a_restart_go_too_also_when_the_tab_is_open_before_the_team_starts() {
        center().announceEverything()

        val restarted = center()
        restarted.visibleTab = NoteTab.ALERTS
        restarted.startTeam(myMember = 7) { false }

        assertEquals(setOf("chat", "status:3"), showing())
    }
}
