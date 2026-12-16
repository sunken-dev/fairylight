package fairylight.sunken.dev.guest

import fairylight.core.EventId
import fairylight.core.GuestCancel
import fairylight.core.MessageId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SentCancelStoreTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun store() = SentCancelStore(tmp.root.resolve("sent-cancels"))
    private val cancels = listOf(GuestCancel(MessageId(-3), ByteArray(16) { (-it).toByte() }), GuestCancel(MessageId(9), ByteArray(16) { it.toByte() }))

    @Test
    fun taken_back_calls_are_kept_for_their_event_only() {
        store().save(EventId(5), cancels)
        assertEquals(cancels, store().load(EventId(5)))
        assertTrue(store().load(EventId(6)).isEmpty())
        store().clear()
        assertTrue(store().load(EventId(5)).isEmpty())
    }

    @Test
    fun a_damaged_file_is_ignored() {
        tmp.root.resolve("sent-cancels").writeText("5;zz;nothex")
        assertTrue(store().load(EventId(5)).isEmpty())
    }
}
