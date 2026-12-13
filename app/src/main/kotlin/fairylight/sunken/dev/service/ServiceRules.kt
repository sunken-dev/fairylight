package fairylight.sunken.dev.service

import fairylight.core.event.EventInfo

/** When the background mesh runs (spec: "Service lifetime for guests"). */
object ServiceLifetime {
    private const val WITHOUT_EVENT_MILLIS = 12 * 60 * 60 * 1_000L

    private const val OPEN_ALERT_GRACE_MILLIS = 60 * 60 * 1_000L

    /** With an open alert the mesh stays on up to an hour past expiry, so "Someone is coming" can still arrive. */
    fun shouldRun(nowWall: Long, event: EventInfo?, lastUseWall: Long, switchedOffUntil: Long?, alertOpen: Boolean): Boolean = when {
        switchedOffUntil != null && nowWall < switchedOffUntil -> false
        event != null -> nowWall < event.expiresAtMillis || (alertOpen && nowWall - event.expiresAtMillis < OPEN_ALERT_GRACE_MILLIS)
        else -> nowWall - lastUseWall < WITHOUT_EVENT_MILLIS
    }

    /** "Switch off until the event ends": the end of tonight's event, or 12 hours without one. */
    fun switchOffUntil(nowWall: Long, event: EventInfo?): Long = event?.expiresAtMillis ?: (nowWall + WITHOUT_EVENT_MILLIS)
}

/**
 * The service writes a heartbeat every few minutes. A long silence within the same boot
 * while it should have been running means something (usually the phone maker's battery
 * manager) stopped it, so the setup guide shows the maker-specific step again.
 */
object HeartbeatGap {
    const val HEARTBEAT_MILLIS = 5 * 60_000L
    /**
     * Generous on purpose: with the screen off and nobody nearby the processor may sleep and
     * delay heartbeats without the service being killed (to be measured in the field test).
     */
    private const val MAX_GAP_MILLIS = 60 * 60_000L

    fun detected(lastHeartbeatWall: Long, lastBoot: Int, nowWall: Long, currentBoot: Int, serviceExpected: Boolean): Boolean =
        serviceExpected && lastBoot == currentBoot && nowWall - lastHeartbeatWall > MAX_GAP_MILLIS
}
