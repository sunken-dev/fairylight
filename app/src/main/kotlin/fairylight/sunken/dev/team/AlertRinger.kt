package fairylight.sunken.dev.team

import fairylight.sunken.dev.OpenTarget
import androidx.core.net.toUri
import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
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
import fairylight.sunken.dev.R

/**
 * Rings a team phone while a guest alert or a teammate's call is open and nobody is coming: a high-importance
 * notification with the alarm sound and vibration, repeated until it is cancelled
 * (FLAG_INSISTENT). [prefs] decide between sound and vibration only, and whether the alarm volume
 * is raised to full while ringing; [escalatedPrefs] apply once nobody has come for a while. An alarm
 * volume of 0 is raised to the lowest step while ringing with sound, as Android plays no notification
 * sound on a stream at volume 0. Not a full-screen
 * intent: Android 14+ keeps those for calling and alarm apps. Its only action is "Mute 1 min" for the
 * alert it rings for, from [muteIntent]; none when that gives null.
 */
class AlertRinger(
    private val context: Context,
    private val prefs: () -> AlertPrefs = { AlertPrefs() },
    private val escalatedPrefs: () -> AlertPrefs = prefs,
    private val muteIntent: (MessageId) -> PendingIntent? = { null },
) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val audio = context.getSystemService(AudioManager::class.java)
    private var showing: MessageId? = null
    private var showingLoud = false

    /** Calls rung so far (with whether for their escalation), so each rings once; a call shown again is updated quietly. */
    private val rung = HashSet<Pair<MessageId, Boolean>>()
    private var stopped = false
    /** The alarm volume before ringing at full volume; restored when ringing stops. */
    private var volumeBefore: Int? = null

    init {
        // A ringing notification left by an earlier process would ring on with nobody to stop it.
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }

    /**
     * Rings for [alertId] (null: stop); [teammate] names a team member's call. A new alert rings
     * again even after the sound was silenced by opening the shade, and so does a call once it is
     * [escalated]. [loud]: rings with [escalatedPrefs] (some call has escalated). Alerts in [quiet]
     * (silenced or muted on this phone) other than [alertId] ring with sound again when shown next,
     * as when they first arrived.
     */
    @Synchronized
    fun update(alertId: MessageId?, place: String?, teammate: String? = null, escalated: Boolean = false, loud: Boolean = escalated, quiet: Set<MessageId> = emptySet()) {
        rung.removeAll { it.first in quiet && it.first != alertId }
        if (alertId == null || stopped) {
            if (showing != null) NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
            showing = null
            rung.clear()
            restoreVolume()
            return
        }
        val key = alertId to escalated
        val alreadyRung = key in rung
        if (alreadyRung && showing == alertId && showingLoud == loud) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val choice = if (loud) escalatedPrefs() else prefs()
        val withSound = choice.withSound(phoneSilenced = audio.ringerMode != AudioManager.RINGER_MODE_NORMAL)
        val channelId = if (withSound) ensureSoundChannel(choice.soundUri) else VIBRATE_CHANNEL_ID
        ensureVibrateChannel()
        ringingVolume(withSound, choice.sound)?.let(::raiseVolume) ?: restoreVolume()
        val open = OpenTarget.TEAM_ALERTS.pendingIntent(context)
        val text = if (place != null) context.getString(R.string.ringing_text, place) else context.getString(R.string.ringing_text_no_zone)
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(if (teammate != null) context.getString(R.string.ringing_title_team, teammate) else context.getString(R.string.ringing_title))
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(alreadyRung)
            .apply { muteIntent(alertId)?.let { addAction(0, context.getString(R.string.alert_mute), it) } }
            .build()
            .apply { flags = flags or Notification.FLAG_INSISTENT }
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            showing = alertId
            showingLoud = loud
            rung += key
        } catch (_: SecurityException) {
        }
    }

    /** Stops ringing for good, e.g. when the service ends; later updates are ignored. */
    @Synchronized
    fun stop() {
        stopped = true
        update(null, null)
    }

    /** The alarm volume to ring at, or null to ring at the phone's own alarm volume. */
    private fun ringingVolume(withSound: Boolean, sound: AlertSound): Int? = when {
        !withSound -> null
        sound == AlertSound.FULL_VOLUME -> audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        (volumeBefore ?: audio.getStreamVolume(AudioManager.STREAM_ALARM)) == 0 -> lowestAudibleAlarmVolume()
        else -> null
    }

    private fun lowestAudibleAlarmVolume(): Int = lowestAudibleAlarmVolume(audio)

    private fun raiseVolume(volume: Int) {
        if (volumeBefore == null) volumeBefore = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        setAlarmVolume(volume)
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

/** The quietest alarm volume step that still makes a sound. */
internal fun lowestAudibleAlarmVolume(audio: AudioManager): Int {
    val min = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) audio.getStreamMinVolume(AudioManager.STREAM_ALARM) else 0
    return min.coerceAtLeast(1)
}
