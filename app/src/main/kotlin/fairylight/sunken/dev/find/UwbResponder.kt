package fairylight.sunken.dev.find

import fairylight.core.EventId
import fairylight.core.GuestAlertState
import fairylight.core.MessageId
import fairylight.core.find.UwbAnswer
import fairylight.core.find.UwbHandshake
import fairylight.core.find.UwbRequest
import fairylight.sunken.dev.advertisesOpenCall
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
 *
 * The handshake travels on the unencrypted GATT sync link, so anyone nearby can read the
 * request, its session key included. The signature proves the team made it; what this class adds
 * is that a request starts ranging only once: the same request again gets the same answer while
 * its session runs and is refused afterwards, also once its call is no longer findable, for the
 * last [MAX_USED_REQUESTS] requests. That stops replays, not eavesdropping. A request whose
 * session key is not the [UwbHandshake.SESSION_KEY_BYTES] static STS key info is refused.
 */
class UwbResponder(
    /** Null on phones without UWB: every request is refused. */
    private val port: UwbPort?,
    private val eventId: () -> EventId?,
    private val verify: (signingBytes: ByteArray, signature: ByteArray) -> Boolean,
    private val ownOpenCalls: () -> Set<MessageId>,
    private val scope: CoroutineScope,
) {
    private class Session(val request: UwbRequest, val answer: UwbAnswer.Accepted, val job: Job)

    private val lock = Mutex()
    private var session: Session? = null

    /** The last [MAX_USED_REQUESTS] requests that started ranging, oldest first, without their signature. */
    private val used = LinkedHashSet<UwbRequest>()
    private val _beingFound = MutableStateFlow(false)

    /** True while a team phone ranges with this phone, from its first reading on, for the guest's quiet line. */
    val beingFound: StateFlow<Boolean> = _beingFound.asStateFlow()

    /** The answer to a UWB handshake request; malformed requests are refused. */
    suspend fun answer(request: ByteArray): ByteArray = UwbHandshake.answer(decide(request))

    private suspend fun decide(bytes: ByteArray): UwbAnswer {
        val request = UwbHandshake.parseRequest(bytes) ?: return UwbAnswer.Refused
        if (request.sessionKey.size != UwbHandshake.SESSION_KEY_BYTES) return UwbAnswer.Refused
        if (port == null || !signedByTheTeam(request)) return UwbAnswer.Refused
        val open = ownOpenCalls()
        if (request.alertId !in open) return UwbAnswer.Refused
        val unsigned = request.copy(signature = NO_SIGNATURE)
        return lock.withLock {
            val running = session?.takeUnless { it.job.isCompleted }
            when {
                running != null && running.request == unsigned -> running.answer
                unsigned in used -> UwbAnswer.Refused
                running != null -> UwbAnswer.Busy
                else -> {
                    val controlee = port.controlee() ?: return@withLock UwbAnswer.Refused
                    val accepted = UwbAnswer.Accepted(controlee.address)
                    remember(unsigned)
                    session = Session(unsigned, accepted, start(controlee, request))
                    accepted
                }
            }
        }
    }

    private fun remember(request: UwbRequest) {
        used += request
        if (used.size > MAX_USED_REQUESTS) used.remove(used.first())
    }

    private fun signedByTheTeam(request: UwbRequest): Boolean {
        val event = eventId() ?: return false
        return verify(UwbHandshake.signingBytes(event, request), request.signature)
    }

    private fun start(controlee: UwbControlee, request: UwbRequest): Job {
        val params = UwbRangingParams(request.sessionId, request.sessionKey, request.channel, request.preambleIndex, peerAddress = request.controllerAddress)
        return scope.launch {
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
            readings.collect {
                _beingFound.value = true
                heard.update { it + 1 }
            }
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
            while (alertId in ownOpenCalls()) delay(CALL_CHECK_MILLIS)
            done.complete(Unit)
        }
        done.await()
        coroutineContext.cancelChildren()
    }

    companion object {
        const val MAX_QUIET_MILLIS = 10_000L
        const val MAX_RANGING_MILLIS = 10 * 60_000L
        const val MAX_USED_REQUESTS = 64

        /** How often a running session checks that its call is still open. */
        const val CALL_CHECK_MILLIS = 1_000L

        private val NO_SIGNATURE = ByteArray(0)
    }
}

/**
 * The calls a team phone may find this phone for: every call since the last "I'm okay now",
 * while the phone still advertises its call ([advertisesOpenCall]).
 */
fun findableCalls(state: GuestAlertState, now: Long): Set<MessageId> =
    if (advertisesOpenCall(state, now)) state.calls.map { it.id }.toSet() + listOfNotNull(state.alertId) else emptySet()
