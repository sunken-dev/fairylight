package fairylight.sunken.dev.ui.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.viewModelScope
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.aead.PredefinedAeadParameters
import fairylight.core.EventId
import fairylight.core.ZoneId
import fairylight.core.event.CodeFormat
import fairylight.core.event.EventInfo
import fairylight.sunken.dev.crypto.EventKeys
import fairylight.sunken.dev.event.EventRepository
import fairylight.sunken.dev.event.EventStore
import fairylight.sunken.dev.profile.ProfileState
import fairylight.sunken.dev.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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
class SettingsViewModelTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val dispatcher = StandardTestDispatcher()
    private val hour = 3_600_000L
    private val aead: Aead = KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM, EventKeys.config)
        .getPrimitive(EventKeys.config, Aead::class.java)
    private val team = EventKeys.newEvent(EventInfo(EventId(1), "Party", 0, 10 * hour, 1, listOf("Bar", "Garden")))
    private val events = EventRepository(EventStore(null, aead), io = dispatcher) { hour }
    private val writes = Job()
    private var switchSucceeds = true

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

    private fun TestScope.viewModel(
        shareBattery: StateFlow<Boolean?> = MutableStateFlow(true),
        wifiRangeExtender: StateFlow<Boolean?>? = null,
    ) = SettingsViewModel(
        events = events,
        settings = settings,
        profile = MutableStateFlow(ProfileState.Loaded(null)),
        shareBattery = shareBattery,
        wifiRangeExtender = wifiRangeExtender,
        wristNumber = MutableStateFlow(null),
        switchToGuest = { switchSucceeds },
        leaveEvent = { events.leave() },
        writes = CoroutineScope(dispatcher + writes),
    ).also { vm -> backgroundScope.launch { vm.ui.collect {} } }

    @Test
    fun a_team_phone_may_switch_to_guest_mode_and_serve_as_a_beacon() = runTest(dispatcher) {
        events.applyScanned(CodeFormat.encodeTeam(team), deviceSecure = true)
        val vm = viewModel()

        advanceUntilIdle()

        assertEquals(EventSettingsState.TEAM, vm.ui.value.event)
        assertEquals(true, vm.ui.value.canSwitchToGuest)
        assertEquals(listOf("Bar", "Garden"), vm.ui.value.beaconZones)
        assertEquals(SwitchSetting(true), vm.ui.value.shareBattery)
        vm.viewModelScope.cancel()
    }

    @Test
    fun a_guest_has_no_team_settings() = runTest(dispatcher) {
        events.applyScanned(CodeFormat.encodeEntrance(EventKeys.entranceFor(team)), deviceSecure = false)
        val vm = viewModel()

        advanceUntilIdle()

        assertEquals(EventSettingsState.GUEST, vm.ui.value.event)
        assertEquals(false, vm.ui.value.canSwitchToGuest)
        assertEquals(null, vm.ui.value.beaconZones)
        assertEquals(null, vm.ui.value.shareBattery)
        vm.viewModelScope.cancel()
    }

    @Test
    fun the_wifi_setting_is_shown_only_when_the_phone_offers_it() = runTest(dispatcher) {
        val without = viewModel()
        val setting = MutableStateFlow<Boolean?>(true)
        val with = viewModel(wifiRangeExtender = setting)
        advanceUntilIdle()

        assertEquals(null, without.ui.value.wifiRangeExtender)
        assertEquals(SwitchSetting(true), with.ui.value.wifiRangeExtender)
        setting.value = false
        advanceUntilIdle()
        assertEquals(SwitchSetting(false), with.ui.value.wifiRangeExtender)
        without.viewModelScope.cancel()
        with.viewModelScope.cancel()
    }

    @Test
    fun switches_show_without_a_value_until_their_stored_choice_is_read() = runTest(dispatcher) {
        events.applyScanned(CodeFormat.encodeTeam(team), deviceSecure = true)
        val battery = MutableStateFlow<Boolean?>(null)
        val wifi = MutableStateFlow<Boolean?>(null)
        val vm = viewModel(shareBattery = battery, wifiRangeExtender = wifi)
        advanceUntilIdle()
        val whileReading = vm.ui.value.shareBattery to vm.ui.value.wifiRangeExtender

        battery.value = false
        wifi.value = false
        advanceUntilIdle()

        assertEquals(SwitchSetting(null) to SwitchSetting(null), whileReading)
        assertEquals(SwitchSetting(false) to SwitchSetting(false), vm.ui.value.shareBattery to vm.ui.value.wifiRangeExtender)
        vm.viewModelScope.cancel()
    }

    @Test
    fun a_switch_that_failed_is_told() = runTest(dispatcher) {
        events.applyScanned(CodeFormat.encodeTeam(team), deviceSecure = true)
        switchSucceeds = false
        val vm = viewModel()
        val told = mutableListOf<SettingsMessage>()
        backgroundScope.launch { vm.messages.collect { told += it } }

        vm.switchToGuest()
        advanceUntilIdle()

        assertEquals(listOf(SettingsMessage.SWITCH_FAILED), told)
        vm.viewModelScope.cancel()
    }

    @Test
    fun a_switch_that_worked_is_told_so_settings_can_close() = runTest(dispatcher) {
        events.applyScanned(CodeFormat.encodeTeam(team), deviceSecure = true)
        val vm = viewModel()
        val told = mutableListOf<SettingsMessage>()
        backgroundScope.launch { vm.messages.collect { told += it } }

        vm.switchToGuest()
        advanceUntilIdle()

        assertEquals(listOf(SettingsMessage.SWITCHED), told)
        vm.viewModelScope.cancel()
    }

    @Test
    fun a_beacon_zone_is_saved_even_when_the_screen_closes_at_once() = runTest(dispatcher) {
        events.applyScanned(CodeFormat.encodeTeam(team), deviceSecure = true)
        val vm = viewModel()
        advanceUntilIdle()

        vm.serveAsBeacon(zoneIndex = 1)
        vm.viewModelScope.cancel()
        advanceUntilIdle()

        assertEquals(ZoneId(1), settings.anchorZone(EventId(1)).first())
    }

    @Test
    fun the_wristband_number_is_saved_for_tonights_event() = runTest(dispatcher) {
        events.applyScanned(CodeFormat.encodeEntrance(EventKeys.entranceFor(team)), deviceSecure = false)
        val vm = viewModel()
        advanceUntilIdle()

        vm.setWristNumber("17")
        advanceUntilIdle()

        assertEquals("17", settings.wristNumber(EventId(1)).first())
        vm.viewModelScope.cancel()
    }
}
