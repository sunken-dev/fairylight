package fairylight.core.practice

import fairylight.core.AlertReply
import fairylight.core.GuestAlert
import fairylight.core.MeshNode
import fairylight.core.ReplyKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A pretend team phone: answers every guest alert with "received", then "coming". */
class SimulatedTeamPhone(
    private val node: MeshNode,
    private val scope: CoroutineScope,
    private val receivedAfterMillis: Long = 1_500,
    private val comingAfterMillis: Long = 6_000,
) {
    init {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            node.delivered.collect { env ->
                if (env.body is GuestAlert) scope.launch { answer(env.id) }
            }
        }
    }

    private suspend fun answer(alertId: fairylight.core.MessageId) {
        delay(receivedAfterMillis)
        node.send(AlertReply(alertId, ReplyKind.RECEIVED, PracticeKeys.sign(alertId, ReplyKind.RECEIVED)), eventId = null)
        delay(comingAfterMillis - receivedAfterMillis)
        node.send(AlertReply(alertId, ReplyKind.COMING, PracticeKeys.sign(alertId, ReplyKind.COMING)), eventId = null)
    }
}
