package fairylight.sunken.dev.ui.team

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fairylight.core.MessageId
import fairylight.core.MonotonicClock
import fairylight.core.ZoneId
import fairylight.sunken.dev.team.TeamSession
import kotlinx.coroutines.delay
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
    tickMillis: Long = 30_000,
) : ViewModel() {
    private val ticks = flow {
        while (true) {
            emit(Unit)
            delay(tickMillis)
        }
    }

    val ui: StateFlow<TeamUi> = combine(session.inbox.alerts, session.sightings.entries, myZone, ticks) { alerts, entries, zone, _ ->
        TeamUi(
            alerts = alerts,
            sightings = entries.map { SightingRow(it, session.sightings.history(it)) },
            myZone = zone,
            monoNow = clock.nowMillis(),
            wallNow = wallClock(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TeamUi.EMPTY.copy(monoNow = clock.nowMillis(), wallNow = wallClock()))

    fun imComing(alertId: MessageId) {
        viewModelScope.launch { session.imComing(alertId) }
    }

    fun resolve(alertId: MessageId) {
        viewModelScope.launch { session.resolve(alertId) }
    }

    /** Reporting from a zone also makes it this member's last known zone. */
    fun report(who: String?, zone: ZoneId) {
        viewModelScope.launch { if (session.reportSighting(who, zone)) onZoneUsed(zone) }
    }
}
