package fairylight.sunken.dev.service

import fairylight.core.event.EventInfo
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first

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

    /** What the running service does when the phone's event changes: without an event it stops at once. */
    fun afterModeChange(event: EventInfo?): ModeChange = if (event == null) ModeChange.STOP else ModeChange.REFRESH_NOTIFICATION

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

enum class ModeChange {
    /** The phone left the event (or it was wiped): stop and remove the notification. */
    STOP,

    /** Another event or mode: show the notification again, e.g. a team phone loses the switch-off action. */
    REFRESH_NOTIFICATION,
}

/** Keeps the radio on for a page of a phone without an event; while the service runs, the radio is the service's. */
suspend fun listenWithoutService(serviceRunning: StateFlow<Boolean>, start: () -> Unit, stop: () -> Unit) {
    try {
        serviceRunning.collect { if (!it) start() }
    } finally {
        if (!serviceRunning.value) stop()
    }
}

/** The first value other than [seen], also when the change came before this call started waiting. */
suspend fun <T> StateFlow<T>.changeFrom(seen: T): T = first { it != seen }
