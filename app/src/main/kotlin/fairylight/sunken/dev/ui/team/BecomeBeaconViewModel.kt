package fairylight.sunken.dev.ui.team

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fairylight.core.BeaconSetupMessage
import fairylight.core.Envelope
import fairylight.core.MeshNode
import fairylight.core.ZoneId
import fairylight.core.event.Beacon
import fairylight.core.event.BeaconCode
import fairylight.core.event.BeaconPrivateKeys
import fairylight.core.event.CodeFormat
import fairylight.core.event.DecodedCode
import fairylight.core.event.InvalidReason
import fairylight.core.event.TeamCode
import fairylight.sunken.dev.crypto.BeaconKeyring
import fairylight.sunken.dev.crypto.EventKeys
import fairylight.sunken.dev.crypto.TeamBeacons
import fairylight.sunken.dev.event.RefusalReason
import fairylight.sunken.dev.event.ScanOutcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Why the last code did not make this phone a beacon. */
sealed interface BeaconProblem {
    /** Guests get this code from everyone, so it proves nothing. */
    data object GuestCode : BeaconProblem

    /** The code on another beacon, for a team phone to scan. */
    data object OtherBeacon : BeaconProblem

    data class Refused(val reason: RefusalReason) : BeaconProblem
}

/** The ways for a phone without an event to become a beacon. */
sealed interface BecomeBeaconUi {
    val problem: BeaconProblem?

    data class Scan(override val problem: BeaconProblem? = null) : BecomeBeaconUi

    /** The team code of [event] was scanned; it is never saved. */
    data class PickZone(val event: String, val zones: List<String>, val zone: Int? = null, override val problem: BeaconProblem? = null) : BecomeBeaconUi

    /** A team phone scans [code] and sends the setup by radio. */
    data class ShowCode(val code: String, override val problem: BeaconProblem? = null) : BecomeBeaconUi
}

/** Once [become] took a setup, the phone is a beacon and leaves this page. Saving runs in [writes], the app's scope. */
class BecomeBeaconViewModel(
    private val become: suspend (Beacon) -> ScanOutcome,
    private val node: MeshNode,
    private val wallClock: () -> Long,
    private val writes: CoroutineScope,
) : ViewModel() {
    private val _ui = MutableStateFlow<BecomeBeaconUi>(BecomeBeaconUi.Scan())
    val ui: StateFlow<BecomeBeaconUi> = _ui.asStateFlow()

    /** Only here, only until the zone is picked. */
    private var teamCode: TeamCode? = null
    private var ownKeys: BeaconPrivateKeys? = null
    private var busy = false

    init {
        viewModelScope.launch { node.delivered.collect(::onEnvelope) }
    }

    fun onScanned(text: String) {
        if (_ui.value !is BecomeBeaconUi.Scan || busy) return
        val setup = BeaconCode.decodeSecret(text)
        when {
            setup != null -> tryToBecome(setup)
            BeaconCode.decode(text) != null -> _ui.value = BecomeBeaconUi.Scan(BeaconProblem.OtherBeacon)
            else -> onEventCode(CodeFormat.decode(text))
        }
    }

    private fun onEventCode(code: DecodedCode) {
        _ui.value = when (code) {
            is DecodedCode.Entrance -> BecomeBeaconUi.Scan(BeaconProblem.GuestCode)
            is DecodedCode.Invalid -> refused(if (code.reason == InvalidReason.UNSUPPORTED_VERSION) RefusalReason.UNSUPPORTED_VERSION else RefusalReason.INVALID_CODE)
            is DecodedCode.Team -> when {
                !EventKeys.isUsable(code.code) -> refused(RefusalReason.INVALID_CODE)
                wallClock() >= code.code.event.expiresAtMillis -> refused(RefusalReason.EXPIRED)
                else -> {
                    teamCode = code.code
                    BecomeBeaconUi.PickZone(code.code.event.name, code.code.event.zones)
                }
            }
        }
    }

    private fun refused(reason: RefusalReason) = BecomeBeaconUi.Scan(BeaconProblem.Refused(reason))

    fun pickZone(index: Int) {
        (_ui.value as? BecomeBeaconUi.PickZone)?.let { _ui.value = it.copy(zone = index) }
    }

    /** With the scanned team code and the picked zone. */
    fun confirmZone() {
        val zone = (_ui.value as? BecomeBeaconUi.PickZone)?.zone ?: return
        val team = teamCode ?: return
        if (!busy) tryToBecome(TeamBeacons(team).newBeacon(ZoneId(zone), wallClock()))
    }

    /** The same code each time while this page is open, so a setup already under way still fits. */
    fun showCode() {
        val keys = ownKeys ?: BeaconKeyring.newKeys().also { ownKeys = it }
        _ui.value = BecomeBeaconUi.ShowCode(BeaconCode.encode(keys.public))
    }

    /** Back to the scanner; false when already there. */
    fun back(): Boolean {
        if (_ui.value is BecomeBeaconUi.Scan) return false
        teamCode = null
        _ui.value = BecomeBeaconUi.Scan()
        return true
    }

    private fun onEnvelope(env: Envelope) {
        val keys = ownKeys ?: return
        val message = env.body as? BeaconSetupMessage ?: return
        if (message.beaconId != keys.public.id || busy) return
        BeaconKeyring.open(message, keys)?.let(::tryToBecome)
    }

    private fun tryToBecome(beacon: Beacon) {
        busy = true
        viewModelScope.launch {
            val outcome = writes.async { become(beacon) }.await()
            if (outcome is ScanOutcome.Refused) {
                val problem = BeaconProblem.Refused(outcome.reason)
                _ui.value = when (val now = _ui.value) {
                    is BecomeBeaconUi.Scan -> now.copy(problem = problem)
                    is BecomeBeaconUi.PickZone -> now.copy(problem = problem)
                    is BecomeBeaconUi.ShowCode -> now.copy(problem = problem)
                }
            }
            busy = false
        }
    }

    override fun onCleared() {
        teamCode = null
    }
}
