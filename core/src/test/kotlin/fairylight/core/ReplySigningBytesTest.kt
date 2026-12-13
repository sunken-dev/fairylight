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
    fun known_vector() {
        val bytes = replySigningBytes(EventId(0x01020304), MessageId(0x05060708090A0B0C), ReplyKind.COMING)
        val expected = "FLR1".encodeToByteArray() + byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 2)
        kotlin.test.assertContentEquals(expected, bytes)
        assertEquals(1, replySigningBytes(EventId(0), MessageId(0), ReplyKind.RECEIVED).last().toInt())
    }

    @Test
    fun every_field_changes_the_bytes() {
        assertFalse(base.contentEquals(replySigningBytes(EventId(9), MessageId(2), ReplyKind.RECEIVED)))
        assertFalse(base.contentEquals(replySigningBytes(EventId(1), MessageId(9), ReplyKind.RECEIVED)))
        assertFalse(base.contentEquals(replySigningBytes(EventId(1), MessageId(2), ReplyKind.COMING)))
    }
}
