package fairylight.sunken.dev.event

import com.google.crypto.tink.Aead
import fairylight.core.Envelope
import fairylight.core.EventId
import fairylight.core.GuestAlert
import fairylight.core.HeldMessage
import fairylight.core.MessageId
import fairylight.core.PeerId
import fairylight.core.TeamPayload
import fairylight.core.ZoneId
import fairylight.sunken.dev.newTestAead
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MessageStoreTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val file get() = tmp.root.resolve("messages")
    private val party = EventId(7)
    private val key = newTestAead()
    private var now = 1_000_000L

    private fun store(aead: Aead? = key) = MessageStore(file, lazyOf(aead)) { now }

    private val alert = HeldMessage(Envelope(MessageId(1), party, PeerId(3), hops = 2, ageMillis = 5_000, GuestAlert(ZoneId(1))), own = false)
    private val report = HeldMessage(Envelope(MessageId(-2), party, PeerId(4), hops = 0, ageMillis = 0, TeamPayload(1, byteArrayOf(1, 2, 3))), own = true)

    @Test
    fun messages_come_back_in_order_and_older_by_the_time_the_app_was_stopped() {
        store().save(party, listOf(alert, report))
        now += 60_000

        val kept = store().load()!!

        assertEquals(party, kept.event)
        assertEquals(listOf(alert, report).map { it.copy(envelope = it.envelope.copy(ageMillis = it.envelope.ageMillis + 60_000)) }, kept.messages)
    }

    @Test
    fun a_clock_set_back_meanwhile_makes_no_message_younger() {
        store().save(party, listOf(alert))
        now -= 60_000

        assertEquals(listOf(alert), store().load()!!.messages)
    }

    @Test
    fun a_file_that_cannot_be_decrypted_is_deleted() {
        store().save(party, listOf(alert))

        assertNull(store(newTestAead()).load())
        assertFalse(file.exists())
    }

    @Test
    fun a_file_cut_short_inside_is_deleted() {
        file.writeBytes(key.encrypt(byteArrayOf(0, 0), "fairylight-messages".encodeToByteArray()))

        assertNull(store().load())
        assertFalse(file.exists())
    }

    @Test
    fun without_a_key_nothing_is_written() {
        assertTrue(store(null).save(party, listOf(alert)))

        assertFalse(file.exists())
    }

    @Test
    fun a_failed_write_keeps_what_was_there() {
        store().save(party, listOf(alert))
        val blocked = tmp.root.resolve("messages.tmp").apply { mkdir() }

        val written = store().save(party, listOf(alert, report))
        blocked.delete()

        assertFalse(written)
        assertEquals(listOf(alert), store().load()!!.messages)
    }

    @Test
    fun clearing_leaves_nothing() {
        store().save(party, listOf(alert))

        store().clear()

        assertNull(store().load())
        assertEquals(emptyList<String>(), tmp.root.list()!!.toList())
    }
}
