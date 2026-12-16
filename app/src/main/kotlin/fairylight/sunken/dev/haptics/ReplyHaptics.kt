package fairylight.sunken.dev.haptics

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** Silent feedback for the guest: replies are felt, never heard or seen by others. */
interface ReplyHaptics {
    fun received()
    fun coming()
}

object NoReplyHaptics : ReplyHaptics {
    override fun received() = Unit

    override fun coming() = Unit
}

class VibratorReplyHaptics(context: Context) : ReplyHaptics {
    private val vibrator = systemVibrator(context)

    override fun received() = vibrator.play(RECEIVED)

    override fun coming() = vibrator.play(COMING)

    companion object {
        val RECEIVED = longArrayOf(0, 80, 120, 80)
        val COMING = longArrayOf(0, 300, 100, 300)
    }
}

/** The lock-screen tile's feedback: armed by a first tap, and the call sent; each unlike the replies. */
class TileHaptics(context: Context) {
    private val vibrator = systemVibrator(context)

    fun armed() = vibrator.play(ARMED)

    fun sent() = vibrator.play(SENT)

    companion object {
        val ARMED = longArrayOf(0, 40)
        val SENT = longArrayOf(0, 500)
    }
}

private fun systemVibrator(context: Context): Vibrator =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.getSystemService(VibratorManager::class.java).defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Vibrator::class.java)
    }

private fun Vibrator.play(pattern: LongArray) {
    if (hasVibrator()) vibrate(VibrationEffect.createWaveform(pattern, -1))
}
