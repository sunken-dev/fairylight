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
    private val vibrator: Vibrator =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }

    override fun received() = vibrate(longArrayOf(0, 80, 120, 80))

    override fun coming() = vibrate(longArrayOf(0, 300, 100, 300))

    private fun vibrate(pattern: LongArray) {
        if (vibrator.hasVibrator()) vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
    }
}
