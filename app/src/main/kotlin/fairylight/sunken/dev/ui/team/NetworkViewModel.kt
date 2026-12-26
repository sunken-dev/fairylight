package fairylight.sunken.dev.ui.team

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fairylight.core.ZoneId
import fairylight.core.event.EventInfo
import fairylight.core.team.NetworkDevice
import fairylight.sunken.dev.event.EventMode
import fairylight.sunken.dev.team.TeamSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The team's devices as reported, with the wall time they are judged against; null while this phone is no team phone. */
data class NetworkUi(val event: EventInfo, val devices: List<NetworkDevice>, val wallNow: Long)

enum class NetworkNotice { ZONE_SENT, NOT_SWITCHED }

/**
 * The network map; its clock moves on every [tickMillis] while the screen is watched, so silent phones
 * show up. [writes] is the app's scope, so leaving the screen right after picking a zone never drops it.
 */
class NetworkViewModel(
    mode: StateFlow<EventMode>,
    private val sessions: StateFlow<TeamSession?>,
    wallClock: () -> Long,
    /** Leaves the team and makes this phone the beacon of a zone; false when it could not be saved. */
    private val becomeBeacon: suspend (ZoneId) -> Boolean,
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

    private val _notices = Channel<NetworkNotice>(Channel.BUFFERED)
    val notices: Flow<NetworkNotice> = _notices.receiveAsFlow()

    /** This phone leaves the team and is the beacon of zone [zoneIndex] from now on. */
    fun serveAsBeacon(zoneIndex: Int) {
        writes.launch { if (!becomeBeacon(ZoneId(zoneIndex))) _notices.trySend(NetworkNotice.NOT_SWITCHED) }
    }

    /** The beacon takes its new zone when it hears of it; the map shows it with the beacon's next report. */
    fun changeZone(beaconId: Long, zoneIndex: Int) {
        val session = sessions.value ?: return
        writes.launch { if (session.changeBeaconZone(beaconId, ZoneId(zoneIndex))) _notices.trySend(NetworkNotice.ZONE_SENT) }
    }
}
