package fairylight.sunken.dev.ui.join

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.viewModelScope
import fairylight.core.EventId
import fairylight.core.ZoneId
import fairylight.core.event.EventInfo
import fairylight.sunken.dev.crypto.EventKeys
import fairylight.sunken.dev.crypto.TeamBeacons
import fairylight.sunken.dev.event.EventMode
import fairylight.sunken.dev.profile.ProfileState
import fairylight.sunken.dev.profile.UserProfile
import fairylight.sunken.dev.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val dispatcher = StandardTestDispatcher()
    private val writes = Job()
    private val team = EventKeys.newEvent(EventInfo(EventId(1), "Party", 0, 3_600_000L, 1, listOf("Bar", "Garden")))
    private val mode = MutableStateFlow<EventMode>(EventMode.None)
    private val profile = MutableStateFlow<ProfileState>(ProfileState.Loaded(null))

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() {
        writes.cancel()
        Dispatchers.resetMain()
    }

    private val settings = SettingsRepository(
        PreferenceDataStoreFactory.create(scope = CoroutineScope(dispatcher + writes)) { tmp.root.resolve("settings.preferences_pb") },
    )

    private fun TestScope.viewModel() = HomeViewModel(mode, profile, settings, leaveEvent = { mode.value = EventMode.None }, CoroutineScope(dispatcher + writes))
        .also { vm -> backgroundScope.launch { vm.ui.collect {} } }

    @Test
    fun a_new_guest_is_offered_the_tour_once() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        val offeredFirst = vm.ui.value.offerGuestTour

        vm.guestTourAnswered()
        advanceUntilIdle()

        assertEquals(true, offeredFirst)
        assertEquals(false, vm.ui.value.offerGuestTour)
        vm.viewModelScope.cancel()
    }

    @Test
    fun no_tour_shows_before_the_stored_answer_is_read() = runTest(dispatcher) {
        val vm = viewModel()

        val first = vm.ui.value

        assertEquals(false, first.offerGuestTour)
        assertEquals(false, first.offerTeamTour)
        vm.viewModelScope.cancel()
    }

    @Test
    fun a_team_member_is_asked_for_a_name_before_the_team_tour() = runTest(dispatcher) {
        mode.value = EventMode.Team(team)
        val vm = viewModel()
        advanceUntilIdle()
        val beforeNamed = vm.ui.value

        profile.value = ProfileState.Loaded(UserProfile("Kim", null))
        advanceUntilIdle()

        assertEquals(true, beforeNamed.askName)
        assertEquals(false, beforeNamed.offerTeamTour)
        assertEquals(false, vm.ui.value.askName)
        assertEquals(true, vm.ui.value.offerTeamTour)
        vm.viewModelScope.cancel()
    }

    @Test
    fun stopping_the_beacon_leaves_the_event_even_when_the_screen_closes_at_once() = runTest(dispatcher) {
        mode.value = EventMode.Beacon(TeamBeacons(team).newBeacon(ZoneId(1), atWall = 0))
        val vm = viewModel()

        vm.stopBeacon()
        vm.viewModelScope.cancel()
        advanceUntilIdle()

        assertEquals(EventMode.None, mode.value)
    }

    @Test
    fun a_beacon_is_offered_no_tour_and_asked_no_name() = runTest(dispatcher) {
        mode.value = EventMode.Beacon(TeamBeacons(team).newBeacon(ZoneId(1), atWall = 0))
        val vm = viewModel()

        advanceUntilIdle()

        assertEquals(HomeUi(mode = mode.value), vm.ui.value)
        assertEquals(Home.BEACON, homeFor(mode.value))
        vm.viewModelScope.cancel()
    }

    @Test
    fun my_zone_is_saved_for_tonights_event() = runTest(dispatcher) {
        mode.value = EventMode.Team(team)
        val vm = viewModel()

        vm.setMyZone(ZoneId(1))
        advanceUntilIdle()

        assertEquals(ZoneId(1), settings.teamZone(EventId(1)).first())
        vm.viewModelScope.cancel()
    }
}
