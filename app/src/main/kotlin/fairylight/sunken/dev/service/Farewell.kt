package fairylight.sunken.dev.service

/**
 * The goodbye a team phone sends when it leaves the event. Leaving itself is instant; the radio
 * and the event's stored messages stay for [GRACE_MILLIS] more, so the "left" status gets out.
 */
class Farewell(private val monoNow: () -> Long) {
    @Volatile private var until = 0L

    fun start() {
        until = monoNow() + GRACE_MILLIS
    }

    fun remainingMillis(): Long = (until - monoNow()).coerceAtLeast(0L)

    companion object {
        const val GRACE_MILLIS = 3_000L
    }
}
