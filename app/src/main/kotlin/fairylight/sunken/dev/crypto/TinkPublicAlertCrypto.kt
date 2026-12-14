package fairylight.sunken.dev.crypto

import com.google.crypto.tink.PublicKeySign
import com.google.crypto.tink.PublicKeyVerify
import fairylight.core.Envelope
import fairylight.core.MessageId
import fairylight.core.PublicAlert
import fairylight.core.PublicAlertWithdrawal
import fairylight.core.event.EntranceCode
import fairylight.core.event.TeamCode
import fairylight.core.publicAlertSigningBytes
import fairylight.core.publicAlertWithdrawalSigningBytes
import java.security.GeneralSecurityException

/** Signs public alerts with the event signing key (team phones only). */
class TinkPublicAlertSigner(private val team: TeamCode) {
    private val sign: PublicKeySign = EventKeys.secret(team.signingKey).getPrimitive(EventKeys.config, PublicKeySign::class.java)

    fun sign(id: MessageId, atWall: Long, text: String): ByteArray =
        sign.sign(publicAlertSigningBytes(team.event.eventId, id, atWall, text))

    fun signWithdrawal(alertId: MessageId): ByteArray = sign.sign(publicAlertWithdrawalSigningBytes(team.event.eventId, alertId))
}

/** Checks public alerts against the verify key of the entrance code, for this phone's own event. */
class TinkPublicAlertVerifier(private val entrance: EntranceCode) {
    private val verify: PublicKeyVerify = EventKeys.public(entrance.verifyKey).getPrimitive(EventKeys.config, PublicKeyVerify::class.java)

    fun verify(env: Envelope, alert: PublicAlert): Boolean = try {
        verify.verify(alert.signature, publicAlertSigningBytes(entrance.event.eventId, env.id, alert.atWall, alert.text))
        true
    } catch (_: GeneralSecurityException) {
        false
    }

    fun verifyWithdrawal(withdrawal: PublicAlertWithdrawal): Boolean = try {
        verify.verify(withdrawal.signature, publicAlertWithdrawalSigningBytes(entrance.event.eventId, withdrawal.alertId))
        true
    } catch (_: GeneralSecurityException) {
        false
    }
}
