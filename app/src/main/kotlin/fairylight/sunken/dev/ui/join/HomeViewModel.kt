package fairylight.sunken.dev.ui.join

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fairylight.core.ZoneId
import fairylight.sunken.dev.event.EventMode
import fairylight.sunken.dev.event.event
import fairylight.sunken.dev.profile.ProfileState
import fairylight.sunken.dev.profile.UserProfile
import fairylight.sunken.dev.settings.SettingsRepository
import fairylight.sunken.dev.settings.Tours
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The home screen of the phone's role: [beaconZone] while this team phone serves as a beacon;
 * [askName] when a team member has no name yet. Each tour is offered once per tour version: on
 * the first start (guest), on first joining as team (team, once named), and again after an update
 * that raised the version.
 */
data class HomeUi(
    val mode: EventMode = EventMode.None,
    val beaconZone: ZoneId? = null,
    val profile: UserProfile? = null,
    val askName: Boolean = false,
    val offerGuestTour: Boolean = false,
    val offerTeamTour: Boolean = false,
)

/** State and choices of the home screen; every choice is saved in [writes], the app's scope. */
class HomeViewModel(
    private val mode: StateFlow<EventMode>,
    beaconZone: StateFlow<ZoneId?>,
    profile: StateFlow<ProfileState>,
    private val settings: SettingsRepository,
    private val writes: CoroutineScope,
) : ViewModel() {
    private data class ToursAsked(val guest: Int, val team: Int)

    private val toursAsked = combine(settings.guestTourAsked, settings.teamTourAsked) { guest, team -> ToursAsked(guest, team) }

    /** Tours count as asked until the stored answer is read, so none flashes up at start. */
    val ui: StateFlow<HomeUi> = combine(mode, beaconZone, profile, toursAsked.onStart<ToursAsked?> { emit(null) }, ::uiOf)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), uiOf(mode.value, beaconZone.value, profile.value, null))

    private fun uiOf(mode: EventMode, beaconZone: ZoneId?, profile: ProfileState, asked: ToursAsked?): HomeUi {
        val named = (profile as? ProfileState.Loaded)?.profile
        val team = mode is EventMode.Team
        val inGuestMode = (mode as? EventMode.Guest)?.keptTeam != null
        val offerGuestTour = !team && !inGuestMode && (asked?.guest ?: Tours.GUEST) < Tours.GUEST
        return HomeUi(
            mode = mode,
            beaconZone = beaconZone.takeIf { team },
            profile = named,
            askName = team && profile is ProfileState.Loaded && named == null,
            offerGuestTour = offerGuestTour,
            offerTeamTour = !offerGuestTour && team && named != null && (asked?.team ?: Tours.TEAM) < Tours.TEAM,
        )
    }

    fun stopBeacon() = forTonight { settings.setAnchorZone(it, null) }

    fun setMyZone(zone: ZoneId) = forTonight { settings.setTeamZone(it, zone) }

    fun saveProfile(profile: UserProfile) {
        writes.launch { settings.setUserProfile(profile) }
    }

    fun guestTourAnswered() {
        writes.launch { settings.setGuestTourAsked(Tours.GUEST) }
    }

    fun teamTourAnswered() {
        writes.launch { settings.setTeamTourAsked(Tours.TEAM) }
    }

    private fun forTonight(write: suspend (fairylight.core.EventId) -> Unit) {
        val event = mode.value.event?.eventId ?: return
        writes.launch { write(event) }
    }
}
