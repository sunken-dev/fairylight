package fairylight.sunken.dev.ui.team

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fairylight.core.event.EventInfo
import fairylight.core.team.NetworkDevice
import fairylight.sunken.dev.event.EventMode
import fairylight.sunken.dev.team.TeamSession
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn

/** The team's devices as reported, with the wall time they are judged against; null while this phone is no team phone. */
data class NetworkUi(val event: EventInfo, val devices: List<NetworkDevice>, val wallNow: Long)

/** The network map; its clock moves on every [tickMillis] while the screen is watched, so silent phones show up. */
class NetworkViewModel(
    mode: StateFlow<EventMode>,
    sessions: StateFlow<TeamSession?>,
    wallClock: () -> Long,
    tickMillis: Long = 30_000,
) : ViewModel() {
    private val ticks = flow {
        while (true) {
            emit(wallClock())
            delay(tickMillis)
        }
    }

    val ui: StateFlow<NetworkUi?> = combine(teamAndDevices(mode, sessions, ::Pair), ticks) { team, now ->
        team?.let { (event, devices) -> NetworkUi(event, devices, now) }
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        initialTeamUi(mode, sessions) { event, devices -> NetworkUi(event, devices, wallClock()) },
    )
}
