package fairylight.core.aware

import fairylight.core.ble.MeshTiming

/** Wi-Fi Aware link timing and caps in one place. */
object AwareTiming {
    const val PRESENCE_EVERY_MILLIS = 10_000L
    const val NEIGHBOUR_TIMEOUT_MILLIS = MeshTiming.PEER_TIMEOUT_MILLIS
    const val SEND_ATTEMPTS = 3
    const val SEND_TIMEOUT_MILLIS = 5_000L
    const val TRANSFER_TIMEOUT_MILLIS = 30_000L
    const val MAX_RESPONSE_BYTES = 4_096
    const val MAX_PUSH_BYTES = 2_048
    const val QUEUE_MAX_FRAMES = 64
}
