package fairylight.sunken.dev.team

import fairylight.core.MessageId
import fairylight.core.team.TeamAlert
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf

/** After this long without anyone coming, a call rings every team phone again, louder (spec: Escalation). */
const val ESCALATE_AFTER_MILLIS = 120_000L

/** How long "Mute 1 min" keeps this phone quiet for one alert. */
const val MUTE_MILLIS = 60_000L

/** A call that arrives already old (its age is not signed) still rings normally this long before it escalates. */
const val MIN_RING_BEFORE_ESCALATION_MILLIS = 30_000L

/** When [this] call escalates, on the monotonic clock. */
fun TeamAlert.escalatesAtMillis(): Long = maxOf(heardAtMillis + ESCALATE_AFTER_MILLIS, arrivedAtMillis + MIN_RING_BEFORE_ESCALATION_MILLIS)

/**
 * What a team phone rings for: [alert] is shown and rung once ([escalated]: rung for its escalation);
 * [loud] while any call has escalated.
 */
data class RingPlan(val alert: TeamAlert, val escalated: Boolean, val loud: Boolean)

/**
 * What this phone rings for at [monoNow]: the latest thing that happened, a call arriving (not
 * for a [busy] member) or a call escalating, so a new call is never hidden behind an older one.
 */
fun ringPlan(alerts: List<TeamAlert>, monoNow: Long, busy: Boolean): RingPlan? {
    val ringing = alerts.filter { it.rings }
    val escalated = ringing.filter { monoNow >= it.escalatesAtMillis() }
    val latestEscalation = escalated.maxByOrNull { it.escalatesAtMillis() }
    val latestCall = if (busy) null else (ringing - escalated.toSet()).maxByOrNull { it.arrivedAtMillis }
    val loud = latestEscalation != null
    return when {
        latestCall != null && (latestEscalation == null || latestCall.arrivedAtMillis > latestEscalation.escalatesAtMillis()) ->
            RingPlan(latestCall, escalated = false, loud = loud)
        latestEscalation != null -> RingPlan(latestEscalation, escalated = true, loud = true)
        else -> null
    }
}

/**
 * The muted alert a phone that rings for nothing else shows quietly, so a locked phone still shows
 * it is open: the newest one in [muted] that still needs someone, unless [silenced] here.
 */
fun mutedAlert(alerts: List<TeamAlert>, muted: Set<MessageId>, silenced: Set<MessageId>): TeamAlert? =
    alerts.filter { it.rings && it.id in muted && it.id !in silenced }.maxByOrNull { it.arrivedAtMillis }

/**
 * The longest a ringing phone waits before checking for an escalation again. Coroutine delays stop
 * while the phone is in deep sleep, but the monotonic clock goes on, so long waits could end late.
 */
const val ESCALATION_RECHECK_MILLIS = 10_000L

/**
 * [ringPlan] for the calls as they change, re-checked by the next escalation at the latest every
 * [ESCALATION_RECHECK_MILLIS]; nothing runs while no call rings. Calls in [silenced] never ring on
 * this phone, whatever the other phones do.
 */
fun ringPlans(alerts: Flow<List<TeamAlert>>, busy: Flow<Boolean>, silenced: Flow<Set<MessageId>>, now: () -> Long): Flow<RingPlan?> =
    combine(alerts, busy, silenced) { list, isBusy, quiet -> list.filter { it.id !in quiet } to isBusy }
        .flatMapLatest { (list, isBusy) ->
            if (list.none { it.rings }) {
                flowOf<RingPlan?>(null)
            } else {
                flow<RingPlan?> {
                    while (true) {
                        val monoNow = now()
                        emit(ringPlan(list, monoNow, isBusy))
                        val next = list.filter { it.rings }.map { it.escalatesAtMillis() }.filter { it > monoNow }.minOrNull() ?: awaitCancellation()
                        delay(minOf(next - monoNow, ESCALATION_RECHECK_MILLIS))
                    }
                }
            }
        }
        .distinctUntilChanged()
