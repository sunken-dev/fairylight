package fairylight.sunken.dev.ui.team

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.MonotonicClock
import fairylight.core.PeerId
import fairylight.sunken.dev.find.Heading
import fairylight.sunken.dev.find.UwbState
import fairylight.sunken.dev.ui.theme.FairylightTheme
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Turning the phone rebuilds the Find screen; what it found stays. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w400dp-h900dp")
class FindRotationTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun a_finished_sweep_the_followed_phone_and_uwb_survive_a_rotation() {
        var now = 0L
        val samples = MutableSharedFlow<Pair<PeerId, Int>>(extraBufferCapacity = 64)
        val headings = MutableSharedFlow<Heading>(extraBufferCapacity = 64)
        val uwbAsked = mutableListOf<PeerId>()
        val viewModels = mutableListOf<FindViewModel>()
        val restoration = StateRestorationTester(rule)
        restoration.setContent {
            val vm = viewModel {
                FindViewModel(
                    samples, rssi = { -60 }, peer = PeerId(0), clock = MonotonicClock { now },
                    openCallers = { setOf(PeerId(5)) },
                    headings = headings,
                    uwb = { peer ->
                        uwbAsked += peer
                        flow<UwbState?> {
                            emit(UwbState.Ranging(3f, null))
                            awaitCancellation()
                        }
                    },
                )
            }
            viewModels += vm
            val ui by vm.ui.collectAsState()
            FairylightTheme {
                FindScreen(
                    ui.trend, ui.signal, zone = null, onBack = {},
                    guessing = ui.guessing, distance = ui.distance, sweep = ui.sweep, sweepStale = ui.sweepStale,
                    arrowDegrees = ui.arrowDegrees, calibrate = ui.calibrate, uwb = ui.uwb, holdUpright = ui.holdUpright,
                    onFindDirection = vm::startSweep,
                )
            }
        }
        headings.tryEmit(Heading(0f, reliable = true, upright = true, portrait = true))
        rule.waitForIdle()
        rule.onNodeWithText("Find the direction").performClick()
        rule.waitForIdle()
        for (i in 0 until 24) {
            val degrees = i * 15f
            headings.tryEmit(Heading(degrees, reliable = true, upright = true, portrait = true))
            rule.waitForIdle()
            samples.tryEmit(PeerId(5) to if (degrees in 90f..119f) -50 else -85)
            now += 100
            rule.waitForIdle()
        }
        rule.onNodeWithTag("find-arrow").assertExists()

        restoration.emulateSavedInstanceStateRestore()
        rule.waitForIdle()

        rule.onNodeWithTag("find-arrow").assertExists()
        rule.onNodeWithText("Find again").assertIsDisplayed()
        rule.onNodeWithText("Following the nearest phone with an open alert.").assertIsDisplayed()
        rule.onNodeWithText("About 3 m").assertIsDisplayed()
        assertEquals(listOf(PeerId(5)), uwbAsked)
        assertTrue(viewModels.size > 1)
        viewModels.forEach { assertSame(viewModels.first(), it) }
    }
}
