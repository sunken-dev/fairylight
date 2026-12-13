package fairylight.sunken.dev.ui.guest

import androidx.compose.ui.graphics.luminance
import fairylight.sunken.dev.ui.theme.Glow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BulbLookTest {
    @Test
    fun resting_light_is_the_brand_glow() {
        val look = bulbLook(progress = 0f, pulse = 0.5f)
        assertEquals(Glow, look.color)
    }

    @Test
    fun holding_makes_it_brighter_wider_and_whiter_until_active() {
        val steps = (0..10).map { bulbLook(progress = it / 10f, pulse = 0.5f) }
        steps.zipWithNext().forEach { (a, b) ->
            assertTrue("brighter", b.glowAlpha >= a.glowAlpha)
            assertTrue("wider", b.glowRadius > a.glowRadius)
            assertTrue("whiter", b.color.luminance() > a.color.luminance())
        }
        assertEquals(1f, steps.last().glowAlpha, 0.001f)
    }

    @Test
    fun pulse_only_matters_while_resting() {
        assertTrue(bulbLook(0f, pulse = 1f).glowAlpha > bulbLook(0f, pulse = 0f).glowAlpha)
        assertEquals(bulbLook(1f, pulse = 0f), bulbLook(1f, pulse = 1f))
    }
}
