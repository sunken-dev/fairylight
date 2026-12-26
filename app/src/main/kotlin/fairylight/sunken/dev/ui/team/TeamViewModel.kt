package fairylight.sunken.dev.ui.team

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fairylight.core.MessageId
import fairylight.core.MonotonicClock
import fairylight.core.ZoneId
import fairylight.sunken.dev.team.TeamSession
import fairylight.sunken.dev.team.ringPlan
import kotlinx.coroutines.delay
import fairylight.core.ShownPublicAlert
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.asStateFlow

/**
 * Team home state from the current team session; re-emits every [tickMillis] so "x min ago" stays
 * current. It follows [sessions], so a new event or team code never leaves an old session behind.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class TeamViewModel(
    private val sessions: StateFlow<TeamSession?>,
    myZone: StateFlow<ZoneId?>,
    private val onZoneUsed: (ZoneId) -> Unit,
    clock: MonotonicClock,
    wallClock: () -> Long,
    tickMillis: Long = 10_000,
    /** Public alerts showing on guest phones tonight. */
    private val publicAlerts: StateFlow<List<ShownPublicAlert>> = MutableStateFlow(emptyList()),
    /**
     * Where held-back messages go out ([resolve], [markFound]): the app's scope, so leaving the
     * screen never drops one; null: the view model's own scope (practice).
     */
    private val sends: CoroutineScope? = null,
    /** How long [resolve] and [markFound] wait for an undo; the phone's time to take action ([undoWindowMillis]). */
    private val undoMillis: Long = UNDO_MILLIS,
    /** Told each emoji this phone reacts with, for its last-used reactions. */
    private val onReactionUsed: (String) -> Unit = {},
    /** Zone of the strongest beacon this phone hears, or null; asked anew at every tick. */
    private val nearZone: () -> ZoneId? = { null },
) : ViewModel() {
    private val ticks = flow {
        while (true) {
            emit(Unit)
            delay(tickMillis)
        }
    }

    private fun boardOf(session: TeamSession) = combine(
        combine(session.board.broadcasts, session.board.statuses, session.board.missing, session.busy, session.olderCodeSeenAt) { b, s, m, busy, older ->
            BoardPart(b, s, m, busy, older)
        },
        publicAlerts,
        session.network.devices,
        session.board.pinned,
        combine(session.muted, session.silenced, ::Pair),
    ) { part, public, devices, pinned, (muted, silenced) ->
        part.copy(publicAlerts = public, batteries = batteriesOf(devices), heartbeats = heartbeatsOf(devices), pinned = pinned, muted = muted, silenced = silenced)
    }

    private val empty = TeamUi.EMPTY.copy(monoNow = clock.nowMillis(), wallNow = wallClock())

    val ui: StateFlow<TeamUi> = sessions.flatMapLatest { session ->
        if (session == null) flowOf(empty) else uiOf(session, myZone, clock, wallClock)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), empty)

    private var switchedFor: ZoneId? = null

    /**
     * The zone of the strongest beacon heard, if the event has it. A beacon newly heard as the strongest
     * makes its zone this member's own; one picked by hand after that stays until the beacon changes.
     */
    private fun nearZoneIn(session: TeamSession): ZoneId? {
        val near = nearZone()?.takeIf { it.value in session.zones.indices }
        if (near != switchedFor) {
            switchedFor = near
            near?.let(onZoneUsed)
        }
        return near
    }

    private fun uiOf(session: TeamSession, myZone: StateFlow<ZoneId?>, clock: MonotonicClock, wallClock: () -> Long) =
        combine(session.inbox.alerts, session.sightings.entries, myZone, boardOf(session), ticks) { alerts, entries, zone, part, _ ->
        val wallNow = wallClock()
        val monoNow = clock.nowMillis()
        TeamUi(
            alerts = alerts,
            sightings = entries.map { SightingRow(it, session.sightings.history(it)) },
            myZone = zone,
            nearZone = nearZoneIn(session),
            monoNow = monoNow,
            wallNow = wallNow,
            broadcasts = part.broadcasts,
            statuses = part.statuses,
            missing = part.missing,
            busy = part.busy,
            olderCodeSeen = showsOldCodeBanner(part.olderAt, wallNow),
            publicAlerts = part.publicAlerts,
            batteries = part.batteries,
            heartbeats = part.heartbeats,
            myMember = session.memberId,
            pinned = part.pinned,
            muted = part.muted,
            ringingHere = ringPlan(alerts.filter { it.id !in part.muted && it.id !in part.silenced }, monoNow, part.busy)?.alert?.id,
        )
    }

    fun broadcast(text: String) {
        withSession { session -> session.broadcast(text) }
    }

    fun reply(text: String, to: MessageId) {
        withSession { session -> session.broadcast(text, replyTo = to) }
    }

    /** The session's answer (false: too late or not this phone's message); sent on even when the caller stops waiting. */
    suspend fun editBroadcast(id: MessageId, text: String): Boolean = answerFromSession { session -> session.editBroadcast(id, text) }

    /** Like [editBroadcast]. */
    suspend fun deleteBroadcast(id: MessageId): Boolean = answerFromSession { session -> session.deleteBroadcast(id) }

    /** Pins the chat message [id] for the whole team, or unpins it. */
    fun pin(id: MessageId, pinned: Boolean) {
        withSession { session -> session.pin(id, pinned) }
    }

    /** This phone's reaction to the chat message [id]; [emoji] null takes it back. */
    fun react(id: MessageId, emoji: String?) {
        if (emoji != null) onReactionUsed(emoji)
        withSession { session -> session.react(id, emoji) }
    }

    private suspend fun answerFromSession(action: suspend (TeamSession) -> Boolean): Boolean {
        val session = sessions.value ?: return false
        return viewModelScope.async { action(session) }.await()
    }

    fun reportMissing(who: String, note: String) {
        withSession { session -> session.reportMissing(who, note) }
    }

    /** Held back for [undoMillis] like [resolve]: closing a missing person reaches every team phone and cannot be taken back. */
    fun markFound(id: MessageId) {
        hold(Held(HeldKind.FOUND, id)) { session -> session.markFound(id) }
    }

    fun sendPublicAlert(text: String) {
        withSession { session -> session.sendPublicAlert(text) }
    }

    fun withdrawPublicAlert(id: MessageId) {
        withSession { session -> session.withdrawPublicAlert(id) }
    }

    private data class BoardPart(
        val broadcasts: List<fairylight.core.team.ChatMessage>,
        val statuses: List<fairylight.core.team.MemberStatus>,
        val missing: List<fairylight.core.team.MissingPerson>,
        val busy: Boolean,
        val olderAt: Long?,
        val publicAlerts: List<ShownPublicAlert> = emptyList(),
        val batteries: Map<Long, fairylight.sunken.dev.team.BatteryLevel> = emptyMap(),
        val heartbeats: Map<Long, Long> = emptyMap(),
        val pinned: List<fairylight.core.team.PinnedMessage> = emptyList(),
        val muted: Map<MessageId, Long> = emptyMap(),
        val silenced: Set<MessageId> = emptySet(),
    )

    companion object {
        /** How long [resolve] and [markFound] wait for an undo at least. */
        const val UNDO_MILLIS = 5_000L
    }

    /** Runs [action] with the session current at the tap. */
    private fun withSession(action: suspend (TeamSession) -> Unit) {
        val session = sessions.value ?: return
        viewModelScope.launch { action(session) }
    }

    fun imComing(alertId: MessageId) {
        withSession { session -> session.imComing(alertId) }
    }

    /** Only this phone goes quiet for the alert, for a minute. */
    fun mute(alertId: MessageId) {
        sessions.value?.mute(alertId)
    }

    /**
     * Held back for [undoMillis] with an undo offer ([held], [undo]), then sent: a resolved call
     * closes on every team phone and cannot be taken back, so a mis-tap must be undoable. This
     * phone stops ringing for it at once; an undo lets it ring again.
     */
    fun resolve(alertId: MessageId) {
        val session = sessions.value ?: return
        session.silence(alertId)
        hold(Held(HeldKind.RESOLVED, alertId), onUndo = { session.ringAgain(alertId) }) { it.resolve(alertId) }
    }

    private val _held = MutableStateFlow<Held?>(null)

    /** The message waiting for its undo window to pass; null when none. */
    val held: StateFlow<Held?> = _held.asStateFlow()

    private val holdLock = Any()
    private var holding: Job? = null
    private var heldSend: (suspend () -> Unit)? = null
    private var heldUndo: () -> Unit = {}

    /** Keeps the held message from going out. */
    fun undo() {
        synchronized(holdLock) {
            holding?.cancel()
            holding = null
            heldSend = null
            _held.value = null
            heldUndo()
            heldUndo = {}
        }
    }

    private fun hold(held: Held, onUndo: () -> Unit = {}, send: suspend (TeamSession) -> Unit) {
        val session = sessions.value ?: return
        val scope = sends ?: viewModelScope
        synchronized(holdLock) {
            if (_held.value == held) return
            // Only one undo at a time: an earlier held message goes out now.
            holding?.cancel()
            heldSend?.let { earlier -> scope.launch { earlier() } }
            val thisSend: suspend () -> Unit = { send(session) }
            heldSend = thisSend
            heldUndo = onUndo
            _held.value = held
            holding = scope.launch {
                delay(undoMillis)
                val due = synchronized(holdLock) {
                    if (heldSend !== thisSend) return@launch
                    heldSend = null
                    heldUndo = {}
                    holding = null
                    _held.value = null
                    thisSend
                }
                due()
            }
        }
    }

    /** Calling from a zone also makes it this member's last known zone. */
    fun callTeam(zone: ZoneId) {
        withSession { session -> if (session.callTeam(zone)) onZoneUsed(zone) }
    }

    /** Reporting from a zone also makes it this member's last known zone. */
    fun report(who: String?, zone: ZoneId, note: String? = null) {
        withSession { session -> if (session.reportSighting(who, zone, note)) onZoneUsed(zone) }
    }
}

/**
 * How long the undo offer for a resolved call or a found person lasts: [TeamViewModel.UNDO_MILLIS],
 * or [ASSISTED_UNDO_MILLIS] while any assistive service (TalkBack, Switch Access, Voice Access, …)
 * is on, as reaching Undo with one takes longer; stretched further to the phone's "Time to take
 * action" setting (API 29+). The snackbar shows exactly as long, as it ends with the hold.
 */
fun undoWindowMillis(accessibility: android.view.accessibility.AccessibilityManager): Long {
    val assisted = accessibility.isEnabled || accessibility.isTouchExplorationEnabled
    val base = if (assisted) ASSISTED_UNDO_MILLIS else TeamViewModel.UNDO_MILLIS
    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) return base
    val recommended = accessibility.getRecommendedTimeoutMillis(
        base.toInt(),
        android.view.accessibility.AccessibilityManager.FLAG_CONTENT_TEXT or android.view.accessibility.AccessibilityManager.FLAG_CONTENT_CONTROLS,
    ).toLong()
    return maxOf(base, recommended)
}

/** The undo offer's length while an assistive service is on, unless the phone asks for longer. */
private const val ASSISTED_UNDO_MILLIS = 10_000L

/** Whether the team home still warns that a teammate uses an old team code, last seen at [olderCodeSeenAt]: for ten minutes. */
internal fun showsOldCodeBanner(olderCodeSeenAt: Long?, wallNow: Long): Boolean =
    olderCodeSeenAt != null && wallNow - olderCodeSeenAt < OLD_CODE_BANNER_MILLIS

private const val OLD_CODE_BANNER_MILLIS = 10 * 60_000L

enum class HeldKind { RESOLVED, FOUND }

/** A message to the whole team held back so it can be undone: [id] is the call or missing person it closes. */
data class Held(val kind: HeldKind, val id: MessageId)
