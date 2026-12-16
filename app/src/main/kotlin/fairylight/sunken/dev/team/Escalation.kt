package fairylight.sunken.dev.team

import fairylight.core.team.TeamAlert

/** After this long without anyone coming, a call rings every team phone again, louder (spec: Escalation). */
const val ESCALATE_AFTER_MILLIS = 120_000L

/** What a team phone rings for; [escalated]: nobody has come for [ESCALATE_AFTER_MILLIS]. */
data class RingPlan(val alert: TeamAlert, val escalated: Boolean)

/**
 * What this phone rings for at [monoNow]: the oldest call nobody came to within
 * [ESCALATE_AFTER_MILLIS], else (unless this member is [busy]) the newest call still ringing.
 * [alerts] are newest first, as the inbox lists them.
 */
fun ringPlan(alerts: List<TeamAlert>, monoNow: Long, busy: Boolean): RingPlan? {
    val ringing = alerts.filter { it.rings }
    ringing.filter { monoNow - it.heardAtMillis >= ESCALATE_AFTER_MILLIS }
        .minByOrNull { it.heardAtMillis }
        ?.let { return RingPlan(it, escalated = true) }
    if (busy) return null
    return ringing.firstOrNull()?.let { RingPlan(it, escalated = false) }
}
