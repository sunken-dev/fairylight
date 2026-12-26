package fairylight.core.event

import java.util.Base64

/** The codes that set up a beacon. */
object BeaconCode {
    private const val PUBLIC_PREFIX = "FLB2:"
    private const val SECRET_PREFIX = "FLBS:"

    /**
     * The permanent code of a beacon, on its screen or printed on it: just its public keys, so a team
     * phone needs nothing else to set it up. Not secret: only the event's key makes a setup valid.
     */
    fun encode(keys: BeaconKeys): String = PUBLIC_PREFIX + encoder.encodeToString(keys.signKey + keys.sealKey)

    /** The beacon's keys, or null when [text] is no beacon code. */
    fun decode(text: String): BeaconKeys? {
        val bytes = payload(text, PUBLIC_PREFIX)?.takeIf { it.size == 2 * BeaconKeys.KEY_BYTES } ?: return null
        return BeaconKeys(bytes.copyOf(BeaconKeys.KEY_BYTES), bytes.copyOfRange(BeaconKeys.KEY_BYTES, bytes.size))
    }

    /** The code a team phone shows to make one other phone a beacon. Secret: whoever has it can speak as that beacon. */
    fun encodeSecret(beacon: Beacon): String =
        SECRET_PREFIX + encoder.encodeToString(beacon.keys.signPrivate + beacon.keys.sealPrivate + beacon.setup.encode())

    /** Null when [text] is no setup code; whether it is genuine is for its signatures to say. */
    fun decodeSecret(text: String): Beacon? {
        val bytes = payload(text, SECRET_PREFIX)?.takeIf { it.size > 2 * BeaconKeys.KEY_BYTES } ?: return null
        val setup = BeaconSetup.decode(bytes.copyOfRange(2 * BeaconKeys.KEY_BYTES, bytes.size)) ?: return null
        val keys = BeaconPrivateKeys(setup.beacon, bytes.copyOf(BeaconKeys.KEY_BYTES), bytes.copyOfRange(BeaconKeys.KEY_BYTES, 2 * BeaconKeys.KEY_BYTES))
        return Beacon(setup, keys)
    }

    private val encoder = Base64.getUrlEncoder().withoutPadding()

    private fun payload(text: String, prefix: String): ByteArray? {
        val trimmed = text.trim()
        if (!trimmed.startsWith(prefix)) return null
        return try {
            Base64.getUrlDecoder().decode(trimmed.removePrefix(prefix))
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
