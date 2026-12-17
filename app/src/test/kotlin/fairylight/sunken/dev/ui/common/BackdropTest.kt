package fairylight.sunken.dev.ui.common

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Test

class BackdropTest {
    @Test
    fun the_glow_sits_at_the_top_centre_of_every_screen_and_grows_with_it() {
        val small = glowFor(Size(720f, 1_600f))
        val tablet = glowFor(Size(2_560f, 1_600f))

        assertEquals(Offset(360f, 0f), small.first)
        assertEquals(960f, small.second, 0.01f)
        assertEquals(Offset(1_280f, 0f), tablet.first)
        assertEquals(1_536f, tablet.second, 0.01f)
    }
}
