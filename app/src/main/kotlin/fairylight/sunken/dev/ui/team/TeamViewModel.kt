package fairylight.sunken.dev.ui.team

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fairylight.core.MessageId
import fairylight.core.MonotonicClock
import fairylight.core.ZoneId
import fairylight.sunken.dev.team.TeamSession
import kotlinx.coroutines.delay
import fairylight.core.ShownPublicAlert
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Team home state from the session; re-emits every [tickMillis] so "x min ago" stays current. */
class TeamViewModel(
    private val session: TeamSession,
    myZone: StateFlow<ZoneId?>,
    private val onZoneUsed: (ZoneId) -> Unit,
    clock: MonotonicClock,
    wallClock: () -> Long,
    tickMillis: Long = 10_000,
    /** Public alerts showing on guest phones tonight. */
    publicAlerts: StateFlow<List<ShownPublicAlert>> = MutableStateFlow(emptyList()),
) : ViewModel() {
    private val ticks = flow {
        while (true) {
            emit(Unit)
            delay(tickMillis)
        }
    }

    private val board = combine(
        combine(session.board.broadcasts, session.board.statuses, session.board.missing, session.busy, session.olderCodeSeenAt) { b, s, m, busy, older ->
            BoardPart(b, s, m, busy, older)
        },
        publicAlerts,
        session.network.devices,
    ) { part, public, devices -> part.copy(publicAlerts = public, batteries = batteriesOf(devices)) }

    val ui: StateFlow<TeamUi> = combine(session.inbox.alerts, session.sightings.entries, myZone, board, ticks) { alerts, entries, zone, part, _ ->
        val wallNow = wallClock()
        TeamUi(
            alerts = alerts,
            sightings = entries.map { SightingRow(it, session.sightings.history(it)) },
            myZone = zone,
            monoNow = clock.nowMillis(),
            wallNow = wallNow,
            broadcasts = part.broadcasts,
            statuses = part.statuses,
            missing = part.missing,
            busy = part.busy,
            olderCodeSeen = part.olderAt != null && wallNow - part.olderAt < OLD_CODE_BANNER_MILLIS,
            publicAlerts = part.publicAlerts,
            batteries = part.batteries,
            myMember = session.memberId,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TeamUi.EMPTY.copy(monoNow = clock.nowMillis(), wallNow = wallClock()))

    fun broadcast(text: String) {
        viewModelScope.launch { session.broadcast(text) }
    }

    fun setBusy(busy: Boolean) {
        viewModelScope.launch { session.setBusy(busy) }
    }

    fun reportMissing(who: String, note: String) {
        viewModelScope.launch { session.reportMissing(who, note) }
    }

    fun markFound(id: MessageId) {
        viewModelScope.launch { session.markFound(id) }
    }

    fun sendPublicAlert(text: String) {
        viewModelScope.launch { session.sendPublicAlert(text) }
    }

    fun withdrawPublicAlert(id: MessageId) {
        viewModelScope.launch { session.withdrawPublicAlert(id) }
    }

    private data class BoardPart(
        val broadcasts: List<fairylight.core.team.TeamMessage.Broadcast>,
        val statuses: List<fairylight.core.team.MemberStatus>,
        val missing: List<fairylight.core.team.MissingPerson>,
        val busy: Boolean,
        val olderAt: Long?,
        val publicAlerts: List<ShownPublicAlert> = emptyList(),
        val batteries: Map<Long, fairylight.sunken.dev.team.BatteryLevel> = emptyMap(),
    )

    private companion object {
        const val OLD_CODE_BANNER_MILLIS = 10 * 60_000L
    }

    fun imComing(alertId: MessageId) {
        viewModelScope.launch { session.imComing(alertId) }
    }

    fun resolve(alertId: MessageId) {
        viewModelScope.launch { session.resolve(alertId) }
    }

    /** Calling from a zone also makes it this member's last known zone. */
    fun callTeam(zone: ZoneId) {
        viewModelScope.launch { if (session.callTeam(zone)) onZoneUsed(zone) }
    }

    /** Reporting from a zone also makes it this member's last known zone. */
    fun report(who: String?, zone: ZoneId, note: String? = null) {
        viewModelScope.launch { if (session.reportSighting(who, zone, note)) onZoneUsed(zone) }
    }
}
