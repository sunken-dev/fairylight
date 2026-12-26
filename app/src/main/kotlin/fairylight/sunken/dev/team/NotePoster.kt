package fairylight.sunken.dev.team

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.content.ContextCompat
import fairylight.core.event.EventInfo
import fairylight.core.event.GuestIdentity
import fairylight.core.team.TeamAlertPhase
import fairylight.sunken.dev.OpenTarget
import fairylight.sunken.dev.R

/** Shows and removes the notifications [TeamNotes] and [PublicNotes] decide on; [event] names the zones. */
class NotePoster(private val context: Context, private val event: () -> EventInfo?) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    fun apply(changes: List<NoteChange>) {
        if (changes.isEmpty()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ensureChannels()
        val compat = NotificationManagerCompat.from(context)
        changes.forEach { change ->
            try {
                when (change) {
                    is NoteChange.Show -> compat.notify(change.note.tag, NOTE_ID, build(change.note))
                    is NoteChange.Cancel -> compat.cancel(change.tag, NOTE_ID)
                    is NoteChange.CancelAll -> cancelShown { it.startsWith(change.prefix) }
                }
            } catch (_: SecurityException) {
            }
        }
    }

    /** Removes every notification shown here, e.g. when the phone leaves the event. */
    fun clearAll() = cancelShown { true }

    private fun cancelShown(which: (tag: String) -> Boolean) {
        manager.activeNotifications.filter { it.id == NOTE_ID && which(it.tag.orEmpty()) }.forEach { manager.cancel(it.tag, NOTE_ID) }
    }

    private fun build(note: Note): android.app.Notification {
        val info = event()
        val zone = { id: fairylight.core.ZoneId? -> id?.value?.let { info?.zones?.getOrNull(it) } ?: context.getString(R.string.alert_zone_unknown) }
        val builder = NotificationCompat.Builder(context, if (note is PublicNote) GUEST_CHANNEL else TEAM_CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
        when (note) {
            is AlertNote -> {
                val alert = note.alert
                val title = (alert.teammate?.let { context.getString(R.string.ringing_title_team, it) } ?: context.getString(R.string.ringing_title)) + " · " + zone(alert.zone)
                val text = when {
                    alert.comingIsMe -> context.getString(R.string.alert_state_coming_me)
                    alert.comingBy != null -> context.getString(R.string.team_call_coming_by, alert.comingBy)
                    alert.phase == TeamAlertPhase.COMING -> context.getString(R.string.alert_state_coming)
                    else -> context.getString(R.string.alert_state_received)
                }
                // Quiet: the alarm already rang for it.
                builder.setContentTitle(title).setContentText(text).setOnlyAlertOnce(true).setSilent(true)
                    .setContentIntent(OpenTarget.TEAM_ALERTS.pendingIntent(context))
            }
            is MissingNote -> builder
                .setContentTitle(context.getString(R.string.missing_card_title, note.person.who))
                .setContentText(note.person.note.ifBlank { context.getString(R.string.missing_reported_by, note.person.by) })
                .setContentIntent(OpenTarget.TEAM_ALERTS.pendingIntent(context))
            is ReportNote -> {
                val who = note.entry.who?.let { if (isWristNumber(info?.identity, it)) context.getString(R.string.sighting_number, it) else it }
                    ?: context.getString(R.string.sighting_unknown_person)
                builder.setContentTitle(context.getString(R.string.note_report_title, who))
                    .setContentText(listOfNotNull(context.getString(R.string.sighting_where_by, zone(note.entry.zone), note.entry.reporter), note.entry.note).joinToString(" · "))
                    .setAutoCancel(true)
                    .setContentIntent(OpenTarget.TEAM_ALERTS.pendingIntent(context))
            }
            is ChatNote -> {
                val me = Person.Builder().setName(context.getString(R.string.note_chat_me)).build()
                val style = NotificationCompat.MessagingStyle(me).setConversationTitle(context.getString(R.string.team_tab_chat))
                note.messages.takeLast(MAX_CHAT_LINES).forEach { style.addMessage(it.text, it.atWall, Person.Builder().setName(it.from).build()) }
                builder.setStyle(style).setAutoCancel(true).setContentIntent(OpenTarget.TEAM_CHAT.pendingIntent(context))
            }
            is StatusNote -> {
                val name = note.status.name
                val text = when (note.change) {
                    StatusChange.JOINED -> context.getString(R.string.note_status_joined, name)
                    StatusChange.FREE -> context.getString(R.string.note_status_free, name)
                    StatusChange.BUSY -> context.getString(R.string.note_status_busy, name)
                    StatusChange.LEFT -> context.getString(R.string.note_status_left, name)
                    StatusChange.GUEST_MODE -> context.getString(R.string.note_status_guest_mode, name)
                }
                builder.setContentTitle(text).setSilent(true).setAutoCancel(true)
                    .setContentIntent(OpenTarget.TEAM_STATUS.pendingIntent(context))
            }
            is PublicNote -> builder
                .setContentTitle(context.getString(R.string.app_name))
                .setContentText(note.alert.text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(note.alert.text))
                .setContentIntent(OpenTarget.HOME.pendingIntent(context))
        }
        return builder.build()
    }

    private fun isWristNumber(identity: GuestIdentity?, who: String): Boolean =
        identity != GuestIdentity.NAME && who.isNotEmpty() && who.all(Char::isDigit)

    private fun ensureChannels() {
        if (manager.getNotificationChannel(TEAM_CHANNEL) == null) {
            manager.createNotificationChannel(NotificationChannel(TEAM_CHANNEL, context.getString(R.string.note_channel_team), NotificationManager.IMPORTANCE_DEFAULT))
        }
        if (manager.getNotificationChannel(GUEST_CHANNEL) == null) {
            manager.createNotificationChannel(NotificationChannel(GUEST_CHANNEL, context.getString(R.string.note_channel_guest), NotificationManager.IMPORTANCE_DEFAULT))
        }
    }

    private companion object {
        const val TEAM_CHANNEL = "team_news"
        const val GUEST_CHANNEL = "guest_messages"
        const val NOTE_ID = 10
        const val MAX_CHAT_LINES = 6
    }
}
