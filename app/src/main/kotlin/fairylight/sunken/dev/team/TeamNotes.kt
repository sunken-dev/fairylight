package fairylight.sunken.dev.team

import fairylight.core.MessageId
import fairylight.core.ShownPublicAlert
import fairylight.core.team.MemberStatus
import fairylight.core.team.MissingPerson
import fairylight.core.team.SightingEntry
import fairylight.core.team.TeamAlert
import fairylight.core.team.TeamAlertPhase
import fairylight.core.team.ChatMessage

/** What a team phone knows right now, as far as notifications care. */
data class TeamState(
    val alerts: List<TeamAlert> = emptyList(),
    val sightings: List<SightingEntry> = emptyList(),
    val missing: List<MissingPerson> = emptyList(),
    val broadcasts: List<ChatMessage> = emptyList(),
    val statuses: List<MemberStatus> = emptyList(),
)

/** One notification about tonight's event; [tag] identifies it, so it can be updated or removed. */
sealed interface Note {
    val tag: String
}

/** An alert or a teammate's backup call that is no longer ringing but still open. */
data class AlertNote(val alert: TeamAlert) : Note {
    override val tag get() = "alert:" + alert.id.value
}

data class MissingNote(val person: MissingPerson) : Note {
    override val tag get() = "missing:" + person.id.value
}

data class ReportNote(val entry: SightingEntry) : Note {
    override val tag get() = "report:" + entry.id.value
}

/** The chat messages from others not seen yet, oldest first. */
data class ChatNote(val messages: List<ChatMessage>) : Note {
    override val tag get() = CHAT_TAG
}

enum class StatusChange { JOINED, FREE, BUSY, LEFT, GUEST_MODE }

data class StatusNote(val status: MemberStatus, val change: StatusChange) : Note {
    override val tag get() = "status:" + status.member
}

/** A message the team shows on every guest phone. */
data class PublicNote(val alert: ShownPublicAlert) : Note {
    override val tag get() = "public:" + alert.id.value
}

sealed interface NoteChange {
    data class Show(val note: Note) : NoteChange

    data class Cancel(val tag: String) : NoteChange
}

/** The tabs whose news a notification is about. */
enum class NoteTab { ALERTS, CHAT, TEAM }

private const val CHAT_TAG = "chat"

/**
 * Decides which team notifications to show, update and remove as tonight's state changes.
 * The first state is only remembered: what was there before (e.g. on joining or after a restart)
 * is not announced. Own messages are never announced, nor news for the tab being looked at.
 * Alerts that ring are left to the alarm; once nobody needs to come any more, they show
 * quietly until resolved. Missing persons show until found, reports until the alerts are looked
 * at, the chat until it is looked at, status changes until tapped.
 */
class TeamNotes(private val myMember: Long?, private val isOwn: (MessageId) -> Boolean) {
    /** The tab on screen right now, if the team home is in front; its news is not announced. */
    @Volatile
    var visibleTab: NoteTab? = null

    private var previous: TeamState? = null
    private val alertShown = HashMap<MessageId, TeamAlert>()
    private val reportsShown = LinkedHashSet<String>()

    /** Members announced as in guest mode: no longer listed, but their note still goes when People is looked at. */
    private val guestModeShown = LinkedHashSet<Long>()
    private val unseenChat = ArrayList<ChatMessage>()

    @Synchronized
    fun update(state: TeamState): List<NoteChange> {
        val before = previous
        previous = state
        if (before == null) return emptyList()
        val changes = ArrayList<NoteChange>()
        alertChanges(state, changes)
        val missingBefore = before.missing.associateBy { it.id }
        state.missing.forEach { person ->
            val known = missingBefore[person.id]
            when {
                known == null && person.open && !isOwn(person.id) && visibleTab != NoteTab.ALERTS -> changes += NoteChange.Show(MissingNote(person))
                known?.open == true && !person.open -> changes += NoteChange.Cancel(MissingNote(person).tag)
            }
        }
        val sightingsBefore = before.sightings.map { it.id }.toSet()
        state.sightings.filter { it.id !in sightingsBefore && !isOwn(it.id) && visibleTab != NoteTab.ALERTS }.forEach {
            val note = ReportNote(it)
            reportsShown += note.tag
            changes += NoteChange.Show(note)
        }
        val chatBefore = before.broadcasts.map { it.id }.toSet()
        val newChat = state.broadcasts.filter { it.id !in chatBefore && it.member != myMember && !it.deleted }.sortedBy { it.atWall }.map(::withoutReactions)
        // The note follows edits and deletes: it never shows words their sender took back. Reactions leave it alone.
        val chatNow = state.broadcasts.associateBy { it.id }
        val unseenNow = unseenChat.mapNotNull { (chatNow[it.id] ?: it).takeUnless(ChatMessage::deleted)?.let(::withoutReactions) }
        val unseenChanged = unseenNow != unseenChat
        if (unseenChanged) {
            unseenChat.clear()
            unseenChat += unseenNow
        }
        if (newChat.isNotEmpty() && visibleTab != NoteTab.CHAT) {
            unseenChat += newChat
            changes += NoteChange.Show(ChatNote(unseenChat.toList()))
        } else if (unseenChanged) {
            changes += if (unseenChat.isEmpty()) NoteChange.Cancel(CHAT_TAG) else NoteChange.Show(ChatNote(unseenChat.toList()))
        }
        val statusBefore = before.statuses.associateBy { it.member }
        if (visibleTab != NoteTab.TEAM) {
            state.statuses.forEach { status ->
                val known = statusBefore[status.member]
                val change = when {
                    known == null && !status.left -> StatusChange.JOINED
                    known == null -> null
                    status.left && !known.left -> StatusChange.LEFT
                    status.left -> null
                    known.left -> StatusChange.JOINED
                    status.busy != known.busy -> if (status.busy) StatusChange.BUSY else StatusChange.FREE
                    else -> null
                }
                if (change != null) changes += NoteChange.Show(StatusNote(status, change))
            }
            // The board stops listing a member who switched to guest mode.
            val listed = state.statuses.map { it.member }.toSet()
            statusBefore.values.filter { it.member !in listed && !it.left }.forEach {
                guestModeShown += it.member
                changes += NoteChange.Show(StatusNote(it, StatusChange.GUEST_MODE))
            }
        }
        return changes
    }

    private fun alertChanges(state: TeamState, changes: MutableList<NoteChange>) {
        val open = state.alerts.filter { it.open }.associateBy { it.id }
        alertShown.keys.filter { it !in open }.forEach { id ->
            alertShown.remove(id)
            changes += NoteChange.Cancel("alert:" + id.value)
        }
        open.values.forEach { alert ->
            if (alert.rings || alert.mine) return@forEach
            val shownBefore = alertShown[alert.id]
            if (shownBefore != null && shownBefore.phase == alert.phase && shownBefore.comingBy == alert.comingBy) return@forEach
            alertShown[alert.id] = alert
            changes += NoteChange.Show(AlertNote(alert))
        }
        // Resolved alerts may stay in the list; their note goes.
        state.alerts.filter { it.phase == TeamAlertPhase.RESOLVED && alertShown.remove(it.id) != null }.forEach {
            changes += NoteChange.Cancel("alert:" + it.id.value)
        }
    }

    /** Remembers [state] as known without announcing anything: what streams in right after a start is old news. */
    @Synchronized
    fun settle(state: TeamState) {
        previous = state
        unseenChat.clear()
        reportsShown.clear()
        guestModeShown.clear()
        alertShown.clear()
        state.alerts.filter { it.open && !it.rings && !it.mine }.forEach { alertShown[it.id] = it }
    }

    /** The user looked at [tab]: its notes that are only news go away. */
    @Synchronized
    fun seen(tab: NoteTab): List<NoteChange> = when (tab) {
        NoteTab.CHAT -> {
            unseenChat.clear()
            listOf(NoteChange.Cancel(CHAT_TAG))
        }
        NoteTab.ALERTS -> reportsShown.map { NoteChange.Cancel(it) }.also { reportsShown.clear() }
        NoteTab.TEAM -> ((previous?.statuses ?: emptyList()).map { it.member } + guestModeShown)
            .distinct()
            .map { NoteChange.Cancel("status:$it") }
            .also { guestModeShown.clear() }
    }
}

/** Messages to all guests on a guest phone: shown while the team shows them, removed with them. */
class PublicNotes {
    private var previous: List<ShownPublicAlert>? = null

    /** Remembers [alerts] as known without announcing them. */
    @Synchronized
    fun settle(alerts: List<ShownPublicAlert>) {
        previous = alerts
    }

    @Synchronized
    fun update(alerts: List<ShownPublicAlert>): List<NoteChange> {
        val before = previous
        previous = alerts
        if (before == null) return emptyList()
        val beforeIds = before.map { it.id }.toSet()
        val nowIds = alerts.map { it.id }.toSet()
        return alerts.filter { it.id !in beforeIds }.map { NoteChange.Show(PublicNote(it)) } +
            before.filter { it.id !in nowIds }.map { NoteChange.Cancel(PublicNote(it).tag) }
    }
}

private fun withoutReactions(message: ChatMessage): ChatMessage = if (message.reactions.isEmpty()) message else message.copy(reactions = emptyList())
