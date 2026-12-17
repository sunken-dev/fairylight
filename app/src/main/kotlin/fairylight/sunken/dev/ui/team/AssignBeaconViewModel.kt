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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Tonight's team event with the devices the team knows; null while this phone is no team phone. */
data class BeaconAssignUi(val event: EventInfo, val devices: List<NetworkDevice>)

/** Assigns beacons their zone; the message goes out in [sends], the app's scope, also when the screen closes at once. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class AssignBeaconViewModel(
    mode: StateFlow<EventMode>,
    private val sessions: StateFlow<TeamSession?>,
    private val sends: CoroutineScope,
) : ViewModel() {
    val ui: StateFlow<BeaconAssignUi?> = teamAndDevices(mode, sessions) { event, devices -> BeaconAssignUi(event, devices) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialTeamUi(mode, sessions) { event, devices -> BeaconAssignUi(event, devices) })

    private val _assigned = Channel<Unit>(Channel.BUFFERED)

    /** One value per assignment that went out. */
    val assigned: Flow<Unit> = _assigned.receiveAsFlow()

    fun assign(beacon: Long, zone: ZoneId) {
        val session = sessions.value ?: return
        sends.launch {
            if (session.assignBeaconZone(beacon, zone)) _assigned.trySend(Unit)
        }
    }
}

/** [build] from tonight's team event and the devices of the current session; null without either. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
internal fun <T> teamAndDevices(
    mode: StateFlow<EventMode>,
    sessions: StateFlow<TeamSession?>,
    build: (EventInfo, List<NetworkDevice>) -> T,
): Flow<T?> = combine(mode, sessions) { m, s -> (m as? EventMode.Team)?.team?.event?.let { event -> s?.let { event to it } } }
    .flatMapLatest { pair ->
        if (pair == null) flowOf(null) else pair.second.network.devices.map { build(pair.first, it) }
    }

internal fun <T> initialTeamUi(mode: StateFlow<EventMode>, sessions: StateFlow<TeamSession?>, build: (EventInfo, List<NetworkDevice>) -> T): T? {
    val event = (mode.value as? EventMode.Team)?.team?.event ?: return null
    val session = sessions.value ?: return null
    return build(event, session.network.devices.value)
}
