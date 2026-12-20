package fairylight.sunken.dev.ui.setup

import android.os.Build
import android.os.PowerManager
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.sunken.dev.settings.SettingsRepository
import fairylight.sunken.dev.setup.SetupChecker
import fairylight.sunken.dev.setup.SetupStep
import fairylight.sunken.dev.setup.requiredPermissions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class SetupStatusHolderTest {
    @get:Rule
    val rule = createComposeRule()

    @get:Rule
    val tmp = TemporaryFolder()

    private val storeScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val settings by lazy {
        SettingsRepository(PreferenceDataStoreFactory.create(scope = storeScope) { tmp.root.resolve("settings.preferences_pb") })
    }

    @After
    fun tearDown() = runBlocking { storeScope.coroutineContext.job.cancelAndJoin() }

    private val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val power = shadowOf(app.getSystemService(PowerManager::class.java))

    private fun holderWithEverythingElseDone(): SetupStatusHolder {
        everythingElseDone()
        return SetupStatusHolder(SetupChecker(app))
    }

    private fun everythingElseDone() {
        shadowOf(app).grantPermissions(*requiredPermissions(Build.VERSION.SDK_INT).toTypedArray())
        shadowOf(app.getSystemService(android.bluetooth.BluetoothManager::class.java).adapter).setState(android.bluetooth.BluetoothAdapter.STATE_ON)
        shadowOf(app.getSystemService(android.location.LocationManager::class.java)).setLocationEnabled(true)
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

    @Test
    fun losing_focus_reads_nothing_but_a_confirmed_vendor_step_does() {
        val holder = holderWithEverythingElseDone()
        power.setIgnoringBatteryOptimizations(app.packageName, true)
        holder.refreshIfStale(windowFocused = false, vendorStepConfirmed = false)
        assertEquals(SetupStep.READY, holder.step)
        power.setIgnoringBatteryOptimizations(app.packageName, false)

        holder.refreshIfStale(windowFocused = false, vendorStepConfirmed = false)
        assertEquals(SetupStep.READY, holder.step)
        holder.refreshIfStale(windowFocused = false, vendorStepConfirmed = true)

        assertEquals(SetupStep.BATTERY, holder.step)
    }

    @Test
    fun the_status_is_read_at_once_even_before_the_window_has_focus() {
        everythingElseDone()
        val checker = SetupChecker(app)
        lateinit var holder: SetupStatusHolder
        rule.setContent {
            val window = LocalWindowInfo.current
            val unfocused = remember(window) { object : WindowInfo by window { override val isWindowFocused get() = false } }
            CompositionLocalProvider(LocalWindowInfo provides unfocused) {
                holder = rememberSetupStatus(checker, settings)
            }
        }
        rule.waitForIdle()

        assertNotNull(holder.status)
    }

    @Test
    fun the_status_is_read_again_when_the_window_regains_focus() {
        everythingElseDone()
        val checker = SetupChecker(app)
        power.setIgnoringBatteryOptimizations(app.packageName, true)
        var focused by mutableStateOf(true)
        lateinit var holder: SetupStatusHolder
        rule.setContent {
            val window = LocalWindowInfo.current
            val focusable = remember(window) { object : WindowInfo by window { override val isWindowFocused get() = focused } }
            CompositionLocalProvider(LocalWindowInfo provides focusable) {
                holder = rememberSetupStatus(checker, settings)
            }
        }
        rule.waitForIdle()
        assertEquals(SetupStep.READY, holder.step)

        power.setIgnoringBatteryOptimizations(app.packageName, false)
        focused = false
        rule.waitForIdle()
        assertEquals(SetupStep.READY, holder.step)
        focused = true
        rule.waitForIdle()

        assertEquals(SetupStep.BATTERY, holder.step)
    }

    @Test
    fun switching_bluetooth_off_is_seen_at_once_with_the_window_in_focus() {
        everythingElseDone()
        power.setIgnoringBatteryOptimizations(app.packageName, true)
        val checker = SetupChecker(app)
        lateinit var holder: SetupStatusHolder
        rule.setContent {
            val window = LocalWindowInfo.current
            val focused = remember(window) { object : WindowInfo by window { override val isWindowFocused get() = true } }
            CompositionLocalProvider(LocalWindowInfo provides focused) {
                holder = rememberSetupStatus(checker, settings)
            }
        }
        rule.waitForIdle()
        assertEquals(SetupStep.READY, holder.step)

        shadowOf(app.getSystemService(android.bluetooth.BluetoothManager::class.java).adapter).setState(android.bluetooth.BluetoothAdapter.STATE_OFF)
        app.sendBroadcast(android.content.Intent(android.bluetooth.BluetoothAdapter.ACTION_STATE_CHANGED).setPackage(app.packageName))
        shadowOf(android.os.Looper.getMainLooper()).idle()
        rule.waitForIdle()

        assertEquals(SetupStep.BLUETOOTH, holder.step)
    }
}
