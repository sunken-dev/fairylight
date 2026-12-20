package fairylight.sunken.dev.team

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer

/**
 * Plays the app's alarm sound on the Alert sound page. It plays as an alarm, like a real alert:
 * on the alarm volume, so it is heard even with the phone on silent or vibrate. An alarm volume
 * of 0 is raised to the lowest step while the preview plays, as for a real alert.
 */
class AlarmPreview(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private var player: MediaPlayer? = null
    private var volumeBefore: Int? = null

    /** Plays the sound once from the start, stopping a preview still playing. */
    fun play() {
        stop()
        raiseSilentVolume()
        player = try {
            MediaPlayer().apply {
                setAudioAttributes(ATTRIBUTES)
                setDataSource(context, AlertRinger.appSound(context))
                setOnPreparedListener { it.start() }
                setOnCompletionListener { stop() }
                prepareAsync()
            }
        } catch (_: Exception) {
            // A preview that cannot play is no reason to crash the settings page.
            restoreVolume()
            null
        }
    }

    fun stop() {
        player?.release()
        player = null
        restoreVolume()
    }

    private fun raiseSilentVolume() {
        if (audio.getStreamVolume(AudioManager.STREAM_ALARM) != 0) return
        volumeBefore = 0
        setAlarmVolume(lowestAudibleAlarmVolume(audio))
    }

    private fun restoreVolume() {
        volumeBefore?.let(::setAlarmVolume)
        volumeBefore = null
    }

    private fun setAlarmVolume(volume: Int) {
        try {
            audio.setStreamVolume(AudioManager.STREAM_ALARM, volume, 0)
        } catch (_: SecurityException) {
            // Some phones refuse volume changes in Do Not Disturb; the preview then plays at the set volume.
        }
    }

    companion object {
        val ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    }
}
