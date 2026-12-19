package fairylight.sunken.dev.find

import fairylight.core.MessageId
import fairylight.core.MonotonicClock
import fairylight.core.PeerId
import fairylight.core.find.UwbAnswer
import fairylight.core.find.UwbHandshake
import fairylight.core.find.UwbRequest
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/**
 * The team phone's side of finding by UWB. This phone is the controller: it asks the guest's
 * phone over the sync exchange to range for the call ([UwbHandshake], signed by [sign]) and
 * ranges with it while [find] is collected. One finder serves every Find screen of an event, so
 * what it remembers outlasts a screen that is left and opened again.
 *
 * The guest's phone starts ranging for a request only once, so every attempt gets a fresh random
 * session id and key. While it ranges with another team phone it answers busy; this phone then
 * asks again with the same request every [RETRY_MILLIS] and takes over once the other finder
 * left. Within [MAX_QUIET_MILLIS] plus [RETRY_MILLIS] after this phone's own session with it
 * ended, or after a request it sent went unanswered (which may have started a session whose
 * answer got lost), busy only means that session is still winding down on the guest's phone, so
 * it is not shown as another finder; what counts is when the request was sent.
 *
 * A reading is shown for [READING_SHOWN_MILLIS]; without a newer one the state is then a
 * [UwbState.Ranging] without values while the session goes on, so the screen shows no metres or
 * angle that no longer hold.
 *
 * A session ends when the guest's phone stops or after [MAX_QUIET_MILLIS] without a reading;
 * this phone then drops back to [UwbState.Unavailable] and tries again after a pause, which
 * doubles after every session without a reading (up to [MAX_PAUSE_MILLIS]). A refusal (the call
 * is not findable now) is asked again afresh after the same doubling pause, and a phone that does
 * not answer at all is asked again after a pause that doubles the same way. A call is ranged for
 * [MAX_RANGING_MILLIS] in total, to spare the guest's battery.
 */
class UwbFinder(
    /** Null on phones without UWB: nothing is sent. */
    private val port: UwbPort?,
    /** One request over the sync exchange to a phone; null without an answer. */
    private val exchange: suspend (PeerId, ByteArray) -> ByteArray?,
    /** The event key's signature over a request ([UwbHandshake.signingBytes]). */
    private val sign: (UwbRequest) -> ByteArray,
    private val clock: MonotonicClock,
    private val random: Random,
) {
    /**
     * When this phone's last session with a phone ended (also when it was cancelled), or when a
     * request to it went unanswered and so may have started one.
     */
    private val sessionEnded = ConcurrentHashMap<PeerId, Long>()

    /** How long this phone has ranged for each call. */
    private val ranged = ConcurrentHashMap<MessageId, Long>()

    /** What UWB offers towards [peer] for the call [alertId] while collected; collecting no more stops ranging. */
    fun find(peer: PeerId, alertId: MessageId): Flow<UwbState> = flow {
        var pause = RETRY_MILLIS
        while (port != null && rangedFor(alertId) < MAX_RANGING_MILLIS) {
            val controller = port.controller()
            if (controller == null) {
                // UWB switched off or not permitted yet; either may change while the screen is open.
                emit(UwbState.Unavailable)
                delay(RETRY_MILLIS)
                continue
            }
            val request = signedRequest(controller, alertId)
            val heard = when (val answer = decision(peer, UwbHandshake.request(request))) {
                is UwbAnswer.Accepted -> {
                    emit(UwbState.Ranging(metres = null, azimuthDegrees = null))
                    val params = UwbRangingParams(request.sessionId, request.sessionKey, request.channel, request.preambleIndex, peerAddress = answer.controleeAddress)
                    session(peer, alertId, controller, params).also { emit(UwbState.Unavailable) }
                }
                UwbAnswer.Refused -> {
                    emit(UwbState.Unavailable)
                    false
                }
                // Null: refused after a lost answer, so maybe as a used request; the next round asks afresh at once.
                else -> continue
            }
            if (heard) pause = RETRY_MILLIS
            delay(pause)
            if (!heard) pause = (pause * 2).coerceAtMost(MAX_PAUSE_MILLIS)
        }
        emit(UwbState.Unavailable)
    }.distinctUntilChanged()

    private fun rangedFor(alertId: MessageId): Long = ranged[alertId] ?: 0L

    private fun signedRequest(controller: UwbController, alertId: MessageId): UwbRequest {
        val unsigned = UwbRequest(
            alertId = alertId,
            controllerAddress = controller.address,
            channel = controller.channel,
            preambleIndex = controller.preambleIndex,
            // 0 (SESSION_ID_UNSET) would let the UWB stack derive the id from address and channel instead.
            sessionId = random.nextInt(1, Int.MAX_VALUE),
            sessionKey = random.nextBytes(SESSION_KEY_BYTES),
            signature = ByteArray(0),
        )
        return unsigned.copy(signature = sign(unsigned))
    }

    /**
     * Sends [request] until the guest's phone accepts or refuses it: again every [RETRY_MILLIS]
     * while it is busy, and after a pause that doubles up to [MAX_PAUSE_MILLIS] while it does not
     * answer. Null when it refused after an unanswered send: that send may have started a session
     * whose acceptance got lost, so the refusal may only mean the request was used.
     */
    private suspend fun FlowCollector<UwbState>.decision(peer: PeerId, request: ByteArray): UwbAnswer? {
        var maybeUsed = false
        var silentPause = RETRY_MILLIS
        while (true) {
            val sentAt = clock.nowMillis()
            when (val answer = exchange(peer, request)?.let(UwbHandshake::parseAnswer)) {
                is UwbAnswer.Accepted -> return answer
                UwbAnswer.Refused -> return answer.takeUnless { maybeUsed }
                UwbAnswer.Busy -> {
                    emit(if (ownSessionWindingDown(peer, sentAt)) UwbState.Unavailable else UwbState.Busy)
                    silentPause = RETRY_MILLIS
                    delay(RETRY_MILLIS)
                }
                null -> {
                    emit(UwbState.Unavailable)
                    maybeUsed = true
                    sessionEnded.merge(peer, sentAt, ::maxOf)
                    delay(silentPause)
                    silentPause = (silentPause * 2).coerceAtMost(MAX_PAUSE_MILLIS)
                }
            }
        }
    }

    private fun ownSessionWindingDown(peer: PeerId, sentAt: Long): Boolean =
        sessionEnded[peer]?.let { sentAt - it < MAX_QUIET_MILLIS + RETRY_MILLIS } == true

    /**
     * Reports readings until they end, none came for [MAX_QUIET_MILLIS] or the call's ranging
     * time is used up; the angle only when this phone measures it, both only for
     * [READING_SHOWN_MILLIS] after their reading. True when a reading came.
     */
    private suspend fun FlowCollector<UwbState>.session(peer: PeerId, alertId: MessageId, controller: UwbController, params: UwbRangingParams): Boolean {
        val started = clock.nowMillis()
        var heard = false
        try {
            withTimeoutOrNull(MAX_RANGING_MILLIS - rangedFor(alertId)) {
                coroutineScope {
                    val readings = controller.range(params).produceIn(this)
                    while (true) {
                        val next = withTimeoutOrNull(READING_SHOWN_MILLIS) { readings.receiveCatching() }
                            ?: run {
                                emit(UwbState.Ranging(metres = null, azimuthDegrees = null))
                                withTimeoutOrNull(MAX_QUIET_MILLIS - READING_SHOWN_MILLIS) { readings.receiveCatching() }
                            }
                            ?: break
                        val reading = next.getOrNull() ?: break
                        heard = true
                        emit(UwbState.Ranging(reading.metres, reading.azimuthDegrees.takeIf { controller.azimuthSupported }))
                    }
                    readings.cancel()
                }
            }
        } finally {
            val ended = clock.nowMillis()
            sessionEnded[peer] = ended
            ranged.merge(alertId, ended - started) { total, more -> total + more }
        }
        return heard
    }

    companion object {
        const val RETRY_MILLIS = 5_000L
        const val MAX_PAUSE_MILLIS = 60_000L
        const val MAX_QUIET_MILLIS = 10_000L
        const val READING_SHOWN_MILLIS = 2_000L
        const val MAX_RANGING_MILLIS = 10 * 60_000L

        /** Static STS: two bytes vendor id and six bytes STS IV (androidx.core.uwb RangingParameters). */
        private const val SESSION_KEY_BYTES = 8
    }
}
