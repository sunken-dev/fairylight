package fairylight.sunken.dev.ui.guest

import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The firefly's resting glow breathes for a few seconds, then holds still, so an open screen costs no frames. */
@RunWith(AndroidJUnit4::class)
class RestingGlowTest {
    @get:Rule
    val rule = createComposeRule()

    private lateinit var glow: State<Float>
    private var wake by mutableIntStateOf(0)

    private fun show(enabled: Boolean = true, reducedMotion: Boolean = false) {
        rule.mainClock.autoAdvance = false
        rule.setContent { glow = rememberRestingGlow(enabled = enabled, reducedMotion = reducedMotion, wake = wake) }
    }

    private fun at(millis: Long): Float {
        rule.mainClock.advanceTimeBy(millis)
        return glow.value
    }

    @Test
    fun the_glow_breathes_when_the_firefly_appears() {
        show()

        val early = at(300)
        val later = at(900)

        assertNotEquals(early, later)
    }

    @Test
    fun after_a_few_seconds_the_glow_holds_still() {
        show()
        at(12_000)

        val still = listOf(at(0), at(500), at(1_300), at(2_700))

        assertEquals(1, still.toSet().size)
    }

    @Test
    fun a_touch_makes_the_glow_breathe_again() {
        show()
        val still = at(12_000)

        rule.runOnIdle { wake++ }
        rule.waitForIdle()
        val again = listOf(at(400), at(900))

        assertNotEquals(listOf(still, still), again)
    }

    @Test
    fun with_reduced_motion_the_glow_never_moves() {
        show(reducedMotion = true)

        val values = listOf(at(0), at(300), at(1_300))

        assertEquals(1, values.toSet().size)
    }
}
