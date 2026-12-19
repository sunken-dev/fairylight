package fairylight.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn

/**
 * Several radios presented to a [MeshNode] as one. A neighbour heard on more than
 * one radio is a single peer; a transmission goes out on every radio and only fails when
 * every radio failed.
 */
class CombinedRadio(private val radios: List<Radio>, scope: CoroutineScope) : Radio {
    override val peers: StateFlow<Set<PeerId>> =
        combine(radios.map { it.peers }) { sets -> sets.flatMapTo(HashSet()) { it } }
            .stateIn(scope, SharingStarted.Eagerly, radios.flatMapTo(HashSet()) { it.peers.value })

    override val incoming: Flow<Received> = radios.map { it.incoming }.merge()

    override suspend fun broadcast(envelope: Envelope) {
        var failure: Exception? = null
        var succeeded = false
        for (radio in radios) {
            try {
                radio.broadcast(envelope)
                succeeded = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failure = e
            }
        }
        if (!succeeded) failure?.let { throw it }
    }
}
