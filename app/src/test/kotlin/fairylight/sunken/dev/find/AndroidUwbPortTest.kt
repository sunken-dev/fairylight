package fairylight.sunken.dev.find

import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.util.ReflectionHelpers

/**
 * The factory reads Build.VERSION.SDK_INT, so each test sets the version it means on the default
 * Robolectric image; other images would have to be downloaded for these few checks.
 */
@RunWith(AndroidJUnit4::class)
class AndroidUwbPortTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val imageSdk = Build.VERSION.SDK_INT

    @After
    fun restoreSdk() = runningOn(imageSdk)

    private fun runningOn(sdk: Int) = ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", sdk)

    private fun withUwbHardware() = shadowOf(context.packageManager).setSystemFeature(PackageManager.FEATURE_UWB, true)

    @Test
    fun a_phone_without_uwb_has_no_port() {
        runningOn(Build.VERSION_CODES.S)

        val port = androidUwbPort(context) {}

        assertNull(port)
    }

    @Test
    fun a_phone_with_uwb_before_android_12_has_no_port() {
        runningOn(Build.VERSION_CODES.R)
        withUwbHardware()

        val port = androidUwbPort(context) {}

        assertNull(port)
    }

    @Test
    fun a_phone_with_uwb_offers_no_session_without_the_uwb_permission() = runTest {
        runningOn(Build.VERSION_CODES.S)
        withUwbHardware()

        val port = androidUwbPort(context) {}

        assertNotNull(port)
        assertNull(port!!.controlee())
        assertNull(port.controller())
    }
}
