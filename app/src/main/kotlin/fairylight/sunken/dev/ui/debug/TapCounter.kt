package fairylight.sunken.dev.ui.debug

/** Seven quick taps (each within 3 s of the previous one) open the debug screen. */
class TapCounter(private val now: () -> Long, private val needed: Int = 7, private val idleResetMillis: Long = 3_000) {
    private var count = 0
    private var last = Long.MIN_VALUE

    fun tap(): Boolean {
        val time = now()
        count = if (last != Long.MIN_VALUE && time - last <= idleResetMillis) count + 1 else 1
        last = time
        if (count < needed) return false
        count = 0
        return true
    }
}
