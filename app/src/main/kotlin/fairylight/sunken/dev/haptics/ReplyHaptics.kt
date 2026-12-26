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
    fun resolved()
}

object NoReplyHaptics : ReplyHaptics {
    override fun received() = Unit

    override fun coming() = Unit

    override fun resolved() = Unit
}

class VibratorReplyHaptics(context: Context) : ReplyHaptics {
    private val vibrator = systemVibrator(context)

    override fun received() = vibrator.play(RECEIVED)

    override fun coming() = vibrator.play(COMING)

    override fun resolved() = vibrator.play(RESOLVED)

    companion object {
        val RECEIVED = longArrayOf(0, 80, 120, 80)
        val COMING = longArrayOf(0, 300, 100, 300)
        val RESOLVED = longArrayOf(0, 80, 120, 80, 120, 300)
    }
}

/**
 * The feedback of a call leaving the phone, the same from the firefly and from the lock screen;
 * unlike the team's replies. A vibration of its own, so it is felt even with touch feedback off.
 */
class SentHaptics(context: Context) {
    private val vibrator = systemVibrator(context)

    fun sent() = vibrator.play(SENT)

    companion object {
        val SENT = longArrayOf(0, 500)
    }
}

/** Warmer, colder and on target on the Find screen, each felt in its own way, also with touch feedback off. */
class TrendHaptics(context: Context) {
    private val vibrator = systemVibrator(context)

    fun warmer() = vibrator.play(WARMER)

    fun colder() = vibrator.play(COLDER)

    fun onTarget() = vibrator.play(ON_TARGET)

    companion object {
        /** Three quick ticks. */
        val WARMER = longArrayOf(0, 30, 60, 30, 60, 30)

        /** One longer, dull buzz. */
        val COLDER = longArrayOf(0, 220)

        /** One short tick: the arrow points straight at the phone. */
        val ON_TARGET = longArrayOf(0, 25)
    }
}

internal fun systemVibrator(context: Context): Vibrator =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.getSystemService(VibratorManager::class.java).defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Vibrator::class.java)
    }

private fun Vibrator.play(pattern: LongArray) {
    if (hasVibrator()) vibrate(VibrationEffect.createWaveform(pattern, -1))
}
