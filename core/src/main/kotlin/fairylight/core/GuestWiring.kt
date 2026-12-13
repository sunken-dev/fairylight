package fairylight.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Feeds [tracker] from [node] for as long as this scope lives: replies, peer count and a
 * periodic tick for the fallback timers. Subscribes immediately so no reply is missed.
 */
fun CoroutineScope.followNode(tracker: GuestAlertTracker, node: MeshNode, tickMillis: Long = 1_000) {
    launch(start = CoroutineStart.UNDISPATCHED) { node.delivered.collect(tracker::onReceived) }
    launch(start = CoroutineStart.UNDISPATCHED) { node.peers.collect { tracker.onPeersChanged(it.size) } }
    launch {
        while (isActive) {
            delay(tickMillis)
            tracker.tick()
        }
    }
}
