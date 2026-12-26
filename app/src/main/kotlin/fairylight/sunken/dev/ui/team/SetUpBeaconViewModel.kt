package fairylight.sunken.dev.ui.team

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fairylight.core.ZoneId
import fairylight.core.event.BeaconCode
import fairylight.core.event.EventInfo
import fairylight.core.team.NetworkDevice
import fairylight.sunken.dev.crypto.BeaconKeyring
import fairylight.sunken.dev.event.EventMode
import fairylight.sunken.dev.team.TeamSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** How far setting up a beacon is; its zone is picked first. */
sealed interface SetUpBeaconStep {
    data object PickZone : SetUpBeaconStep

    /** Another phone scans [code], which is secret: it holds that beacon's own keys. */
    data class ShowCode(override val beaconId: Long, val code: String) : SetUpBeaconStep, Awaiting

    /** [wrongCode]: the last code read was no beacon's. */
    data class Scan(val wrongCode: Boolean = false) : SetUpBeaconStep

    /** The setup went out by radio to the beacon whose code was scanned. */
    data class Waiting(override val beaconId: Long, override val lastReport: Long? = null) : SetUpBeaconStep, Awaiting

    /** Steps that end once the beacon reports, later than its [lastReport] from before this setup. */
    sealed interface Awaiting {
        val beaconId: Long
        val lastReport: Long? get() = null
    }
}

data class SetUpBeaconUi(val event: EventInfo, val zone: Int?, val step: SetUpBeaconStep)

/** Sets up beacons as a team phone; the message goes out in [sends], the app's scope, also when the screen closes at once. */
class SetUpBeaconViewModel(
    mode: StateFlow<EventMode>,
    private val sessions: StateFlow<TeamSession?>,
    private val sends: CoroutineScope,
) : ViewModel() {
    private data class Progress(val zone: Int? = null, val step: SetUpBeaconStep = SetUpBeaconStep.PickZone)

    private val progress = MutableStateFlow(Progress())

    /** Null while this phone is no team phone. */
    val ui: StateFlow<SetUpBeaconUi?> = combine(teamAndDevices(mode, sessions) { event, _ -> event }.distinctUntilChanged(), progress, ::uiOf)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), uiOf(initialTeamUi(mode, sessions) { event, _ -> event }, progress.value))

    private fun uiOf(event: EventInfo?, progress: Progress) = event?.let { SetUpBeaconUi(it, progress.zone, progress.step) }

    /** The zone's name once the beacon has reported from there: it is running. */
    val running: Flow<String> = combine(teamAndDevices(mode, sessions, ::Pair), progress) { team, now ->
        val step = now.step as? SetUpBeaconStep.Awaiting
        val device = team?.second?.firstOrNull { it.member == step?.beaconId && it.zone?.value == now.zone }
        if (step == null || device == null || device.atWall <= (step.lastReport ?: Long.MIN_VALUE)) null else team.first.zones.getOrNull(now.zone ?: -1)
    }.distinctUntilChanged().filterNotNull()

    fun pickZone(index: Int) {
        progress.value = Progress(index)
    }

    /** Makes the code for another phone, with new keys each time. */
    fun showCode() {
        val zone = progress.value.zone ?: return
        val beacon = sessions.value?.newBeacon(ZoneId(zone)) ?: return
        progress.value = Progress(zone, SetUpBeaconStep.ShowCode(beacon.keys.public.id, BeaconCode.encodeSecret(beacon)))
    }

    fun scan() {
        val zone = progress.value.zone ?: return
        progress.value = Progress(zone, SetUpBeaconStep.Scan())
    }

    fun onScanned(text: String) {
        val (zone, step) = progress.value
        if (zone == null || step !is SetUpBeaconStep.Scan) return
        val beacon = BeaconCode.decode(text)
        if (beacon == null || !BeaconKeyring.isUsable(beacon)) {
            progress.value = Progress(zone, SetUpBeaconStep.Scan(wrongCode = true))
            return
        }
        val session = sessions.value ?: return
        progress.value = Progress(zone, SetUpBeaconStep.Waiting(beacon.id, session.network.devices.value.firstOrNull { it.member == beacon.id }?.atWall))
        sends.launch { session.setUpBeacon(beacon, ZoneId(zone)) }
    }

    /** Back to picking the zone; false when already there. */
    fun back(): Boolean {
        val now = progress.value
        if (now.step == SetUpBeaconStep.PickZone) return false
        progress.value = Progress(now.zone)
        return true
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
