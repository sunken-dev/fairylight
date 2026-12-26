package fairylight.sunken.dev.team

import fairylight.core.MessageId
import fairylight.core.ShownPublicAlert
import fairylight.core.ZoneId
import fairylight.core.team.MemberStatus
import fairylight.core.team.MissingPerson
import fairylight.core.team.SightingEntry
import fairylight.core.team.TeamAlert
import fairylight.core.team.TeamAlertPhase
import fairylight.core.team.ChatMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TeamNotesTest {
    private val me = 7L
    private val own = mutableSetOf<MessageId>()
    private val notes = TeamNotes(myMember = me, isOwn = { it in own })
    private val empty = TeamState()

    private fun alert(id: Long, phase: TeamAlertPhase, comingBy: String? = null, teammate: String? = null) =
        TeamAlert(MessageId(id), ZoneId(0), 0, phase, comingIsMe = false, guest = null, hasEventCode = true, resolvedBy = null, teammate = teammate, comingBy = comingBy)

    private fun shown(changes: List<NoteChange>) = changes.filterIsInstance<NoteChange.Show>().map { it.note }
    private fun cancelled(changes: List<NoteChange>) = changes.filterIsInstance<NoteChange.Cancel>().map { it.tag }

    @Test
    fun what_is_there_at_the_start_is_not_announced() {
        val start = TeamState(sightings = listOf(SightingEntry(MessageId(1), "17", ZoneId(0), "Sam", 10)), statuses = listOf(MemberStatus(3, "Kim", false, 10)))
        assertEquals(emptyList<NoteChange>(), notes.update(start))
    }

    @Test
    fun what_streams_in_while_settling_is_not_announced_later() {
        notes.update(empty)
        notes.settle(TeamState(broadcasts = listOf(ChatMessage(MessageId(1), 10, "Old", "Kim", member = 3))))
        val changes = notes.update(TeamState(broadcasts = listOf(ChatMessage(MessageId(2), 20, "New", "Kim", member = 3), ChatMessage(MessageId(1), 10, "Old", "Kim", member = 3))))
        assertEquals(listOf(listOf("New")), shown(changes).map { (it as ChatNote).messages.map { m -> m.text } })
    }

    @Test
    fun a_new_report_from_someone_else_is_announced_and_my_own_is_not() {
        notes.update(empty)
        own += MessageId(2)
        val changes = notes.update(TeamState(sightings = listOf(SightingEntry(MessageId(1), "17", ZoneId(0), "Sam", 10), SightingEntry(MessageId(2), "18", ZoneId(0), "Me", 10))))
        assertEquals(listOf("report:1"), shown(changes).map { it.tag })
    }

    @Test
    fun reports_go_when_the_alerts_are_looked_at() {
        notes.update(empty)
        notes.update(TeamState(sightings = listOf(SightingEntry(MessageId(1), "17", ZoneId(0), "Sam", 10))))
        assertTrue(NoteChange.CancelAll("report:") in notes.seen(NoteTab.ALERTS))
    }

    @Test
    fun chat_messages_from_others_collect_in_one_note_until_the_chat_is_seen() {
        notes.update(empty)
        val first = ChatMessage(MessageId(1), 10, "Meet at the bar", "Kim", member = 3)
        val mine = ChatMessage(MessageId(2), 11, "On my way", "Me", member = me)
        val second = ChatMessage(MessageId(3), 12, "Thanks", "Kim", member = 3)
        notes.update(TeamState(broadcasts = listOf(first)))
        val changes = notes.update(TeamState(broadcasts = listOf(second, mine, first)))
        assertEquals(listOf(listOf("Meet at the bar", "Thanks")), shown(changes).map { (it as ChatNote).messages.map { m -> m.text } })
        assertEquals(listOf("chat"), cancelled(notes.seen(NoteTab.CHAT)))
    }

    @Test
    fun an_unseen_chat_message_that_is_edited_shows_its_new_text() {
        notes.update(empty)
        val first = ChatMessage(MessageId(1), 10, "Meet at the bar", "Kim", member = 3)
        notes.update(TeamState(broadcasts = listOf(first)))

        val changes = notes.update(TeamState(broadcasts = listOf(first.copy(text = "Meet at the stage", edited = true))))

        assertEquals(listOf(listOf("Meet at the stage")), shown(changes).map { (it as ChatNote).messages.map { m -> m.text } })
    }

    @Test
    fun a_reaction_to_an_unseen_chat_message_leaves_the_note_alone() {
        notes.update(empty)
        val first = ChatMessage(MessageId(1), 10, "Meet at the bar", "Kim", member = 3)
        notes.update(TeamState(broadcasts = listOf(first)))

        val changes = notes.update(TeamState(broadcasts = listOf(first.copy(reactions = listOf(fairylight.core.team.Reaction(4, "Sam", "👍", 11))))))

        assertEquals(listOf<Any>(), changes)
    }

    @Test
    fun an_unseen_chat_message_that_is_deleted_leaves_the_note() {
        notes.update(empty)
        val first = ChatMessage(MessageId(1), 10, "Meet at the bar", "Kim", member = 3)
        val second = ChatMessage(MessageId(2), 11, "Oops", "Kim", member = 3)
        notes.update(TeamState(broadcasts = listOf(second, first)))

        val fewer = notes.update(TeamState(broadcasts = listOf(second.copy(text = "", deleted = true), first)))
        val none = notes.update(TeamState(broadcasts = listOf(second.copy(text = "", deleted = true), first.copy(text = "", deleted = true))))

        assertEquals(listOf(listOf("Meet at the bar")), shown(fewer).map { (it as ChatNote).messages.map { m -> m.text } })
        assertEquals(listOf("chat"), cancelled(none))
    }

    @Test
    fun a_chat_message_deleted_before_it_arrives_is_not_announced() {
        notes.update(empty)

        val changes = notes.update(TeamState(broadcasts = listOf(ChatMessage(MessageId(1), 10, "", "Kim", member = 3, deleted = true))))

        assertEquals(emptyList<NoteChange>(), changes)
    }

    @Test
    fun nothing_is_announced_for_the_tab_being_looked_at() {
        notes.update(empty)
        notes.visibleTab = NoteTab.CHAT
        assertTrue(notes.update(TeamState(broadcasts = listOf(ChatMessage(MessageId(1), 10, "Hi", "Kim", member = 3)))).isEmpty())
    }

    @Test
    fun status_changes_are_announced_but_a_repeated_status_is_not() {
        notes.update(TeamState(statuses = listOf(MemberStatus(3, "Kim", false, 10))))
        assertEquals(StatusChange.BUSY, (shown(notes.update(TeamState(statuses = listOf(MemberStatus(3, "Kim", true, 20))))).single() as StatusNote).change)
        assertTrue(notes.update(TeamState(statuses = listOf(MemberStatus(3, "Kim", true, 30)))).isEmpty())
        assertEquals(StatusChange.LEFT, (shown(notes.update(TeamState(statuses = listOf(MemberStatus(3, "Kim", true, 40, left = true))))).single() as StatusNote).change)
        assertEquals(StatusChange.JOINED, (shown(notes.update(TeamState(statuses = listOf(MemberStatus(3, "Kim", true, 40, left = true), MemberStatus(4, "Sam", false, 50))))).single() as StatusNote).change)
    }

    @Test
    fun switching_to_guest_mode_is_announced_like_leaving_and_back_like_joining() {
        notes.update(TeamState(statuses = listOf(MemberStatus(3, "Kim", false, 10))))
        assertEquals(StatusChange.GUEST_MODE, (shown(notes.update(TeamState(statuses = listOf(MemberStatus(3, "Kim", false, 20, offDuty = true))))).single() as StatusNote).change)
        assertTrue(notes.update(TeamState(statuses = listOf(MemberStatus(3, "Kim", false, 25, offDuty = true)))).isEmpty())
        assertEquals(StatusChange.JOINED, (shown(notes.update(TeamState(statuses = listOf(MemberStatus(3, "Kim", false, 30))))).single() as StatusNote).change)
    }

    @Test
    fun looking_at_people_clears_the_guest_mode_note_too() {
        notes.update(TeamState(statuses = listOf(MemberStatus(3, "Kim", false, 10))))
        notes.update(TeamState(statuses = listOf(MemberStatus(3, "Kim", false, 20, offDuty = true))))
        assertEquals(listOf(NoteChange.CancelAll("status:")), notes.seen(NoteTab.TEAM))
    }

    @Test
    fun a_cancelled_alert_note_goes() {
        notes.update(empty)
        assertEquals(listOf("alert:1"), shown(notes.update(TeamState(alerts = listOf(alert(1, TeamAlertPhase.COMING, comingBy = "Kim"))))).map { it.tag })
        assertEquals(listOf("alert:1"), cancelled(notes.update(TeamState(alerts = listOf(alert(1, TeamAlertPhase.CANCELLED))))))
    }

    @Test
    fun a_missing_persons_note_goes_when_they_are_found() {
        notes.update(empty)
        val person = MissingPerson(MessageId(9), "Alex", "", "Sam", 10)
        assertEquals(listOf("missing:9"), shown(notes.update(TeamState(missing = listOf(person)))).map { it.tag })
        assertEquals(listOf("missing:9"), cancelled(notes.update(TeamState(missing = listOf(person.copy(foundBy = "Kim", foundAtWall = 20))))))
    }

    @Test
    fun an_alert_taken_while_the_alerts_are_looked_at_is_not_announced_then_or_later() {
        notes.update(empty)
        notes.visibleTab = NoteTab.ALERTS
        val taken = TeamState(alerts = listOf(alert(1, TeamAlertPhase.COMING, comingBy = "Kim")))

        val whileLooking = notes.update(taken)
        notes.visibleTab = null
        val afterwards = notes.update(taken)

        assertEquals(emptyList<Note>(), shown(whileLooking) + shown(afterwards))
    }

    @Test
    fun an_open_alert_that_was_looked_at_is_announced_again_only_once_someone_else_takes_it() {
        notes.update(empty)
        val kim = TeamState(alerts = listOf(alert(1, TeamAlertPhase.COMING, comingBy = "Kim")))
        notes.update(kim)
        notes.seen(NoteTab.ALERTS)

        val same = notes.update(kim)
        val other = notes.update(TeamState(alerts = listOf(alert(1, TeamAlertPhase.COMING, comingBy = "Sam"))))

        assertEquals(emptyList<Note>(), shown(same))
        assertEquals(listOf("alert:1"), shown(other).map { it.tag })
    }

    @Test
    fun a_ringing_alert_is_left_to_the_alarm_and_announced_quietly_once_someone_is_coming_until_resolved() {
        notes.update(empty)
        assertTrue(shown(notes.update(TeamState(alerts = listOf(alert(1, TeamAlertPhase.NEW))))).isEmpty())
        assertEquals(listOf("alert:1"), shown(notes.update(TeamState(alerts = listOf(alert(1, TeamAlertPhase.COMING, comingBy = "Kim"))))).map { it.tag })
        assertEquals(listOf("alert:1"), cancelled(notes.update(TeamState(alerts = listOf(alert(1, TeamAlertPhase.RESOLVED))))))
    }

    @Test
    fun a_teammates_backup_call_is_handled_like_an_alert() {
        notes.update(empty)
        val changes = notes.update(TeamState(alerts = listOf(alert(5, TeamAlertPhase.COMING, comingBy = "Sam", teammate = "Kim"))))
        assertEquals("Kim", (shown(changes).single() as AlertNote).alert.teammate)
    }

    @Test
    fun messages_to_all_guests_show_until_removed() {
        val guests = PublicNotes()
        guests.update(emptyList())
        val message = ShownPublicAlert(MessageId(4), 10, "Bar closes at 2")
        assertEquals(listOf("public:4"), shown(guests.update(listOf(message))).map { it.tag })
        assertEquals(listOf("public:4"), cancelled(guests.update(emptyList())))
    }
}
