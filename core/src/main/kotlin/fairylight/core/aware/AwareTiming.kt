package fairylight.core.aware

/**
 * Wi-Fi Aware link timing and caps in one place. In a crowd every neighbour hears every presence,
 * so presence goes out on change and otherwise only every [PRESENCE_EVERY_MILLIS]; a neighbour
 * leaves after [NEIGHBOUR_TIMEOUT_MILLIS] without any frame, more than two missed presences. A
 * neighbour's new handle hears the presence at once and, until one gets through there, again every
 * [PRESENCE_RETRY_MILLIS].
 */
object AwareTiming {
    const val PRESENCE_EVERY_MILLIS = 25_000L
    const val NEIGHBOUR_TIMEOUT_MILLIS = 60_000L
    const val PRESENCE_RETRY_MILLIS = 5_000L
    const val SEND_ATTEMPTS = 3
    const val SEND_TIMEOUT_MILLIS = 5_000L
    const val TRANSFER_TIMEOUT_MILLIS = 30_000L
    const val MAX_RESPONSE_BYTES = 4_096
    const val MAX_PUSH_BYTES = 2_048
    const val QUEUE_MAX_FRAMES = 64
}
