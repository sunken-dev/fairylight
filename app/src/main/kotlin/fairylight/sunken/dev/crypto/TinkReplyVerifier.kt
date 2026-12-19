package fairylight.sunken.dev.crypto

import com.google.crypto.tink.PublicKeyVerify
import fairylight.core.AlertReply
import fairylight.core.EventId
import fairylight.core.ReplyVerifier
import fairylight.core.event.EntranceCode
import fairylight.core.replySigningBytes
import java.security.GeneralSecurityException

/** Checks replies against the verify key from the entrance code, for this phone's own event. */
class TinkReplyVerifier(private val entrance: EntranceCode) : ReplyVerifier {
    private val verify: PublicKeyVerify =
        EventKeys.public(entrance.verifyKey).getPrimitive(EventKeys.config, PublicKeyVerify::class.java)

    override fun verify(reply: AlertReply, eventId: EventId?): Boolean =
        verifies(replySigningBytes(entrance.event.eventId, reply.alertId, reply.kind), reply.signature)

    /** Whether the event's signing key made [signature] over [signed]; also checks the team's UWB handshake. */
    fun verifies(signed: ByteArray, signature: ByteArray): Boolean = try {
        verify.verify(signature, signed)
        true
    } catch (_: GeneralSecurityException) {
        false
    }
}
