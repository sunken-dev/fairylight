package fairylight.sunken.dev.ui.debug

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.sunken.dev.FairylightApp
import fairylight.sunken.dev.virtualTimeContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class DebugViewModelTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<FairylightApp>()
    private val dispatcher = StandardTestDispatcher()

    @After
    fun main() = Dispatchers.resetMain()

    @Test
    fun the_state_is_read_only_while_the_screen_shows_it() = runTest(dispatcher) {
        Dispatchers.setMain(dispatcher)
        val job = Job()
        try {
            val container = virtualTimeContainer(app, dispatcher, job, tmp.root)
            val reader = DebugReader(app, container, dispatcher)
            var reads = 0
            val vm = DebugViewModel(container.radio, facts = { reads++; reader.read() }, messages = { emptyList() }, clock = container.clock)
            advanceTimeBy(5_000)
            assertEquals("nobody looks", 0, reads)

            val shown = backgroundScope.launch { vm.ui.collect {} }
            advanceTimeBy(1_100)
            runCurrent()
            assertEquals(3, reads)
            assertTrue(vm.ui.value.sections.isNotEmpty())

            shown.cancel()
            advanceTimeBy(5_000)
            assertEquals("the screen went away", 3, reads)
        } finally {
            job.cancel()
        }
    }
}
