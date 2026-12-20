package fairylight.sunken.dev.team

import android.content.Context
import android.os.PowerManager

/** Keeps the CPU running, screen off or not, for at most [timeoutMillis] or until closed. */
fun keepAwake(context: Context, timeoutMillis: Long): AutoCloseable {
    val lock = context.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "fairylight:mute")
    lock.setReferenceCounted(false)
    lock.acquire(timeoutMillis)
    return AutoCloseable { if (lock.isHeld) lock.release() }
}
