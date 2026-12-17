package fairylight.sunken.dev.ui.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.viewModelScope
import fairylight.sunken.dev.settings.SettingsRepository
import fairylight.sunken.dev.team.AlertPrefs
import fairylight.sunken.dev.team.AlertSound
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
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
class AlertSettingsViewModelTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val dispatcher = StandardTestDispatcher()
    private val lookedUp = mutableListOf<String>()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.settings(job: Job) = SettingsRepository(
        PreferenceDataStoreFactory.create(scope = CoroutineScope(dispatcher + job)) { tmp.root.resolve("settings.preferences_pb") },
    )

    private fun TestScope.viewModel(settings: SettingsRepository, writes: CoroutineScope) = AlertSettingsViewModel(
        settings = settings,
        prefs = settings.alertPrefs.stateIn(backgroundScope, SharingStarted.Eagerly, AlertPrefs()),
        event = MutableStateFlow(null),
        soundName = { uri -> lookedUp += uri; "Chimes" },
        writes = writes,
        io = StandardTestDispatcher(testScheduler),
    )

    @Test
    fun a_picked_sound_is_shown_by_its_name_and_looked_up_once() = runTest(dispatcher) {
        val job = Job()
        val settings = settings(job)
        val vm = viewModel(settings, CoroutineScope(dispatcher + job))
        backgroundScope.launch { vm.ui.collect {} }

        vm.pickedSound("content://media/1")
        advanceUntilIdle()
        vm.setRingWhenSilent(false)
        advanceUntilIdle()

        assertEquals("Chimes", vm.ui.value.customSoundName)
        assertEquals(listOf("content://media/1"), lookedUp)
        vm.viewModelScope.cancel()
        job.cancel()
    }

    @Test
    fun the_phones_alarm_sound_needs_no_name() = runTest(dispatcher) {
        val job = Job()
        val vm = viewModel(settings(job), CoroutineScope(dispatcher + job))
        backgroundScope.launch { vm.ui.collect {} }

        vm.usePhoneSound()
        advanceUntilIdle()

        assertEquals(AlertPrefs.PHONE_ALARM, vm.ui.value.prefs.soundUri)
        assertEquals(null, vm.ui.value.customSoundName)
        assertEquals(emptyList<String>(), lookedUp)
        vm.viewModelScope.cancel()
        job.cancel()
    }

    @Test
    fun the_screen_starts_with_the_choice_already_read() = runTest(dispatcher) {
        val vm = AlertSettingsViewModel(
            settings = settings(Job()),
            prefs = MutableStateFlow(AlertPrefs(sound = AlertSound.VIBRATE_ONLY)),
            event = MutableStateFlow(null),
            soundName = { null },
            writes = backgroundScope,
        )

        val first = vm.ui.value

        assertEquals(AlertSound.VIBRATE_ONLY, first.prefs.sound)
        vm.viewModelScope.cancel()
    }

    @Test
    fun a_choice_is_saved_even_when_the_screen_closes_at_once() = runTest(dispatcher) {
        val job = Job()
        val settings = settings(job)
        val vm = viewModel(settings, CoroutineScope(dispatcher + job))

        vm.setAlertSound(AlertSound.VIBRATE_ONLY)
        vm.viewModelScope.cancel()
        advanceUntilIdle()

        assertEquals(AlertSound.VIBRATE_ONLY, settings.alertPrefs.first().sound)
        job.cancel()
    }
}
