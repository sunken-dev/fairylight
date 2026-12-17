package fairylight.sunken.dev.ui.organizer

import androidx.lifecycle.viewModelScope
import fairylight.core.EventId
import fairylight.core.event.EventInfo
import fairylight.sunken.dev.crypto.EventKeys
import fairylight.sunken.dev.event.EventMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CodesViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val team = EventKeys.newEvent(EventInfo(EventId(1), "Party", 0, 3_600_000L, 1, listOf("Bar")))

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun a_new_code_version_is_made_even_when_the_codes_screen_is_left_right_away() = runTest(dispatcher) {
        var made = 0
        val writes = CoroutineScope(dispatcher + Job())
        val vm = CodesViewModel(MutableStateFlow(EventMode.Team(team)), newTeamVersion = { made++ }, writes = writes)

        vm.newVersion()
        vm.viewModelScope.cancel()
        runCurrent()

        assertEquals(1, made)
        assertEquals(team, vm.team.value)
        writes.cancel()
    }
}
