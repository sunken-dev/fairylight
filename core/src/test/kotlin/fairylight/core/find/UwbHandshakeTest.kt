package fairylight.core.find

import fairylight.core.EventId
import fairylight.core.MessageId
import fairylight.core.ble.SyncProtocol
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UwbHandshakeTest {
    private val request = UwbRequest(
        alertId = MessageId(0x0102030405060708L),
        controllerAddress = byteArrayOf(1, 2),
        channel = 9,
        preambleIndex = 11,
        sessionId = 0x7A8B9CAD,
        sessionKey = ByteArray(8) { (it + 20).toByte() },
        signature = ByteArray(64) { (it + 100).toByte() },
    )
    private val answers = listOf(UwbAnswer.Accepted(byteArrayOf(5, 6)), UwbAnswer.Busy, UwbAnswer.Refused)

    @Test
    fun a_request_and_each_answer_round_trip() {
        assertEquals(request, UwbHandshake.parseRequest(UwbHandshake.request(request)))
        answers.forEach { assertEquals(it, UwbHandshake.parseAnswer(UwbHandshake.answer(it))) }
    }

    @Test
    fun malformed_bytes_are_null_never_a_throw() {
        val requestBytes = UwbHandshake.request(request)
        for (size in requestBytes.indices) assertNull(UwbHandshake.parseRequest(requestBytes.copyOf(size)))
        assertNull(UwbHandshake.parseRequest(requestBytes + 0))
        answers.map(UwbHandshake::answer).forEach { bytes ->
            for (size in bytes.indices) assertNull(UwbHandshake.parseAnswer(bytes.copyOf(size)))
            assertNull(UwbHandshake.parseAnswer(bytes + 0))
        }
        assertNull(UwbHandshake.parseAnswer(byteArrayOf(UwbHandshake.FORMAT, 4)))
        assertNull(UwbHandshake.parseRequest(requestBytes.also { it[0] = 0 }))
    }

    @Test
    fun the_signed_bytes_name_the_event_and_every_field_but_the_signature() {
        val event = EventId(7)
        val base = UwbHandshake.signingBytes(event, request)
        assertTrue(base.decodeToString().startsWith("fairylight-uwb-1"))
        val changed = listOf(
            UwbHandshake.signingBytes(EventId(8), request),
            UwbHandshake.signingBytes(event, request.copy(alertId = MessageId(1))),
            UwbHandshake.signingBytes(event, request.copy(controllerAddress = byteArrayOf(1, 3))),
            UwbHandshake.signingBytes(event, request.copy(channel = 5)),
            UwbHandshake.signingBytes(event, request.copy(preambleIndex = 12)),
            UwbHandshake.signingBytes(event, request.copy(sessionId = 1)),
            UwbHandshake.signingBytes(event, request.copy(sessionKey = ByteArray(8))),
        )
        changed.forEach { assertFalse(base.contentEquals(it)) }
        assertContentEquals(base, UwbHandshake.signingBytes(event, request.copy(signature = ByteArray(64))))
    }

    @Test
    fun the_largest_valid_values_round_trip() {
        val largest = UwbRequest(
            alertId = MessageId(Long.MAX_VALUE),
            controllerAddress = ByteArray(255) { it.toByte() },
            channel = 255,
            preambleIndex = 255,
            sessionId = Int.MIN_VALUE,
            sessionKey = ByteArray(255) { (255 - it).toByte() },
            signature = ByteArray(255) { 7 },
        )
        val accepted = UwbAnswer.Accepted(ByteArray(255) { 9 })

        assertEquals(largest, UwbHandshake.parseRequest(UwbHandshake.request(largest)))
        assertEquals(accepted, UwbHandshake.parseAnswer(UwbHandshake.answer(accepted)))
        // Label, event, alert, address, channel and preamble, session id, key.
        assertEquals(16 + 4 + 8 + 1 + 255 + 2 + 4 + 1 + 255, UwbHandshake.signingBytes(EventId(1), largest).size)
    }

    @Test
    fun out_of_range_fields_are_rejected_by_every_encoder_never_cut_short() {
        val outOfRange = listOf(
            request.copy(channel = 256),
            request.copy(channel = -1),
            request.copy(preambleIndex = 256),
            request.copy(preambleIndex = -1),
            request.copy(controllerAddress = ByteArray(256)),
            request.copy(sessionKey = ByteArray(256)),
        )
        for (bad in outOfRange) {
            assertFailsWith<IllegalArgumentException> { UwbHandshake.request(bad) }
            assertFailsWith<IllegalArgumentException> { UwbHandshake.signingBytes(EventId(1), bad) }
        }
        assertFailsWith<IllegalArgumentException> { UwbHandshake.request(request.copy(signature = ByteArray(256))) }
        assertFailsWith<IllegalArgumentException> { UwbHandshake.answer(UwbAnswer.Accepted(ByteArray(256))) }
    }

    @Test
    fun each_answer_is_parsed_from_its_exact_bytes() {
        val format = UwbHandshake.FORMAT
        assertEquals(UwbAnswer.Busy, UwbHandshake.parseAnswer(byteArrayOf(format, 2)))
        assertEquals(UwbAnswer.Refused, UwbHandshake.parseAnswer(byteArrayOf(format, 3)))
        assertEquals(UwbAnswer.Accepted(byteArrayOf(5, 6)), UwbHandshake.parseAnswer(byteArrayOf(format, 1, 2, 5, 6)))
        assertEquals(UwbAnswer.Accepted(ByteArray(0)), UwbHandshake.parseAnswer(byteArrayOf(format, 1, 0)))
        assertNull(UwbHandshake.parseAnswer(byteArrayOf(format, 2, 0)))
        assertNull(UwbHandshake.parseAnswer(byteArrayOf(format, 3, 0)))
        assertNull(UwbHandshake.parseAnswer(byteArrayOf(format, 1, 3, 5, 6)))
        assertNull(UwbHandshake.parseAnswer(byteArrayOf(format, 0)))
        assertNull(UwbHandshake.parseAnswer(byteArrayOf(0, 2)))
        assertNull(UwbHandshake.parseAnswer(ByteArray(0)))
    }

    @Test
    fun a_pull_request_is_no_uwb_request() {
        val pull = SyncProtocol.request(listOf(MessageId(1), MessageId(2)), salt = 3)
        assertNull(UwbHandshake.parseRequest(pull))
        assertNotEquals(SyncProtocol.FORMAT, UwbHandshake.FORMAT)
    }
}
