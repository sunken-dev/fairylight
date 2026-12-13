package fairylight.core

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * A simulated shared medium. Radios only hear peers they are linked to, and like real
 * radios they drop what arrives while their inbox is full. Used by practice mode and by
 * tests; nothing here touches real hardware.
 */
class InMemoryAir {
    private val radios = HashMap<PeerId, AirRadio>()

    @Synchronized
    fun radioFor(peer: PeerId): Radio = radios.getOrPut(peer) { AirRadio(peer) }

    @Synchronized
    fun link(a: PeerId, b: PeerId) {
        require(a != b) { "A radio cannot link to itself" }
        radio(a).neighbours.update { it + b }
        radio(b).neighbours.update { it + a }
    }

    @Synchronized
    fun unlink(a: PeerId, b: PeerId) {
        radio(a).neighbours.update { it - b }
        radio(b).neighbours.update { it - a }
    }

    private fun radio(peer: PeerId): AirRadio = radioFor(peer) as AirRadio

    private inner class AirRadio(private val self: PeerId) : Radio {
        val neighbours = MutableStateFlow<Set<PeerId>>(emptySet())
        private val inbox = MutableSharedFlow<Received>(extraBufferCapacity = INBOX_CAPACITY)

        override val peers: StateFlow<Set<PeerId>> = neighbours.asStateFlow()
        override val incoming: Flow<Received> = inbox.asSharedFlow()

        override suspend fun broadcast(envelope: Envelope) {
            val targets = synchronized(this@InMemoryAir) { neighbours.value.map(::radio) }
            targets.forEach { it.inbox.tryEmit(Received(envelope, from = self)) }
        }
    }

    private companion object {
        const val INBOX_CAPACITY = 256
    }
}
