package fairylight.sunken.dev.ui.team

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fairylight.core.EventId
import fairylight.core.ZoneId
import fairylight.core.event.EventInfo
import fairylight.core.team.NetworkDevice
import fairylight.sunken.dev.event.EventMode
import fairylight.sunken.dev.team.TeamSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The team's devices as reported, with the wall time they are judged against; null while this phone is no team phone. */
data class NetworkUi(val event: EventInfo, val devices: List<NetworkDevice>, val wallNow: Long)

/**
 * The network map; its clock moves on every [tickMillis] while the screen is watched, so silent phones
 * show up. [writes] is the app's scope, so leaving the screen right after picking a zone never drops it.
 */
class NetworkViewModel(
    private val mode: StateFlow<EventMode>,
    sessions: StateFlow<TeamSession?>,
    wallClock: () -> Long,
    private val saveBeaconZone: suspend (EventId, ZoneId) -> Unit,
    private val writes: CoroutineScope,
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

    /** This team phone serves as the beacon of zone [zoneIndex] from now on. */
    fun serveAsBeacon(zoneIndex: Int) {
        val event = (mode.value as? EventMode.Team)?.team?.event?.eventId ?: return
        writes.launch { saveBeaconZone(event, ZoneId(zoneIndex)) }
    }
}
