package fairylight.sunken.dev.find

import android.app.Application
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class AndroidUwbPortTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun a_phone_without_uwb_has_no_port() {
        val port = androidUwbPort(context) {}

        assertNull(port)
    }

    @Test
    fun a_phone_with_uwb_offers_no_session_without_the_uwb_permission() = runTest {
        shadowOf(context.packageManager).setSystemFeature(PackageManager.FEATURE_UWB, true)

        val port = androidUwbPort(context) {}

        assertNotNull(port)
        assertNull(port!!.controlee())
    }
}
