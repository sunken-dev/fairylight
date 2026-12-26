package fairylight.sunken.dev.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fairylight.core.event.EventInfo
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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import fairylight.sunken.dev.team.TeamSession
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** A switch Settings shows; [on] is null while its stored choice is read. */
data class SwitchSetting(val on: Boolean?)

/** A team member's own status; [busy] is null until the team session runs. */
data class MemberChoice(val busy: Boolean?)

/**
 * What Settings shows. [info] is tonight's event. [status] and [shareBattery] are null for
 * other than team phones, [wristIdentity] unless a guest gives a wristband number.
 */
data class SettingsUi(
    val event: EventSettingsState = EventSettingsState.NONE,
    val info: EventInfo? = null,
    val profile: UserProfile? = null,
    val status: MemberChoice? = null,
    val shareBattery: SwitchSetting? = null,
    /** The Wi-Fi range extender setting; null on phones without Wi-Fi Aware. */
    val wifiRangeExtender: SwitchSetting? = null,
    val canSwitchToGuest: Boolean = false,
    val canSwitchToTeam: Boolean = false,
    val wristIdentity: GuestIdentity? = null,
    val wristNumber: String = "",
)

/** SWITCHED: the phone changed between guest and team mode, so settings closes onto the event's home. */
enum class SettingsMessage { SWITCHED, SWITCH_FAILED }

/**
 * Settings: the phone's event, role and choices. Every change runs in [writes], the app's scope,
 * so leaving the screen right after a choice never drops it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModel(
    private val events: EventRepository,
    private val settings: SettingsRepository,
    profile: StateFlow<ProfileState>,
    /** Null until the stored choice has been read. */
    shareBattery: StateFlow<Boolean?>,
    /** Null on phones that cannot offer the setting; its value is null until the stored choice has been read. */
    wifiRangeExtender: StateFlow<Boolean?>?,
    wristNumber: StateFlow<String?>,
    private val session: StateFlow<TeamSession?>,
    private val switchToGuest: suspend () -> Boolean,
    private val leaveEvent: suspend () -> Unit,
    private val writes: CoroutineScope,
) : ViewModel() {
    private val _messages = Channel<SettingsMessage>(Channel.BUFFERED)

    /** One-off notices for the user, e.g. a switch that could not be saved. */
    val messages: Flow<SettingsMessage> = _messages.receiveAsFlow()

    private val offersWifi = wifiRangeExtender != null

    private val switches = combine(shareBattery, wifiRangeExtender ?: flowOf(null), ::Pair)

    private val busy = session.flatMapLatest { it?.busy ?: flowOf(null) }

    /** Starts from the current values, so the first frame already shows the right settings. */
    val ui: StateFlow<SettingsUi> = combine(events.mode, profile, switches, wristNumber, busy, ::uiOf)
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            uiOf(events.mode.value, profile.value, shareBattery.value to wifiRangeExtender?.value, wristNumber.value, session.value?.busy?.value),
        )

    private fun uiOf(mode: EventMode, me: ProfileState, switches: Pair<Boolean?, Boolean?>, number: String?, busy: Boolean?): SettingsUi {
        val (battery, wifi) = switches
        val team = mode as? EventMode.Team
        val guest = mode as? EventMode.Guest
        return SettingsUi(
            event = when (mode) {
                EventMode.None -> EventSettingsState.NONE
                is EventMode.Guest, is EventMode.Beacon -> EventSettingsState.GUEST
                is EventMode.Team -> EventSettingsState.TEAM
            },
            info = mode.event,
            profile = (me as? ProfileState.Loaded)?.profile,
            status = MemberChoice(busy).takeIf { team != null },
            shareBattery = SwitchSetting(battery).takeIf { team != null },
            wifiRangeExtender = SwitchSetting(wifi).takeIf { offersWifi },
            canSwitchToGuest = team != null,
            canSwitchToTeam = guest?.keptTeam != null,
            wristIdentity = guest?.entrance?.event?.identity?.takeIf { it.allowsNumber },
            wristNumber = number.orEmpty(),
        )
    }

    fun saveProfile(profile: UserProfile) = write { settings.setUserProfile(profile) }

    /** Does nothing before the team session runs. */
    fun setBusy(busy: Boolean) {
        val running = session.value ?: return
        write { running.setBusy(busy) }
    }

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

    private fun write(change: suspend () -> Unit) {
        writes.launch { change() }
    }
}
