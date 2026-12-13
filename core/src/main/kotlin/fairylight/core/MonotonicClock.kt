package fairylight.core

/** Milliseconds from a clock that never jumps (e.g. SystemClock.elapsedRealtime). */
fun interface MonotonicClock {
    fun nowMillis(): Long
}
