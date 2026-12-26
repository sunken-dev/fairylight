package fairylight.sunken.dev.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fairylight.core.Body
import fairylight.core.Envelope
import fairylight.core.EventId
import fairylight.core.WristNumber
import fairylight.core.team.TeamMessage
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The event history while it is watched: rebuilt on [work] when messages arrive, at most every
 * [REBUILD_PAUSE_MILLIS], and each message opened (decrypted) only once until the phone's [keys]
 * change. Arriving messages are only noted, so the mesh never waits for this screen.
 */
class HistoryViewModel(
    private val held: () -> List<Envelope>,
    private val delivered: Flow<Envelope>,
    /** Changes when what this phone can open changes (team phone or not); everything is opened again then. */
    private val keys: Flow<Any?>,
    /** Messages of any other event are only passed on by this phone and marked so. */
    private val ownEvent: () -> EventId?,
    private val readTeam: (Body) -> TeamMessage?,
    private val readWrist: (WristNumber) -> String?,
    private val wallClock: () -> Long,
    private val work: CoroutineDispatcher = Dispatchers.Default,
    /** Team messages the event takes in; the others (e.g. missing persons while they are off) are no rows. */
    private val allowed: (TeamMessage) -> Boolean,
) : ViewModel() {
    private val opened = HashMap<Long, HistoryItem>()

    val items: StateFlow<List<HistoryItem>> = channelFlow {
        val changed = Channel<Unit>(Channel.CONFLATED)
        launch { delivered.collect { changed.trySend(Unit) } }
        launch {
            keys.collect {
                withContext(work) { synchronized(opened) { opened.clear() } }
                changed.trySend(Unit)
            }
        }
        for (change in changed) {
            send(withContext(work) { build() })
            delay(REBUILD_PAUSE_MILLIS)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private fun build(): List<HistoryItem> = synchronized(opened) {
        val now = wallClock()
        val current = held()
        opened.keys.retainAll(current.mapTo(HashSet()) { it.id.value })
        current.map { env ->
            val item = opened.getOrPut(env.id.value) { historyItemOf(env, ownEvent(), now, readTeam, readWrist) }
            item.copy(atWall = now - env.ageMillis)
        }.filter { item -> item.team?.let(allowed) != false }.sortedByDescending { it.atWall }.let(::withChatState)
    }

    private companion object {
        const val REBUILD_PAUSE_MILLIS = 500L
    }
}
