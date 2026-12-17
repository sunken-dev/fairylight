package fairylight.sunken.dev.ui.common

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

/** Runs [action] each time the lifecycle reaches STARTED and every [periodMillis] after; nothing runs while it is stopped. */
suspend fun Lifecycle.everyWhileStarted(periodMillis: Long, action: () -> Unit) {
    repeatOnLifecycle(Lifecycle.State.STARTED) {
        while (true) {
            action()
            delay(periodMillis)
        }
    }
}
