package fairylight.sunken.dev.ui.setup

import android.os.Build
import android.os.PowerManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.sunken.dev.setup.SetupChecker
import fairylight.sunken.dev.setup.SetupStep
import fairylight.sunken.dev.setup.requiredPermissions
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class SetupStatusHolderTest {
    private val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val power = shadowOf(app.getSystemService(PowerManager::class.java))

    private fun holderWithEverythingElseDone(): SetupStatusHolder {
        shadowOf(app).grantPermissions(*requiredPermissions(Build.VERSION.SDK_INT).toTypedArray())
        shadowOf(app.getSystemService(android.bluetooth.BluetoothManager::class.java).adapter).setState(android.bluetooth.BluetoothAdapter.STATE_ON)
        shadowOf(app.getSystemService(android.location.LocationManager::class.java)).setLocationEnabled(true)
        return SetupStatusHolder(SetupChecker(app))
    }

    @Test
    fun the_battery_step_returns_when_optimization_is_turned_back_on() {
        val holder = holderWithEverythingElseDone()
        power.setIgnoringBatteryOptimizations(app.packageName, true)
        holder.refresh()
        assertEquals(SetupStep.READY, holder.step)

        power.setIgnoringBatteryOptimizations(app.packageName, false)
        holder.refresh()

        assertEquals(SetupStep.BATTERY, holder.step)
    }

    @Test
    fun the_battery_step_goes_away_when_optimization_is_turned_off() {
        val holder = holderWithEverythingElseDone()
        power.setIgnoringBatteryOptimizations(app.packageName, false)
        holder.refresh()
        assertEquals(SetupStep.BATTERY, holder.step)

        power.setIgnoringBatteryOptimizations(app.packageName, true)
        holder.refresh()

        assertEquals(SetupStep.READY, holder.step)
    }
}
