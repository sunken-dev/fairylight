package fairylight.sunken.dev.team

import android.content.Intent
import android.os.BatteryManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BatteryReaderTest {
    private val app = ApplicationProvider.getApplicationContext<android.app.Application>()

    private fun battery(level: Int, scale: Int, status: Int) {
        @Suppress("DEPRECATION")
        app.sendStickyBroadcast(
            Intent(Intent.ACTION_BATTERY_CHANGED)
                .putExtra(BatteryManager.EXTRA_LEVEL, level)
                .putExtra(BatteryManager.EXTRA_SCALE, scale)
                .putExtra(BatteryManager.EXTRA_STATUS, status),
        )
    }

    @Test
    fun reads_the_level_in_percent_and_whether_it_charges() {
        battery(17, 50, BatteryManager.BATTERY_STATUS_CHARGING)
        assertEquals(BatteryLevel(34, charging = true), readBattery(app))
        battery(100, 100, BatteryManager.BATTERY_STATUS_FULL)
        assertEquals(BatteryLevel(100, charging = true), readBattery(app))
        battery(15, 100, BatteryManager.BATTERY_STATUS_DISCHARGING)
        assertEquals(BatteryLevel(15, charging = false), readBattery(app))
    }

    @Test
    fun an_unknown_level_is_not_reported() {
        battery(-1, 100, BatteryManager.BATTERY_STATUS_UNKNOWN)
        assertEquals(null, readBattery(app))
        battery(50, 0, BatteryManager.BATTERY_STATUS_CHARGING)
        assertEquals(null, readBattery(app))
    }

    @Test
    fun without_a_status_the_phone_counts_as_not_charging() {
        @Suppress("DEPRECATION")
        app.sendStickyBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_LEVEL, 40).putExtra(BatteryManager.EXTRA_SCALE, 100))
        assertEquals(BatteryLevel(40, charging = false), readBattery(app))
    }
}
