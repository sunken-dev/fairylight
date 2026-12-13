package fairylight.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class ReplySigningBytesTest {
    private val base = replySigningBytes(EventId(1), MessageId(2), ReplyKind.RECEIVED)

    @Test
    fun layout_is_prefix_event_alert_kind() {
        assertEquals(17, base.size)
        assertEquals("FLR1", base.copyOf(4).decodeToString())
    }

    @Test
    fun every_field_changes_the_bytes() {
        assertFalse(base.contentEquals(replySigningBytes(EventId(9), MessageId(2), ReplyKind.RECEIVED)))
        assertFalse(base.contentEquals(replySigningBytes(EventId(1), MessageId(9), ReplyKind.RECEIVED)))
        assertFalse(base.contentEquals(replySigningBytes(EventId(1), MessageId(2), ReplyKind.COMING)))
    }
}
