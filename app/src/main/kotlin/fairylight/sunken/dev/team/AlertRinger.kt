package fairylight.sunken.dev.team

import androidx.core.net.toUri
import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.net.Uri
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
 * (FLAG_INSISTENT). [prefs] decide between sound and vibration only, and whether the alarm volume
 * is raised to full while ringing. Not a full-screen intent: Android 14+ keeps those for calling and alarm apps.
 */
class AlertRinger(private val context: Context, private val prefs: () -> AlertPrefs = { AlertPrefs() }) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val audio = context.getSystemService(AudioManager::class.java)
    private var showing: MessageId? = null
    private var stopped = false
    /** The alarm volume before ringing at full volume; restored when ringing stops. */
    private var volumeBefore: Int? = null

    /** Rings for [alertId] (null: stop); [teammate] names a team member's call. A new alert rings again even after the sound was silenced by opening the shade. */
    @Synchronized
    fun update(alertId: MessageId?, place: String?, teammate: String? = null) {
        if (alertId == null || stopped) {
            if (showing != null) NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
            showing = null
            restoreVolume()
            return
        }
        if (showing == alertId) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val choice = prefs()
        val withSound = choice.withSound(phoneSilenced = audio.ringerMode != AudioManager.RINGER_MODE_NORMAL)
        val channelId = if (withSound) ensureSoundChannel(choice.soundUri) else VIBRATE_CHANNEL_ID
        ensureVibrateChannel()
        if (withSound && choice.sound == AlertSound.FULL_VOLUME) raiseVolume() else restoreVolume()
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val text = if (place != null) context.getString(R.string.ringing_text, place) else context.getString(R.string.ringing_text_no_zone)
        val notification = NotificationCompat.Builder(context, channelId)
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

    private fun raiseVolume() {
        if (volumeBefore == null) volumeBefore = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        setAlarmVolume(audio.getStreamMaxVolume(AudioManager.STREAM_ALARM))
    }

    private fun restoreVolume() {
        volumeBefore?.let(::setAlarmVolume)
        volumeBefore = null
    }

    private fun setAlarmVolume(volume: Int) {
        try {
            audio.setStreamVolume(AudioManager.STREAM_ALARM, volume, 0)
        } catch (_: SecurityException) {
            // Some phones refuse volume changes in Do Not Disturb; the alert still rings at the set volume.
        }
    }

    private fun ensureVibrateChannel() {
        if (manager.getNotificationChannel(VIBRATE_CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(VIBRATE_CHANNEL_ID, context.getString(R.string.ringing_channel_vibrate), NotificationManager.IMPORTANCE_HIGH).apply {
                    setSound(null, null)
                    enableVibration(true)
                    vibrationPattern = VIBRATION
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                },
            )
        }
    }

    /**
     * The sound of a channel is fixed once it exists, so every chosen sound gets a channel of its
     * own; channels of earlier choices are removed. The default alarm sound keeps [CHANNEL_ID].
     */
    private fun ensureSoundChannel(soundUri: String?): String {
        val id = when (soundUri) {
            null -> APP_SOUND_CHANNEL_ID
            AlertPrefs.PHONE_ALARM -> CHANNEL_ID
            else -> SOUND_CHANNEL_PREFIX + Integer.toHexString(soundUri.hashCode())
        }
        manager.notificationChannels
            .filter { (it.id == CHANNEL_ID || it.id == APP_SOUND_CHANNEL_ID || it.id.startsWith(SOUND_CHANNEL_PREFIX)) && it.id != id }
            .forEach { manager.deleteNotificationChannel(it.id) }
        if (manager.getNotificationChannel(id) != null) return id
        val sound = when (soundUri) {
            null -> appSound(context)
            AlertPrefs.PHONE_ALARM -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            else -> soundUri.toUri()
        }
        val channel = NotificationChannel(id, context.getString(R.string.ringing_channel), NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(sound, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            enableVibration(true)
            vibrationPattern = VIBRATION
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
        return id
    }

    companion object {
        /** The app's own alarm sound, the same on every phone. */
        fun appSound(context: Context): Uri = "android.resource://${context.packageName}/${R.raw.fairylight_alarm}".toUri()

        private const val CHANNEL_ID = "alerts"
        private const val VIBRATE_CHANNEL_ID = "alerts_vibrate"
        private const val SOUND_CHANNEL_PREFIX = "alerts_sound_"
        private const val APP_SOUND_CHANNEL_ID = "alerts_app_sound"
        private val VIBRATION = longArrayOf(0, 600, 300, 600, 300, 600)
        private const val NOTIFICATION_ID = 4
    }
}
