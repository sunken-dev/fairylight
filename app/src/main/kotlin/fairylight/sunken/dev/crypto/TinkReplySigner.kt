package fairylight.sunken.dev.crypto

import com.google.crypto.tink.PublicKeySign
import fairylight.core.MessageId
import fairylight.core.ReplyKind
import fairylight.core.event.TeamCode
import fairylight.core.find.UwbHandshake
import fairylight.core.find.UwbRequest
import fairylight.core.replySigningBytes

/** Signs replies to guest alerts with the event's signing key (team phones only). */
class TinkReplySigner(private val team: TeamCode) {
    private val sign: PublicKeySign =
        EventKeys.secret(team.signingKey).getPrimitive(EventKeys.config, PublicKeySign::class.java)

    fun sign(alertId: MessageId, kind: ReplyKind): ByteArray = sign.sign(replySigningBytes(team.event.eventId, alertId, kind))

    /** The event key's signature over a UWB handshake [request], which the guest's phone checks ([UwbHandshake.signingBytes]). */
    fun sign(request: UwbRequest): ByteArray = sign.sign(UwbHandshake.signingBytes(team.event.eventId, request))
}
