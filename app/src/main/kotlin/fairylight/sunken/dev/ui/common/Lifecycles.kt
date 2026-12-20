package fairylight.sunken.dev.ui.common

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

/**
 * Runs [action] every [periodMillis] while the lifecycle is STARTED, the first time one period after
 * it gets there; nothing runs while it is stopped.
 */
suspend fun Lifecycle.everyWhileStarted(periodMillis: Long, action: () -> Unit) {
    repeatOnLifecycle(Lifecycle.State.STARTED) {
        while (true) {
            delay(periodMillis)
            action()
        }
    }
}
