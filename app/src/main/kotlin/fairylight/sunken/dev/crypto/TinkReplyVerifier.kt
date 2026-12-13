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

    override fun verify(reply: AlertReply, eventId: EventId?): Boolean = try {
        verify.verify(reply.signature, replySigningBytes(entrance.event.eventId, reply.alertId, reply.kind))
        true
    } catch (_: GeneralSecurityException) {
        false
    }
}
