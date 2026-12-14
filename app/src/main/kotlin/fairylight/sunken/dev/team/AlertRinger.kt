package fairylight.sunken.dev.team

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import fairylight.core.MessageId
import fairylight.sunken.dev.MainActivity
import fairylight.sunken.dev.R

/**
 * Rings a team phone while a guest alert or a teammate's call is open and nobody is coming: a high-importance
 * notification with the alarm sound and vibration, repeated until it is cancelled
 * (FLAG_INSISTENT). Not a full-screen intent: Android 14+ keeps those for calling and alarm apps.
 */
class AlertRinger(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private var showing: MessageId? = null
    private var stopped = false

    /** Rings for [alertId] (null: stop); [teammate] names a team member's call. A new alert rings again even after the sound was silenced by opening the shade. */
    @Synchronized
    fun update(alertId: MessageId?, place: String?, teammate: String? = null) {
        if (alertId == null || stopped) {
            if (showing != null) NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
            showing = null
            return
        }
        if (showing == alertId) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ensureChannel()
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val text = if (place != null) context.getString(R.string.ringing_text, place) else context.getString(R.string.ringing_text_no_zone)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(if (teammate != null) context.getString(R.string.ringing_title_team, teammate) else context.getString(R.string.ringing_title))
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setContentIntent(open)
            .setOngoing(true)
            .build()
            .apply { flags = flags or Notification.FLAG_INSISTENT }
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            showing = alertId
        } catch (_: SecurityException) {
        }
    }

    /** Stops ringing for good, e.g. when the service ends; later updates are ignored. */
    @Synchronized
    fun stop() {
        stopped = true
        update(null, null)
    }

    private fun ensureChannel() {
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(CHANNEL_ID, context.getString(R.string.ringing_channel), NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
            )
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 600, 300, 600, 300, 600)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
    }

    private companion object {
        const val CHANNEL_ID = "alerts"
        const val NOTIFICATION_ID = 4
    }
}
