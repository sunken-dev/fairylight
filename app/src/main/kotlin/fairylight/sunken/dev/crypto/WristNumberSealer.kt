package fairylight.sunken.dev.crypto

import fairylight.core.MessageId

/** Turns a wrist number into bytes only the team can read, bound to one alert. */
fun interface WristNumberSealer {
    fun seal(alertId: MessageId, number: String): ByteArray
}
