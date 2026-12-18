package fairylight.core.find

import fairylight.core.EventId
import fairylight.core.MessageId
import fairylight.core.ble.SyncProtocol
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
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
    fun a_pull_request_is_no_uwb_request() {
        val pull = SyncProtocol.request(listOf(MessageId(1), MessageId(2)), salt = 3)
        assertNull(UwbHandshake.parseRequest(pull))
        assertNotEquals(SyncProtocol.FORMAT, UwbHandshake.FORMAT)
    }
}
