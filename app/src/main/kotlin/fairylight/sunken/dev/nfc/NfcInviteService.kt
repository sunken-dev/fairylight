package fairylight.sunken.dev.nfc

import android.nfc.cardemulation.HostApduService
import android.os.Bundle

/** The code the Event codes screen shows right now; null while it is closed, and then NFC readers get nothing. */
object NfcInvite {
    @Volatile var offered: String? = null
}

/**
 * Lets a phone held back to back read the event code on screen: this phone acts as an NFC tag
 * (host card emulation), as Android Beam no longer exists (removed in Android 10).
 */
class NfcInviteService : HostApduService() {
    private val tag = Type4Tag { NfcInvite.offered?.let(Ndef::invite) }

    override fun processCommandApdu(commandApdu: ByteArray, extras: Bundle?): ByteArray = tag.respond(commandApdu)

    override fun onDeactivated(reason: Int) = tag.reset()
}
