package fairylight.sunken.dev.team

import fairylight.core.MessageId
import fairylight.core.ShownPublicAlert

/**
 * Feeds tonight's team or guest state to [TeamNotes] / [PublicNotes] and shows what they decide.
 * For [SETTLE_MILLIS] after a start, state is only remembered: the messages a phone already
 * holds stream in then, and they are not news.
 */
class NoteCenter(private val poster: NotePoster, private val now: () -> Long) {
    private var team: TeamNotes? = null
    private var teamSince = 0L
    private var guest: PublicNotes? = null
    private var guestSince = 0L

    /** The team tab on screen, null when the team home is not in front. */
    var visibleTab: NoteTab? = null
        @Synchronized set(value) {
            field = value
            val notes = team ?: return
            notes.visibleTab = value
            if (value != null) poster.apply(notes.seen(value))
        }

    @Synchronized
    fun startTeam(myMember: Long, isOwn: (MessageId) -> Boolean) {
        val notes = TeamNotes(myMember, isOwn).also { it.visibleTab = visibleTab }
        team = notes
        teamSince = now()
        visibleTab?.let { poster.apply(notes.seen(it)) }
    }

    @Synchronized
    fun stopTeam() {
        if (team != null) poster.clearAll()
        team = null
    }

    @Synchronized
    fun onTeamState(state: TeamState) {
        val notes = team ?: return
        if (now() - teamSince < SETTLE_MILLIS) notes.settle(state) else poster.apply(notes.update(state))
    }

    @Synchronized
    fun startGuest() {
        guest = PublicNotes()
        guestSince = now()
    }

    @Synchronized
    fun stopGuest() {
        if (guest != null) poster.clearAll()
        guest = null
    }

    @Synchronized
    fun onPublic(alerts: List<ShownPublicAlert>) {
        val notes = guest ?: return
        if (now() - guestSince < SETTLE_MILLIS) notes.settle(alerts) else poster.apply(notes.update(alerts))
    }

    companion object {
        const val SETTLE_MILLIS = 5_000L
    }
}
