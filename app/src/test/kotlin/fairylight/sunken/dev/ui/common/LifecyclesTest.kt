package fairylight.sunken.dev.ui.common

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LifecyclesTest {
    private val dispatcher = StandardTestDispatcher()

    private val owner = object : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this)
        override val lifecycle: Lifecycle get() = registry
    }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun the_action_repeats_while_started_and_pauses_while_stopped() = runTest(dispatcher) {
        var runs = 0
        owner.registry.currentState = Lifecycle.State.STARTED
        backgroundScope.launch { owner.lifecycle.everyWhileStarted(periodMillis = 1_000) { runs++ } }
        runCurrent()
        val runsAtStart = runs
        advanceTimeBy(2_001)
        val runsWhileStarted = runs

        owner.registry.currentState = Lifecycle.State.CREATED
        advanceTimeBy(10_000)
        val runsWhileStopped = runs
        owner.registry.currentState = Lifecycle.State.STARTED
        runCurrent()
        val runsComingBack = runs
        advanceTimeBy(1_001)

        assertEquals("nothing at once", 0, runsAtStart)
        assertEquals(2, runsWhileStarted)
        assertEquals(2, runsWhileStopped)
        assertEquals("coming back waits a period", 2, runsComingBack)
        assertEquals(3, runs)
    }
}
