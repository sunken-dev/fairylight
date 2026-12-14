package fairylight.sunken.dev.ui.guest

import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BulbLookTest {
    @Test
    fun resting_body_is_greyed_out_with_hardly_any_glow() {
        val look = bulbLook(progress = 0f, pulse = 1f)
        assertEquals(UnlitBody, look.color)
        assertTrue(look.glowAlpha <= 0.25f)
        assertEquals(0f, look.rays, 0f)
    }

    @Test
    fun holding_makes_it_whiter_brighter_and_wider_until_active() {
        val steps = (0..10).map { bulbLook(progress = it / 10f, pulse = 0.5f) }
        steps.zipWithNext().forEach { (a, b) ->
            assertTrue("brighter", b.glowAlpha > a.glowAlpha)
            assertTrue("wider", b.glowRadius > a.glowRadius)
            assertTrue("whiter", b.color.luminance() > a.color.luminance())
            assertTrue("rays", b.rays > a.rays)
        }
        assertEquals(1f, steps.last().glowAlpha, 0.001f)
        assertEquals(1f, steps.last().rays, 0.001f)
        assertTrue(steps.last().color.luminance() > 0.9f)
    }

    @Test
    fun the_light_answers_quickly_and_the_wings_move_from_the_first_touch() {
        assertTrue("well lit after a fifth of the hold", bulbLook(0.2f, pulse = 0f).rays >= 0.4f)
        assertTrue(wingFlapDegrees(0.01f) >= 8f)
    }

    @Test
    fun pulse_only_matters_while_resting() {
        assertTrue(bulbLook(0f, pulse = 1f).glowAlpha > bulbLook(0f, pulse = 0f).glowAlpha)
        assertEquals(bulbLook(1f, pulse = 0f), bulbLook(1f, pulse = 1f))
    }

    @Test
    fun wing_stroke_is_smooth_and_beats_down_faster_than_up() {
        val samples = (0..1000).map { wingStroke(it / 1000f) }
        assertTrue(samples.all { it in -1f..1f })
        assertEquals(wingStroke(0f), wingStroke(1f), 0.001f)
        samples.zipWithNext().forEach { (a, b) -> assertTrue("no jumps", kotlin.math.abs(b - a) < 0.05f) }
        val lowest = samples.indexOf(samples.min())
        assertTrue("downstroke takes less than half the beat", lowest < 500)
    }

    @Test
    fun wings_only_flap_while_held_and_harder_the_longer() {
        assertEquals(0f, wingFlapDegrees(progress = 0f), 0f)
        val steps = (1..10).map { wingFlapDegrees(it / 10f) }
        steps.zipWithNext().forEach { (a, b) -> assertTrue(b > a) }
        assertTrue(steps.last() <= 25f)
    }
}
