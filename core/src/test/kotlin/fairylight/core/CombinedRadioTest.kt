package fairylight.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

@OptIn(ExperimentalCoroutinesApi::class)
class CombinedRadioTest {
    private val clock = FakeClock()

    private class FakeRadio(private val fails: Boolean = false) : Radio {
        override val peers = MutableStateFlow<Set<PeerId>>(emptySet())
        val heard = MutableSharedFlow<Received>(extraBufferCapacity = 16)
        val sent = mutableListOf<Envelope>()
        override val incoming: Flow<Received> = heard

        override suspend fun broadcast(envelope: Envelope) {
            sent += envelope
            if (fails) throw IllegalStateException("radio off")
        }
    }

    private fun TestScope.combined(vararg radios: Radio) = CombinedRadio(radios.toList(), backgroundScope)

    @Test
    fun peers_are_the_union_without_duplicates() = runTest {
        val a = FakeRadio()
        val b = FakeRadio()
        val radio = combined(a, b)
        a.peers.value = setOf(PeerId(1), PeerId(2))
        b.peers.value = setOf(PeerId(2), PeerId(3))
        runCurrent()

        assertEquals(setOf(PeerId(1), PeerId(2), PeerId(3)), radio.peers.value)

        a.peers.value = emptySet()
        runCurrent()

        assertEquals(setOf(PeerId(2), PeerId(3)), radio.peers.value)
    }

    @Test
    fun peers_start_with_the_radios_current_peers() = runTest {
        val a = FakeRadio().apply { peers.value = setOf(PeerId(1)) }
        val b = FakeRadio().apply { peers.value = setOf(PeerId(2)) }

        val radio = combined(a, b)

        assertEquals(setOf(PeerId(1), PeerId(2)), radio.peers.value)
    }

    @Test
    fun incoming_merges_both_radios() = runTest {
        val a = FakeRadio()
        val b = FakeRadio()
        val radio = combined(a, b)
        val got = mutableListOf<Received>()
        backgroundScope.launch { radio.incoming.collect { got += it } }
        runCurrent()

        val one = Received(alert(), PeerId(7))
        val two = Received(alert(), PeerId(8))
        a.heard.emit(one)
        b.heard.emit(two)
        runCurrent()

        assertEquals(listOf(one, two), got)
    }

    @Test
    fun broadcast_reaches_every_radio_even_when_one_throws() = runTest {
        val broken = FakeRadio(fails = true)
        val working = FakeRadio()
        val radio = combined(broken, working)
        val envelope = alert()

        radio.broadcast(envelope)

        assertEquals(listOf(envelope), broken.sent)
        assertEquals(listOf(envelope), working.sent)
    }

    @Test
    fun broadcast_throws_only_when_all_radios_throw() = runTest {
        val first = FakeRadio(fails = true)
        val second = FakeRadio(fails = true)
        val radio = combined(first, second)

        assertFailsWith<IllegalStateException> { radio.broadcast(alert()) }
        assertEquals(1, first.sent.size)
        assertEquals(1, second.sent.size)
    }

    @Test
    fun a_mesh_node_on_a_combined_radio_delivers_from_either() = runTest {
        val airA = InMemoryAir()
        val airB = InMemoryAir()
        val own = CombinedRadio(listOf(airA.radioFor(PeerId(1)), airB.radioFor(PeerId(1))), backgroundScope)
        val node = MeshNode(PeerId(1), own, MeshStore(clock), backgroundScope)
        val viaA = backgroundScope.node(airA, 2)
        val viaB = backgroundScope.node(airB, 3)
        airA.link(PeerId(1), PeerId(2))
        airB.link(PeerId(1), PeerId(3))
        val got = mutableListOf<Envelope>()
        backgroundScope.launch { node.delivered.collect { got += it } }
        runCurrent()

        val first = viaA.send(GuestAlert(zone = null), null)
        val second = viaB.send(GuestAlert(zone = null), null)
        runCurrent()

        assertEquals(setOf(first.id, second.id), got.map { it.id }.toSet())
        assertEquals(setOf(PeerId(2), PeerId(3)), node.peers.value)
    }

    private fun CoroutineScope.node(air: InMemoryAir, id: Int) =
        MeshNode(PeerId(id), air.radioFor(PeerId(id)), MeshStore(clock), this)
}
