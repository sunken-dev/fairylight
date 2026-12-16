package fairylight.sunken.dev.team

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.core.content.ContextCompat

/** A team phone's or beacon's battery as its heartbeat reports it. */
data class BatteryLevel(val percent: Int, val charging: Boolean)

/** The battery now, from Android's sticky battery broadcast; null when Android does not know it. */
fun readBattery(context: Context): BatteryLevel? {
    val intent = ContextCompat.registerReceiver(context, null, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        ?: return null
    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
    if (level < 0 || scale <= 0) return null
    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
    return BatteryLevel((level * 100 / scale).coerceIn(0, 100), charging)
}
