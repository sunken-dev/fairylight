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
    fun pulse_only_matters_while_resting() {
        assertTrue(bulbLook(0f, pulse = 1f).glowAlpha > bulbLook(0f, pulse = 0f).glowAlpha)
        assertEquals(bulbLook(1f, pulse = 0f), bulbLook(1f, pulse = 1f))
    }

    @Test
    fun wings_only_flap_while_held_and_harder_the_longer() {
        assertEquals(0f, wingFlapDegrees(progress = 0f), 0f)
        val steps = (1..10).map { wingFlapDegrees(it / 10f) }
        steps.zipWithNext().forEach { (a, b) -> assertTrue(b > a) }
        assertTrue(steps.last() <= 25f)
    }
}
