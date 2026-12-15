package fairylight.sunken.dev.team

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer

/**
 * Plays the app's alarm sound on the Alert sound page. It plays as an alarm, like a real alert:
 * on the alarm volume, so it is heard even with the phone on silent or vibrate.
 */
class AlarmPreview(private val context: Context) {
    private var player: MediaPlayer? = null

    /** Plays the sound once from the start, stopping a preview still playing. */
    fun play() {
        stop()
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
            null
        }
    }

    fun stop() {
        player?.release()
        player = null
    }

    companion object {
        val ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    }
}
