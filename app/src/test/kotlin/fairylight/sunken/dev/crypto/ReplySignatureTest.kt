package fairylight.sunken.dev.crypto

import fairylight.core.AlertReply
import fairylight.core.EventId
import fairylight.core.MessageId
import fairylight.core.ReplyKind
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
    fun older_team_version_still_signs_valid_replies() {
        val v2 = EventKeys.nextTeamVersion(team)
        val sig = TinkReplySigner(v2).sign(alert, ReplyKind.COMING)
        assertTrue(verifier.verify(AlertReply(alert, ReplyKind.COMING, sig), null))
    }
}
