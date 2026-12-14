package fairylight.sunken.dev.guest

import fairylight.core.EventId
import fairylight.core.GuestAlertState
import fairylight.core.GuestAlertTracker
import fairylight.core.GuestPhase
import fairylight.core.MessageId
import fairylight.core.ZoneId
import java.io.File
import java.io.IOException

/** The guest's open alert as kept across process death; times are elapsed-realtime of [boot]. */
data class OpenAlert(
    val alertId: MessageId,
    val phase: GuestPhase,
    val sentAt: Long,
    val receivedAt: Long?,
    val boot: Int,
    val eventId: EventId?,
    val zone: ZoneId? = null,
)

/**
 * One tiny file, read synchronously at start so the expiry wipe already sees the open alert.
 * It belongs to tonight's event and is cleared with it.
 */
class OpenAlertStore(private val file: File) {
    fun save(alert: OpenAlert) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        try {
            tmp.writeText(
                listOf(alert.alertId.value, alert.phase.name, alert.sentAt, alert.receivedAt ?: "", alert.boot, alert.eventId?.value ?: "", alert.zone?.value ?: "")
                    .joinToString(";"),
            )
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
        } catch (_: IOException) {
        }
    }

    fun load(): OpenAlert? = try {
        val parts = file.readText().split(";")
        // Six fields: written before the zone was kept.
        if (parts.size !in 6..7) {
            null
        } else {
            OpenAlert(
                alertId = MessageId(parts[0].toLong()),
                phase = GuestPhase.valueOf(parts[1]),
                sentAt = parts[2].toLong(),
                receivedAt = parts[3].takeIf { it.isNotEmpty() }?.toLong(),
                boot = parts[4].toInt(),
                eventId = parts[5].takeIf { it.isNotEmpty() }?.let { EventId(it.toInt()) },
                zone = parts.getOrNull(6)?.takeIf { it.isNotEmpty() }?.let { ZoneId(it.toInt()) },
            )
        }
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    fun clear() {
        file.delete()
        File(file.parentFile, file.name + ".tmp").delete()
    }
}

/**
 * What to keep for [state]; null when no alert is open or it has no event. An alert sent
 * without tonight's code cannot be confirmed anyway and nothing would ever end it.
 */
fun openAlertOf(state: GuestAlertState, boot: Int, eventId: EventId?): OpenAlert? {
    if (eventId == null) return null
    val id = state.alertId ?: return null
    val sentAt = state.sentAtMillis ?: return null
    if (state.phase == GuestPhase.IDLE) return null
    return OpenAlert(id, state.phase, sentAt, state.receivedAtMillis, boot, eventId, state.zone)
}

/**
 * Brings the alert back into [tracker] when it belongs to [currentEvent]; returns whether it
 * did. After a reboot (or when the boot count is unknown, 0) the elapsed-realtime clock
 * restarted, so the waiting time is unknown: the times are set into the future, which the
 * tracker treats as overdue and shows the bar/meeting-point hint at once.
 */
fun restoreOpenAlert(tracker: GuestAlertTracker, alert: OpenAlert, currentBoot: Int, currentEvent: EventId?): Boolean {
    if (alert.eventId == null || alert.eventId != currentEvent) return false
    val sameBoot = currentBoot != 0 && alert.boot == currentBoot
    val sentAt = if (sameBoot) alert.sentAt else Long.MAX_VALUE
    val receivedAt = if (sameBoot) alert.receivedAt else alert.receivedAt?.let { Long.MAX_VALUE }
    tracker.restore(alert.alertId, alert.phase, sentAt, receivedAt, alert.zone)
    return true
}
