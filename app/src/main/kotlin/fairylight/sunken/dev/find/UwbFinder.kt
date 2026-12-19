package fairylight.sunken.dev.find

import fairylight.core.EventId
import fairylight.core.MessageId
import fairylight.core.PeerId
import fairylight.core.find.UwbAnswer
import fairylight.core.find.UwbHandshake
import fairylight.core.find.UwbRequest
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.random.Random

/**
 * The team phone's side of finding by UWB. This phone is the controller: it asks the guest's
 * phone over the sync exchange to range for the call ([UwbHandshake], signed by [sign] over
 * [UwbHandshake.signingBytes]) and ranges with it while [find] is collected.
 *
 * The guest's phone starts ranging for a request only once, so every attempt gets a fresh random
 * session id and key. While it ranges with another team phone it answers busy; this phone then
 * asks again with the same request every [RETRY_MILLIS] and takes over once the other finder
 * left. When a session ends (the guest's phone stopped, or [MAX_QUIET_MILLIS] without a
 * reading), this phone drops back to [UwbState.Unavailable] and starts a new attempt after
 * [RETRY_MILLIS]; a refusal ends finding by UWB, for example when the call is over.
 */
class UwbFinder(
    /** Null on phones without UWB: nothing is sent. */
    private val port: UwbPort?,
    /** One request over the sync exchange to a phone; null without an answer. */
    private val exchange: suspend (PeerId, ByteArray) -> ByteArray?,
    /** The event key's signature over the given bytes. */
    private val sign: (ByteArray) -> ByteArray,
    private val eventId: EventId,
    private val random: Random,
) {
    /** What UWB offers towards [peer] for the call [alertId] while collected; collecting no more stops ranging. */
    fun find(peer: PeerId, alertId: MessageId): Flow<UwbState> = flow {
        while (true) {
            val controller = port?.controller() ?: break
            val request = signedRequest(controller, alertId)
            when (val answer = decision(peer, UwbHandshake.request(request))) {
                is UwbAnswer.Accepted -> {
                    emit(UwbState.Ranging(metres = null, azimuthDegrees = null))
                    val params = UwbRangingParams(request.sessionId, request.sessionKey, request.channel, request.preambleIndex, peerAddress = answer.controleeAddress)
                    range(controller, params)
                    emit(UwbState.Unavailable)
                    delay(RETRY_MILLIS)
                }
                UwbAnswer.Refused -> break
                // Null: refused after a lost answer, so maybe as a used request; the next round asks afresh.
                else -> Unit
            }
        }
        emit(UwbState.Unavailable)
    }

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
        return unsigned.copy(signature = sign(UwbHandshake.signingBytes(eventId, unsigned)))
    }

    /**
     * Sends [request] until the guest's phone accepts or refuses it, again every [RETRY_MILLIS]
     * while it is busy or does not answer. Null when it refused after an unanswered send: that
     * send may have started a session whose acceptance got lost, so the refusal may only mean
     * the request was used.
     */
    private suspend fun FlowCollector<UwbState>.decision(peer: PeerId, request: ByteArray): UwbAnswer? {
        var maybeUsed = false
        while (true) {
            when (val answer = exchange(peer, request)?.let(UwbHandshake::parseAnswer)) {
                is UwbAnswer.Accepted -> return answer
                UwbAnswer.Refused -> return answer.takeUnless { maybeUsed }
                UwbAnswer.Busy -> emit(UwbState.Busy)
                null -> {
                    emit(UwbState.Unavailable)
                    maybeUsed = true
                }
            }
            delay(RETRY_MILLIS)
        }
    }

    /** Reports readings until they end or none came for [MAX_QUIET_MILLIS]; the angle only when this phone measures it. */
    private suspend fun FlowCollector<UwbState>.range(controller: UwbController, params: UwbRangingParams) = coroutineScope {
        val readings = controller.range(params).produceIn(this)
        while (true) {
            val reading = withTimeoutOrNull(MAX_QUIET_MILLIS) { readings.receiveCatching().getOrNull() } ?: break
            emit(UwbState.Ranging(reading.metres, reading.azimuthDegrees.takeIf { controller.azimuthSupported }))
        }
        readings.cancel()
    }

    companion object {
        const val RETRY_MILLIS = 5_000L
        const val MAX_QUIET_MILLIS = 10_000L

        /** Static STS: two bytes vendor id and six bytes STS IV (androidx.core.uwb RangingParameters). */
        private const val SESSION_KEY_BYTES = 8
    }
}
