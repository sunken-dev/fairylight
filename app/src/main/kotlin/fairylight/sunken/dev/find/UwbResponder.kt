package fairylight.sunken.dev.find

import fairylight.core.EventId
import fairylight.core.GuestAlertState
import fairylight.core.GuestPhase
import fairylight.core.MessageId
import fairylight.core.find.UwbAnswer
import fairylight.core.find.UwbHandshake
import fairylight.core.find.UwbRequest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The guest phone's side of finding by UWB. It answers a team phone's handshake only when the
 * event's key signed it ([verify] over [UwbHandshake.signingBytes]) and it names one of the
 * guest's [ownOpenCalls]; then this phone ranges as controlee with that one team phone and
 * answers "busy" to every other until the ranging stops: when the call ends, after
 * [MAX_QUIET_MILLIS] without a reading, after [MAX_RANGING_MILLIS], or when the team phone leaves.
 */
class UwbResponder(
    /** Null on phones without UWB: every request is refused. */
    private val port: UwbPort?,
    private val eventId: () -> EventId?,
    private val verify: (signingBytes: ByteArray, signature: ByteArray) -> Boolean,
    private val ownOpenCalls: Flow<Set<MessageId>>,
    private val scope: CoroutineScope,
) {
    private val lock = Mutex()
    private var session: Job? = null
    private val _beingFound = MutableStateFlow(false)

    /** True while a team phone ranges with this phone, for the guest's quiet line. */
    val beingFound: StateFlow<Boolean> = _beingFound.asStateFlow()

    /** The answer to a UWB handshake request; malformed requests are refused. */
    suspend fun answer(request: ByteArray): ByteArray = UwbHandshake.answer(decide(request))

    private suspend fun decide(bytes: ByteArray): UwbAnswer {
        val request = UwbHandshake.parseRequest(bytes) ?: return UwbAnswer.Refused
        if (port == null || !signedByTheTeam(request) || request.alertId !in ownOpenCalls.first()) return UwbAnswer.Refused
        return lock.withLock {
            if (session?.isCompleted == false) return@withLock UwbAnswer.Busy
            val controlee = port.controlee() ?: return@withLock UwbAnswer.Refused
            session = start(controlee, request)
            UwbAnswer.Accepted(controlee.address)
        }
    }

    private fun signedByTheTeam(request: UwbRequest): Boolean {
        val event = eventId() ?: return false
        return verify(UwbHandshake.signingBytes(event, request), request.signature)
    }

    private fun start(controlee: UwbControlee, request: UwbRequest): Job {
        val params = UwbRangingParams(request.sessionId, request.sessionKey, request.channel, request.preambleIndex, peerAddress = request.controllerAddress)
        return scope.launch {
            _beingFound.value = true
            try {
                rangeUntilDone(controlee.range(params), request.alertId)
            } finally {
                _beingFound.value = false
            }
        }
    }

    /** Returns at the first of: the readings end, a quiet spell, the time limit, the call [alertId] ending. */
    private suspend fun rangeUntilDone(readings: Flow<UwbReading>, alertId: MessageId) = coroutineScope {
        val done = CompletableDeferred<Unit>()
        val heard = MutableStateFlow(0)
        launch {
            readings.collect { heard.update { it + 1 } }
            done.complete(Unit)
        }
        launch {
            heard.collectLatest {
                delay(MAX_QUIET_MILLIS)
                done.complete(Unit)
            }
        }
        launch {
            delay(MAX_RANGING_MILLIS)
            done.complete(Unit)
        }
        launch {
            ownOpenCalls.first { alertId !in it }
            done.complete(Unit)
        }
        done.await()
        coroutineContext.cancelChildren()
    }

    companion object {
        const val MAX_QUIET_MILLIS = 10_000L
        const val MAX_RANGING_MILLIS = 10 * 60_000L
    }
}

/** The calls a team phone may find this phone for: every call since the last "I'm okay now", while one is open. */
fun openCallsOf(state: GuestAlertState): Set<MessageId> =
    if (state.phase == GuestPhase.IDLE) emptySet() else state.calls.map { it.id }.toSet() + listOfNotNull(state.alertId)
