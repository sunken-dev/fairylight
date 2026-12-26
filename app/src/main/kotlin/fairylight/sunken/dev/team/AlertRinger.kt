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
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.net.Uri
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import fairylight.core.MessageId
import fairylight.sunken.dev.R
import fairylight.sunken.dev.haptics.systemVibrator

/**
 * Rings a team phone while a guest alert or a teammate's call is open and nobody is coming: a
 * high-importance notification that vibrates until it is cancelled (FLAG_INSISTENT), and the alert
 * sound played by the app itself as an alarm, looping until ringing stops. The app plays the sound so
 * that nothing in the notification system (rate limits, cooldowns, other apps' hints, a channel set
 * to silent) can mute it; Do Not Disturb still decides about alarms. Where [AlertPrefs.vibratesAlways], the
 * app also vibrates itself, as an alarm, on a notification that does not vibrate. When Android refuses the app
 * audio focus, or no sound plays in the app, the notification rings with the sound instead (a sound channel, see playSound and onSoundFailed). [prefs] decide between sound and
 * vibration only, and whether the alarm volume is raised to full while ringing; [escalatedPrefs]
 * apply once nobody has come for a while. An alarm volume of 0 is raised to the lowest step while
 * ringing with sound, as nothing plays on a stream at volume 0. Not a full-screen intent: Android 14+
 * keeps those for calling and alarm apps. Its only action is "Mute 1 min" for the alert it rings for,
 * from [muteIntent]; none when that gives null.
 */
class AlertRinger(
    private val context: Context,
    private val prefs: () -> AlertPrefs = { AlertPrefs() },
    private val escalatedPrefs: () -> AlertPrefs = prefs,
    private val muteIntent: (MessageId) -> PendingIntent? = { null },
    /** Called before ringing changes the alarm volume, so nothing else saves or restores it meanwhile. */
    private val beforeRinging: () -> Unit = {},
    /** Told every change of [RingingState], for the debug screen. */
    private val onState: (RingingState) -> Unit = {},
) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val audio = context.getSystemService(AudioManager::class.java)
    private val vibrator = systemVibrator(context)
    private var vibrating = false
    private var showing: MessageId? = null
    private var showingLoud = false

    /** Calls rung so far (with whether for their escalation), so each rings once; a call shown again is updated quietly. */
    private val rung = HashSet<Pair<MessageId, Boolean>>()
    private var stopped = false
    /** The alarm volume before ringing at full volume; restored when ringing stops. */
    private var volumeBefore: Int? = null

    /** The looping alert sound while ringing with sound, and the sound it plays. */
    private var player: MediaPlayer? = null
    private var playingSound: Uri? = null

    /** What the ringing notification shows, to post it again on a sound channel when the app's sound fails. */
    private var shown: Shown? = null

    /** The muted alert shown quietly ([showMuted]); null while none is. */
    private var mutedShown: MessageId? = null

    private class Shown(val alertId: MessageId, val place: String?, val teammate: String?, val soundUri: String?)

    private var state = RingingState()

    private fun report(next: RingingState) {
        if (next == state) return
        state = next
        onState(next)
    }
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(ALARM).build()

    init {
        // A ringing notification left by an earlier process would ring on with nobody to stop it.
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
        manager.deleteNotificationChannel(OLD_VIBRATE_CHANNEL_ID)
        renameSoundChannels()
    }

    /**
     * Gives the sound channels on this phone the current backup name, so none keeps a name from an
     * earlier app version or language. Android changes only the name of an existing channel and
     * keeps its sound and the user's settings.
     */
    private fun renameSoundChannels() {
        val name = context.getString(R.string.ringing_channel_backup)
        manager.notificationChannels
            .filter { isSoundChannel(it.id) && it.name != name }
            .forEach { manager.createNotificationChannel(NotificationChannel(it.id, name, it.importance)) }
    }

    /**
     * Rings for [alertId] (null: stop); [teammate] names a team member's call. A new alert rings
     * from the start, and so does a call once it is [escalated]; an alert shown again after another
     * one keeps the sound going. [loud]: rings with [escalatedPrefs] (some call has escalated).
     * Alerts in [quiet] (silenced or muted on this phone) other than [alertId] ring with sound again
     * when shown next, as when they first arrived.
     */
    @Synchronized
    fun update(alertId: MessageId?, place: String?, teammate: String? = null, escalated: Boolean = false, loud: Boolean = escalated, quiet: Set<MessageId> = emptySet()) {
        rung.removeAll { it.first in quiet && it.first != alertId }
        if (alertId == null || stopped) {
            if (showing != null) NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
            showing = null
            shown = null
            mutedShown = null
            rung.clear()
            stopSound()
            stopVibration()
            restoreVolume()
            report(state.copy(how = RingingHow.QUIET))
            return
        }
        val key = alertId to escalated
        val alreadyRung = key in rung
        if (alreadyRung && showing == alertId && showingLoud == loud) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            report(state.copy(how = RingingHow.NOT_ALLOWED))
            return
        }
        val choice = if (loud) escalatedPrefs() else prefs()
        val withSound = choice.withSound(phoneSilenced = audio.ringerMode != AudioManager.RINGER_MODE_NORMAL)
        beforeRinging()
        ringingVolume(withSound, choice.sound)?.let(::raiseVolume) ?: restoreVolume()
        // A new alert starts the sound from the beginning; one shown again keeps it going.
        val playedHere = when {
            !withSound -> false.also { stopSound() }
            alreadyRung && player != null -> true
            else -> playSound(soundOf(choice.soundUri))
        }
        val channelId = if (withSound && !playedHere) ensureSoundChannel(choice.soundUri) else ensureChannel(vibrates = !choice.vibratesAlways)
        val ring = Shown(alertId, place, teammate, choice.soundUri)
        if (post(ring, channelId, onlyAlertOnce = alreadyRung)) {
            if (choice.vibratesAlways) startVibration() else stopVibration()
            showing = alertId
            showingLoud = loud
            mutedShown = null
            rung += key
            val how = when {
                !withSound -> RingingHow.VIBRATION
                playedHere -> RingingHow.APP_SOUND
                else -> RingingHow.NOTIFICATION_SOUND
            }
            report(state.copy(how = how))
        } else {
            report(state.copy(how = RingingHow.NOT_ALLOWED))
        }
    }

    /**
     * Shows [alertId], muted on this phone, without sound or vibration while nothing else rings: it is
     * still open and rings again at [ringsAgainAt] (wall clock) if nobody is coming by then. Ringing
     * stops as for update(null); the alert rings with sound again when it is next updated.
     */
    @Synchronized
    fun showMuted(alertId: MessageId, place: String?, teammate: String?, ringsAgainAt: Long) {
        if (stopped || mutedShown == alertId) return
        stopSound()
        stopVibration()
        restoreVolume()
        rung.clear()
        shown = null
        // A quiet update could leave the insistent vibration of the ringing notification going.
        if (showing != null) NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
        showing = null
        mutedShown = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            report(state.copy(how = RingingHow.NOT_ALLOWED))
            return
        }
        val time = android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(ringsAgainAt))
        val text = if (place != null) context.getString(R.string.ringing_muted_text, place, time) else context.getString(R.string.ringing_muted_text_no_zone, time)
        val notification = NotificationCompat.Builder(context, ensureChannel())
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(if (teammate != null) context.getString(R.string.ringing_title_team, teammate) else context.getString(R.string.ringing_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(OpenTarget.TEAM_ALERTS.pendingIntent(context))
            .setOngoing(true)
            .setSilent(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            showing = alertId
            mutedShown = alertId
            report(state.copy(how = RingingHow.MUTED))
        } catch (_: SecurityException) {
            // Without the permission there is nothing to show.
            report(state.copy(how = RingingHow.NOT_ALLOWED))
        }
    }

    /** Posts the ringing notification for [ring] on [channelId]; false (and no sound) when Android refuses it. */
    private fun post(ring: Shown, channelId: String, onlyAlertOnce: Boolean): Boolean {
        val open = OpenTarget.TEAM_ALERTS.pendingIntent(context)
        val text = if (ring.place != null) context.getString(R.string.ringing_text, ring.place) else context.getString(R.string.ringing_text_no_zone)
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(if (ring.teammate != null) context.getString(R.string.ringing_title_team, ring.teammate) else context.getString(R.string.ringing_title))
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(onlyAlertOnce)
            .apply { muteIntent(ring.alertId)?.let { addAction(0, context.getString(R.string.alert_mute), it) } }
            .build()
            .apply { flags = flags or Notification.FLAG_INSISTENT }
        return try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            shown = ring
            true
        } catch (_: SecurityException) {
            stopSound()
            stopVibration()
            false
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

    /** The silent channel, on which Android [vibrates]; without that the app vibrates itself. */
    private fun ensureChannel(vibrates: Boolean = true): String {
        val id = if (vibrates) CHANNEL_ID else APP_VIBRATES_CHANNEL_ID
        if (manager.getNotificationChannel(id) != null) return id
        val name = context.getString(if (vibrates) R.string.ringing_channel else R.string.ringing_channel_app_vibrates)
        manager.createNotificationChannel(
            NotificationChannel(id, name, NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                enableVibration(vibrates)
                if (vibrates) vibrationPattern = VIBRATION
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
        )
        return id
    }

    /** Vibrates as an alarm until [stopVibration], so neither silent mode nor the notification settings keep it back. */
    private fun startVibration() {
        if (vibrating) return
        vibrating = true
        val effect = VibrationEffect.createWaveform(VIBRATION, 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(effect, ALARM)
        }
    }

    private fun stopVibration() {
        if (!vibrating) return
        vibrating = false
        vibrator.cancel()
    }

    /**
     * The channel on which Android plays [soundUri] itself, for when the app may not play sound (see
     * [playSound]). A channel's sound is fixed once it exists, so every chosen sound gets a channel of
     * its own; channels of earlier choices are removed.
     */
    private fun ensureSoundChannel(soundUri: String?): String {
        val id = when (soundUri) {
            null -> APP_SOUND_CHANNEL_ID
            AlertPrefs.PHONE_ALARM -> PHONE_ALARM_CHANNEL_ID
            else -> SOUND_CHANNEL_PREFIX + Integer.toHexString(soundUri.hashCode())
        }
        manager.notificationChannels
            .filter { isSoundChannel(it.id) && it.id != id }
            .forEach { manager.deleteNotificationChannel(it.id) }
        if (manager.getNotificationChannel(id) != null) return id
        manager.createNotificationChannel(
            NotificationChannel(id, context.getString(R.string.ringing_channel_backup), NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(soundOf(soundUri), ALARM)
                enableVibration(true)
                vibrationPattern = VIBRATION
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
        )
        return id
    }

    private fun soundOf(soundUri: String?): Uri = when (soundUri) {
        null -> appSound(context)
        AlertPrefs.PHONE_ALARM -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        else -> soundUri.toUri()
    }

    /**
     * Plays [sound] in a loop as an alarm, from the start; the app's own sound when [sound] cannot be
     * played (a deleted file, a sound the app may no longer read, no phone alarm sound set). False
     * when the app plays nothing: no sound could start, or audio focus was refused. Android 17
     * refuses focus, and silently mutes the app's own sound, while the app may not play sound in the
     * background (a service restarted by the system); the notification then carries the sound.
     */
    private fun playSound(sound: Uri): Boolean {
        stopSound()
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            report(state.copy(audioFocus = AudioFocus.REFUSED))
            return false
        }
        val fallback = appSound(context)
        val started = start(sound) ?: if (sound != fallback) start(fallback) else null
        if (started == null) {
            audio.abandonAudioFocusRequest(focus)
            report(state.copy(audioFocus = AudioFocus.GRANTED_NOTHING_PLAYED))
            return false
        }
        player = started
        report(state.copy(audioFocus = AudioFocus.GRANTED))
        return true
    }

    private fun start(sound: Uri): MediaPlayer? {
        val created = MediaPlayer()
        return try {
            created.apply {
                setAudioAttributes(ALARM)
                setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK)
                isLooping = true
                setDataSource(context, sound)
                setOnPreparedListener { prepared -> synchronized(this@AlertRinger) { if (prepared === player) prepared.start() } }
                setOnErrorListener { failed, _, _ -> onSoundFailed(failed); true }
                prepareAsync()
            }.also { playingSound = sound }
        } catch (_: Exception) {
            created.release()
            null
        }
    }

    /**
     * A sound that fails while playing is replaced by the app's own sound; when that cannot play
     * either, the notification is posted again on a sound channel, so Android plays the sound.
     */
    @Synchronized
    private fun onSoundFailed(failed: MediaPlayer) {
        if (failed !== player) return
        val fallback = appSound(context)
        if (playingSound != fallback && playSound(fallback)) return
        stopSound()
        if (state.audioFocus == AudioFocus.GRANTED) report(state.copy(audioFocus = AudioFocus.GRANTED_NOTHING_PLAYED))
        val ring = shown ?: return
        if (post(ring, ensureSoundChannel(ring.soundUri), onlyAlertOnce = false)) report(state.copy(how = RingingHow.NOTIFICATION_SOUND))
    }

    private fun stopSound() {
        val current = player ?: return
        player = null
        playingSound = null
        current.release()
        audio.abandonAudioFocusRequest(focus)
    }

    companion object {
        /** The app's own alarm sound, the same on every phone. */
        fun appSound(context: Context): Uri = "android.resource://${context.packageName}/${R.raw.fairylight_alarm}".toUri()

        /** The ringing channels that exist on this phone, by id, with the importance each has now (the user may lower it). */
        fun channelImportances(manager: NotificationManager): Map<String, Int> = manager.notificationChannels
            .filter { it.id == CHANNEL_ID || it.id == APP_VIBRATES_CHANNEL_ID || isSoundChannel(it.id) }
            .associate { it.id to it.importance }

        private fun isSoundChannel(id: String) = id == PHONE_ALARM_CHANNEL_ID || id == APP_SOUND_CHANNEL_ID || id.startsWith(SOUND_CHANNEL_PREFIX)

        /** The app plays the alert sound itself, so this channel only vibrates. */
        private const val CHANNEL_ID = "alert_ringing"
        /** Neither sound nor vibration: the app does both itself. */
        private const val APP_VIBRATES_CHANNEL_ID = "alert_ringing_app"
        /** The vibrate-only channel of older app versions; removed so it is not left over. */
        private const val OLD_VIBRATE_CHANNEL_ID = "alerts_vibrate"
        /** Channels with the alert sound, used only when the app may not play it (ensureSoundChannel). */
        private const val PHONE_ALARM_CHANNEL_ID = "alerts"
        private const val APP_SOUND_CHANNEL_ID = "alerts_app_sound"
        private const val SOUND_CHANNEL_PREFIX = "alerts_sound_"
        /** How the alert sound plays: as an alarm, on the alarm volume, heard in silent and vibrate mode. */
        internal val ALARM: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        private val VIBRATION = longArrayOf(0, 600, 300, 600, 300, 600)
        private const val NOTIFICATION_ID = 4
    }
}

/** How an alert rings on this phone right now. */
enum class RingingHow {
    QUIET,

    /** The app plays the sound itself; the notification only vibrates. */
    APP_SOUND,

    /** The notification's sound channel plays the sound, as the app may not play it. */
    NOTIFICATION_SOUND,

    /** Vibration only, by the alert settings or the phone's silent mode. */
    VIBRATION,

    /** An alert muted on this phone is shown quietly. */
    MUTED,

    /** An alert is open, but Android does not let the app show its notification, so nothing rings. */
    NOT_ALLOWED,
}

/** What [AlertRinger] does, for the debug screen; [audioFocus] is how its last try to play the sound went, null before the first. */
data class RingingState(val how: RingingHow = RingingHow.QUIET, val audioFocus: AudioFocus? = null)

/** How the app's last try to play the alert sound itself went. */
enum class AudioFocus {
    GRANTED,

    /** Android granted audio focus, but no sound could play, so the notification carries the sound. */
    GRANTED_NOTHING_PLAYED,

    REFUSED,
}

/** The quietest alarm volume step that still makes a sound. */
internal fun lowestAudibleAlarmVolume(audio: AudioManager): Int {
    val min = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) audio.getStreamMinVolume(AudioManager.STREAM_ALARM) else 0
    return min.coerceAtLeast(1)
}
