package fairylight.sunken.dev.ui.common

import org.junit.Assert.assertEquals
import org.junit.Test

class KeyboardLiftTest {
    @Test
    fun only_what_the_keyboard_would_cover_rises_and_only_as_far_as_needed() {
        assertEquals(0f, keyboardLift(bottom = 1_900f, windowHeight = 2_000f, imeHeight = 0f, gap = 20f), 0f)
        assertEquals(0f, keyboardLift(bottom = 800f, windowHeight = 2_000f, imeHeight = 900f, gap = 20f), 0f)
        assertEquals(820f, keyboardLift(bottom = 1_900f, windowHeight = 2_000f, imeHeight = 900f, gap = 20f), 0f)
    }
}
