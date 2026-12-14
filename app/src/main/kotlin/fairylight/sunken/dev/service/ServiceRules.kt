package fairylight.sunken.dev.service

import fairylight.core.event.EventInfo

/** When the background mesh runs (spec: "Service lifetime for guests"). */
object ServiceLifetime {
    private const val OPEN_ALERT_GRACE_MILLIS = 60 * 60 * 1_000L

    /**
     * Only while this phone belongs to an event: leaving it or its end stops the mesh. With an
     * open alert the mesh stays on up to an hour past expiry, so "Someone is coming" can still arrive.
     */
    fun shouldRun(nowWall: Long, event: EventInfo?, switchedOffUntil: Long?, alertOpen: Boolean): Boolean = when {
        event == null -> false
        switchedOffUntil != null && nowWall < switchedOffUntil -> false
        else -> nowWall < event.expiresAtMillis || (alertOpen && nowWall - event.expiresAtMillis < OPEN_ALERT_GRACE_MILLIS)
    }

    /** "Switch off until the event ends". */
    fun switchOffUntil(event: EventInfo): Long = event.expiresAtMillis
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
