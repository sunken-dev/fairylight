package fairylight.sunken.dev.crypto

import com.google.crypto.tink.PublicKeySign
import fairylight.core.AlertReply
import fairylight.core.EventId
import fairylight.core.MessageId
import fairylight.core.ReplyKind
import fairylight.core.event.TeamCode
import fairylight.core.find.UwbHandshake
import fairylight.core.find.UwbRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplySignatureTest {
    private val team = EventKeys.newEvent(eventInfo())
    private val signer = TinkReplySigner(team)
    private val verifier = TinkReplyVerifier(EventKeys.entranceFor(team))
    private val alert = MessageId(42)

    @Test
    fun signature_is_raw_64_bytes_and_verifies() {
        val sig = signer.sign(alert, ReplyKind.RECEIVED)
        assertEquals(64, sig.size)
        assertTrue(verifier.verify(AlertReply(alert, ReplyKind.RECEIVED, sig), null))
    }

    @Test
    fun signature_for_other_alert_or_kind_fails() {
        val sig = signer.sign(alert, ReplyKind.RECEIVED)
        assertFalse(verifier.verify(AlertReply(MessageId(43), ReplyKind.RECEIVED, sig), null))
        assertFalse(verifier.verify(AlertReply(alert, ReplyKind.COMING, sig), null))
    }

    @Test
    fun claimed_event_id_is_ignored() {
        val sig = signer.sign(alert, ReplyKind.COMING)
        assertTrue(verifier.verify(AlertReply(alert, ReplyKind.COMING, sig), EventId(999)))
    }

    @Test
    fun signature_from_another_event_fails() {
        val other = TinkReplySigner(EventKeys.newEvent(eventInfo(id = 8)))
        assertFalse(verifier.verify(AlertReply(alert, ReplyKind.COMING, other.sign(alert, ReplyKind.COMING)), null))
    }

    @Test
    fun tampered_or_truncated_signature_fails() {
        val sig = signer.sign(alert, ReplyKind.COMING)
        val tampered = sig.copyOf().also { it[10] = (it[10] + 1).toByte() }
        assertFalse(verifier.verify(AlertReply(alert, ReplyKind.COMING, tampered), null))
        assertFalse(verifier.verify(AlertReply(alert, ReplyKind.COMING, sig.copyOf(10)), null))
        assertFalse(verifier.verify(AlertReply(alert, ReplyKind.COMING, ByteArray(0)), null))
    }

    @Test
    fun a_uwb_request_signed_with_the_event_key_verifies_and_one_of_another_event_does_not() {
        val request = UwbRequest(alert, byteArrayOf(1, 2), 9, 11, 5, ByteArray(8), signature = ByteArray(0))
        val signed = UwbHandshake.signingBytes(team.event.eventId, request)
        fun signedBy(code: TeamCode) = EventKeys.secret(code.signingKey).getPrimitive(EventKeys.config, PublicKeySign::class.java).sign(signed)

        assertTrue(verifier.verifies(signed, signedBy(team)))
        assertFalse(verifier.verifies(signed, signedBy(EventKeys.newEvent(eventInfo(id = 8)))))
        assertFalse(verifier.verifies(signed, ByteArray(0)))
    }

    @Test
    fun the_team_phone_signs_a_uwb_request_that_the_guest_phone_verifies() {
        val request = UwbRequest(alert, byteArrayOf(1, 2), 9, 11, 5, ByteArray(8), signature = ByteArray(0))

        val signature = signer.sign(request)

        assertTrue(verifier.verifies(UwbHandshake.signingBytes(team.event.eventId, request), signature))
        assertFalse(verifier.verifies(UwbHandshake.signingBytes(EventId(8), request), signature))
        assertFalse(verifier.verifies(UwbHandshake.signingBytes(team.event.eventId, request.copy(sessionId = 6)), signature))
    }

    @Test
    fun older_team_version_still_signs_valid_replies() {
        val v2 = EventKeys.nextTeamVersion(team)
        val sig = TinkReplySigner(v2).sign(alert, ReplyKind.COMING)
        assertTrue(verifier.verify(AlertReply(alert, ReplyKind.COMING, sig), null))
    }
}
