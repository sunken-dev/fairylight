package fairylight.sunken.dev.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fairylight.core.ZoneId
import fairylight.core.event.EntranceCode
import fairylight.core.event.GuestIdentity
import fairylight.sunken.dev.event.EventMode
import fairylight.sunken.dev.event.EventRepository
import fairylight.sunken.dev.event.event
import fairylight.sunken.dev.profile.ProfileState
import fairylight.sunken.dev.profile.UserProfile
import fairylight.sunken.dev.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** A switch Settings shows; [on] is null while its stored choice is read. */
data class SwitchSetting(val on: Boolean?)

/**
 * What Settings shows. Team-only parts are null for other phones: [shareBattery], [beaconZones]
 * (the zones this phone may serve as a beacon for); [wristIdentity] is null unless a guest gives a
 * wristband number; [entrance] is tonight's code to share.
 */
data class SettingsUi(
    val event: EventSettingsState = EventSettingsState.NONE,
    val profile: UserProfile? = null,
    val shareBattery: SwitchSetting? = null,
    /** The Wi-Fi range extender setting; null on phones without Wi-Fi Aware. */
    val wifiRangeExtender: SwitchSetting? = null,
    val canSwitchToGuest: Boolean = false,
    val canSwitchToTeam: Boolean = false,
    val beaconZones: List<String>? = null,
    val wristIdentity: GuestIdentity? = null,
    val wristNumber: String = "",
    val entrance: EntranceCode? = null,
)

/** SWITCHED: the phone changed between guest and team mode, so settings closes onto the event's home. */
enum class SettingsMessage { SWITCHED, SWITCH_FAILED }

/**
 * Settings: the phone's event, role and choices. Every change runs in [writes], the app's scope,
 * so leaving the screen right after a choice (as choosing a beacon zone does) never drops it.
 */
class SettingsViewModel(
    private val events: EventRepository,
    private val settings: SettingsRepository,
    profile: StateFlow<ProfileState>,
    /** Null until the stored choice has been read. */
    shareBattery: StateFlow<Boolean?>,
    /** Null on phones that cannot offer the setting; its value is null until the stored choice has been read. */
    wifiRangeExtender: StateFlow<Boolean?>?,
    wristNumber: StateFlow<String?>,
    private val switchToGuest: suspend () -> Boolean,
    private val leaveEvent: suspend () -> Unit,
    private val writes: CoroutineScope,
) : ViewModel() {
    private val _messages = Channel<SettingsMessage>(Channel.BUFFERED)

    /** One-off notices for the user, e.g. a switch that could not be saved. */
    val messages: Flow<SettingsMessage> = _messages.receiveAsFlow()

    private val offersWifi = wifiRangeExtender != null

    /** Starts from the current values, so the first frame already shows the right settings. */
    val ui: StateFlow<SettingsUi> = combine(events.mode, profile, shareBattery, wifiRangeExtender ?: flowOf(null), wristNumber, ::uiOf)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), uiOf(events.mode.value, profile.value, shareBattery.value, wifiRangeExtender?.value, wristNumber.value))

    private fun uiOf(mode: EventMode, me: ProfileState, battery: Boolean?, wifi: Boolean?, number: String?): SettingsUi {
        val team = mode as? EventMode.Team
        val guest = mode as? EventMode.Guest
        return SettingsUi(
            event = when (mode) {
                EventMode.None -> EventSettingsState.NONE
                is EventMode.Guest -> EventSettingsState.GUEST
                is EventMode.Team -> EventSettingsState.TEAM
            },
            profile = (me as? ProfileState.Loaded)?.profile,
            shareBattery = SwitchSetting(battery).takeIf { team != null },
            wifiRangeExtender = SwitchSetting(wifi).takeIf { offersWifi },
            canSwitchToGuest = team != null,
            canSwitchToTeam = guest?.keptTeam != null,
            beaconZones = team?.team?.event?.zones,
            wristIdentity = guest?.entrance?.event?.identity?.takeIf { it.allowsNumber },
            wristNumber = number.orEmpty(),
            entrance = team?.entrance ?: guest?.entrance,
        )
    }

    fun saveProfile(profile: UserProfile) = write { settings.setUserProfile(profile) }

    fun setShareBattery(share: Boolean) = write { settings.setShareBattery(share) }

    fun setWifiRangeExtender(on: Boolean) = write { settings.setWifiRangeExtender(on) }

    fun switchToGuest() = write { told(switchToGuest.invoke()) }

    fun switchToTeam() = write { told(events.switchToTeam()) }

    private fun told(switched: Boolean) {
        _messages.trySend(if (switched) SettingsMessage.SWITCHED else SettingsMessage.SWITCH_FAILED)
    }

    fun leaveEvent() = write { leaveEvent.invoke() }

    fun setWristNumber(number: String) {
        val event = events.mode.value.event?.eventId ?: return
        write { settings.setWristNumber(event, number) }
    }

    /** This team phone serves as the beacon of zone [zoneIndex] from now on. */
    fun serveAsBeacon(zoneIndex: Int) {
        val event = (events.mode.value as? EventMode.Team)?.team?.event?.eventId ?: return
        write { settings.setAnchorZone(event, ZoneId(zoneIndex)) }
    }

    private fun write(change: suspend () -> Unit) {
        writes.launch { change() }
    }
}
