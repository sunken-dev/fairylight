package fairylight.core.ble

import fairylight.core.MonotonicClock

/**
 * Android ignores apps that start scans too often and may throttle long-running scans
 * (plan: about 5 starts per 30 s, restart about every 25 min — to be confirmed on devices).
 */
class ScanThrottle(private val clock: MonotonicClock) {
    private val starts = ArrayDeque<Long>()

    @Synchronized
    fun mayStart(): Boolean {
        val now = clock.nowMillis()
        while (starts.isNotEmpty() && starts.first() <= now - MeshTiming.SCAN_WINDOW_MILLIS) starts.removeFirst()
        if (starts.size >= MeshTiming.SCAN_STARTS_PER_WINDOW) return false
        starts.addLast(now)
        return true
    }

    fun dueForRestart(startedAt: Long): Boolean = clock.nowMillis() - startedAt >= MeshTiming.SCAN_RESTART_MILLIS
}
