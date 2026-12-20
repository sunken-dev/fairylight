package fairylight.sunken.dev.ui.team

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Test

class ChatPopupPositionTest {
    private val window = IntSize(400, 900)
    private val popup = IntSize(200, 50)

    private fun position(anchor: IntRect, atEnd: Boolean = false, top: Int = 0) = popupPosition(anchor, popup, window, gap = 8, top = top, atEnd = atEnd)

    @Test
    fun the_popup_sits_just_above_the_message_at_its_start() {
        assertEquals(IntOffset(100, 442), position(IntRect(100, 500, 300, 560)))
    }

    @Test
    fun for_an_own_message_it_lines_up_with_the_messages_end() {
        assertEquals(IntOffset(150, 442), position(IntRect(100, 500, 350, 560), atEnd = true))
    }

    @Test
    fun without_room_above_it_goes_below_the_message() {
        assertEquals(IntOffset(100, 168), position(IntRect(100, 100, 300, 160), top = 80))
    }

    /** A phone held sideways: the popup beside the message stays in its row, clear of the messages above and below. */
    @Test
    fun with_room_beside_an_own_message_it_sits_before_it_in_its_row() {
        val wide = IntSize(900, 400)
        assertEquals(IntOffset(392, 205), popupPosition(IntRect(600, 200, 850, 260), popup, wide, gap = 8, top = 0, atEnd = true))
    }

    @Test
    fun with_room_beside_a_message_of_another_it_sits_after_it_in_its_row() {
        val wide = IntSize(900, 400)
        assertEquals(IntOffset(208, 205), popupPosition(IntRect(16, 200, 200, 260), popup, wide, gap = 8, top = 0, atEnd = false))
    }

    @Test
    fun beside_a_message_half_under_the_status_bar_it_stays_below_the_bar() {
        val wide = IntSize(900, 400)
        assertEquals(IntOffset(208, 30), popupPosition(IntRect(16, -20, 200, 40), popup, wide, gap = 8, top = 30, atEnd = false))
    }

    @Test
    fun it_never_leaves_the_window() {
        assertEquals(IntOffset(200, 850), position(IntRect(300, 20, 390, 890)))
        assertEquals(IntOffset(0, 442), position(IntRect(-50, 500, 120, 560), atEnd = true))
    }
}
