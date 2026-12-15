package fairylight.sunken.dev

/** A request to show [target]; [sequence] grows with every tap, so repeated taps are each handled. */
data class OpenRequest(val target: OpenTarget, val sequence: Long)
