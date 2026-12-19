package fairylight.sunken.dev.ui.setup

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.core.app.ActivityOptionsCompat
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.sunken.dev.settings.SettingsRepository
import fairylight.sunken.dev.setup.SetupChecker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.util.ReflectionHelpers

@RunWith(AndroidJUnit4::class)
class AskForOptionalRadiosTest {
    @get:Rule
    val rule = createComposeRule()

    @get:Rule
    val tmp = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val storeScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val settings by lazy {
        SettingsRepository(PreferenceDataStoreFactory.create(scope = storeScope) { tmp.root.resolve("settings.preferences_pb") })
    }

    private val imageSdk = Build.VERSION.SDK_INT

    /** Every test runs as on Android 13, where both optional radios have a runtime permission. */
    @Before
    fun runOnAndroid13() = ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", Build.VERSION_CODES.TIRAMISU)

    @After
    fun tearDown() {
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", imageSdk)
        runBlocking { storeScope.coroutineContext.job.cancelAndJoin() }
    }

    /** Takes permission requests instead of showing them; [answer] is the user's answer to the last one. */
    private class FakeRegistry : ActivityResultRegistry() {
        val asked = mutableListOf<List<String>>()
        private var lastRequest = -1

        @Suppress("UNCHECKED_CAST")
        override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
            asked += (input as Array<String>).toList()
            lastRequest = requestCode
        }

        fun answer(granted: Boolean) = dispatchResult(lastRequest, asked.last().associateWith { granted })
    }

    private fun uwbAsked() = runBlocking { settings.uwbPermissionAsked.first() }

    private fun wifiAsked() = runBlocking { settings.wifiPermissionAsked.first() }

    private fun onPhoneWith(registry: FakeRegistry, uwb: Boolean = true, wifi: Boolean = true): @Composable () -> Unit {
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_UWB, uwb)
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_WIFI_AWARE, wifi)
        val checker = SetupChecker(app)
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry: ActivityResultRegistry = registry
        }
        return { CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) { AskForOptionalRadiosOnce(checker, settings) } }
    }

    @Test
    fun the_event_home_asks_for_missing_optional_radio_permissions_once() {
        val registry = FakeRegistry()
        rule.setContent(onPhoneWith(registry))
        rule.waitUntil(5_000) { registry.asked.isNotEmpty() }
        val askedBeforeTheAnswer = uwbAsked() || wifiAsked()

        registry.answer(granted = false)
        rule.waitUntil(5_000) { uwbAsked() && wifiAsked() }
        rule.waitForIdle()

        assertEquals(
            listOf(listOf(Manifest.permission.UWB_RANGING, Manifest.permission.NEARBY_WIFI_DEVICES)),
            registry.asked,
        )
        assertFalse(askedBeforeTheAnswer)
    }

    @Test
    fun uwb_ranging_is_asked_and_counts_as_asked_only_once_answered() {
        val registry = FakeRegistry()
        rule.setContent(onPhoneWith(registry, wifi = false))
        rule.waitUntil(5_000) { registry.asked.isNotEmpty() }
        val askedBeforeTheAnswer = uwbAsked()

        registry.answer(granted = false)
        rule.waitUntil(5_000) { uwbAsked() }

        assertEquals(listOf(listOf(Manifest.permission.UWB_RANGING)), registry.asked)
        assertFalse(askedBeforeTheAnswer)
        assertFalse(wifiAsked())
    }

    @Test
    fun never_asks_once_the_answer_is_stored() {
        runBlocking { settings.setUwbPermissionAsked(true) }
        val registry = FakeRegistry()
        val ask = onPhoneWith(registry, wifi = false)
        var stored: Boolean? = null
        rule.setContent {
            ask()
            val asked = settings.uwbPermissionAsked.collectAsStateWithLifecycle(initialValue = null).value
            SideEffect { stored = asked }
        }

        rule.waitUntil(5_000) { stored == true }
        rule.waitForIdle()

        assertEquals(emptyList<List<String>>(), registry.asked)
    }

    @Test
    fun only_the_missing_permission_is_asked_and_only_it_counts_as_asked() {
        val registry = FakeRegistry()
        rule.setContent(onPhoneWith(registry, uwb = false))
        rule.waitUntil(5_000) { registry.asked.isNotEmpty() }

        registry.answer(granted = true)
        rule.waitUntil(5_000) { wifiAsked() }

        assertEquals(listOf(listOf(Manifest.permission.NEARBY_WIFI_DEVICES)), registry.asked)
        assertFalse(uwbAsked())
    }

    @Test
    fun a_permission_already_asked_is_left_out_of_a_later_request() {
        runBlocking { settings.setUwbPermissionAsked(true) }
        val registry = FakeRegistry()
        rule.setContent(onPhoneWith(registry))
        rule.waitUntil(5_000) { registry.asked.isNotEmpty() }

        assertEquals(listOf(listOf(Manifest.permission.NEARBY_WIFI_DEVICES)), registry.asked)
    }

    @Test
    fun never_asks_once_the_answers_are_stored() {
        runBlocking {
            settings.setUwbPermissionAsked(true)
            settings.setWifiPermissionAsked(true)
        }
        val registry = FakeRegistry()
        val ask = onPhoneWith(registry)
        var stored: Boolean? = null
        rule.setContent {
            ask()
            val asked = settings.wifiPermissionAsked.collectAsStateWithLifecycle(initialValue = null).value
            SideEffect { stored = asked }
        }

        rule.waitUntil(5_000) { stored == true }
        rule.waitForIdle()

        assertEquals(emptyList<List<String>>(), registry.asked)
    }

    @Test
    fun a_request_still_open_is_not_asked_again_when_the_screen_is_rebuilt() {
        val registry = FakeRegistry()
        val restoration = StateRestorationTester(rule)
        restoration.setContent(onPhoneWith(registry))
        rule.waitUntil(5_000) { registry.asked.isNotEmpty() }

        restoration.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        registry.answer(granted = true)
        rule.waitUntil(5_000) { uwbAsked() && wifiAsked() }

        assertEquals(1, registry.asked.size)
    }
}
