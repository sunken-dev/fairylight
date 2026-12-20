package fairylight.sunken.dev.team

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Plays the app's alarm sound on the Alert sound page. It plays as an alarm, like a real alert:
 * on the alarm volume, so it is heard even with the phone on silent or vibrate. An alarm volume
 * of 0 is raised to the lowest step while the preview plays, as for a real alert. An alert that
 * starts ringing stops the preview first (AlertRinger's beforeRinging), so only the ringer then
 * changes the alarm volume.
 */
class AlarmPreview(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private var player: MediaPlayer? = null
    /** The sound's length in milliseconds, known once the player is prepared; 0 until then. */
    private var length = 0
    /** The alarm volume this preview raised a silent alarm volume to; null when it left it alone. */
    private var raisedTo: Int? = null
    private val _playing = MutableStateFlow(false)

    /** True from the tap on play until the sound ends or is stopped. */
    val playing: StateFlow<Boolean> = _playing.asStateFlow()

    /** Plays the sound once from the start, stopping a preview still playing. */
    @Synchronized
    fun play() {
        stop()
        raiseSilentVolume()
        player = try {
            MediaPlayer().apply {
                setAudioAttributes(ATTRIBUTES)
                setDataSource(context, AlertRinger.appSound(context))
                setOnPreparedListener { prepared ->
                    synchronized(this@AlarmPreview) {
                        if (prepared === player) {
                            length = prepared.duration
                            prepared.start()
                        }
                    }
                }
                setOnCompletionListener { this@AlarmPreview.stop() }
                setOnErrorListener { _, _, _ ->
                    this@AlarmPreview.stop()
                    true
                }
                prepareAsync()
            }
        } catch (_: Exception) {
            // A preview that cannot play is no reason to crash the settings page.
            restoreVolume()
            null
        }
        _playing.value = player != null
    }

    @Synchronized
    fun stop() {
        player?.release()
        player = null
        length = 0
        restoreVolume()
        _playing.value = false
    }

    /** How much of the sound has played, from 0 to 1; 0 until it has started. Only reads. */
    @Synchronized
    fun progress(): Float {
        val current = player ?: return 0f
        if (length <= 0) return 0f
        return try {
            (current.currentPosition.toFloat() / length).coerceIn(0f, 1f)
        } catch (_: IllegalStateException) {
            0f
        }
    }

    private fun raiseSilentVolume() {
        if (audio.getStreamVolume(AudioManager.STREAM_ALARM) != 0) return
        val lowest = lowestAudibleAlarmVolume(audio)
        setAlarmVolume(lowest)
        raisedTo = lowest
    }

    /** Sets a raised alarm volume back to 0, unless it was changed meanwhile, e.g. by a ringing alert. */
    private fun restoreVolume() {
        if (raisedTo != null && audio.getStreamVolume(AudioManager.STREAM_ALARM) == raisedTo) setAlarmVolume(0)
        raisedTo = null
    }

    private fun setAlarmVolume(volume: Int) {
        try {
            audio.setStreamVolume(AudioManager.STREAM_ALARM, volume, 0)
        } catch (_: SecurityException) {
            // Some phones refuse volume changes in Do Not Disturb; the preview then plays at the set volume.
        }
    }

    companion object {
        val ATTRIBUTES: AudioAttributes = AlertRinger.ALARM
    }
}
