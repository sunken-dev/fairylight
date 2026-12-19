package fairylight.sunken.dev.ui.setup

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class AskForUwbTest {
    @get:Rule
    val rule = createComposeRule()

    @get:Rule
    val tmp = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val storeScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val settings by lazy {
        SettingsRepository(PreferenceDataStoreFactory.create(scope = storeScope) { tmp.root.resolve("settings.preferences_pb") })
    }

    @After
    fun tearDown() = runBlocking { storeScope.coroutineContext.job.cancelAndJoin() }

    /** Takes permission requests instead of showing them; [answer] is the user's answer to the last one. */
    private class FakeRegistry : ActivityResultRegistry() {
        val asked = mutableListOf<Any?>()
        private var lastRequest = -1

        override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
            asked += input
            lastRequest = requestCode
        }

        fun answer(granted: Boolean) = dispatchResult(lastRequest, granted)
    }

    private fun askedInSettings() = runBlocking { settings.uwbPermissionAsked.first() }

    private fun onUwbPhone(registry: FakeRegistry): @Composable () -> Unit {
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_UWB, true)
        val checker = SetupChecker(app)
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry: ActivityResultRegistry = registry
        }
        return { CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) { AskForUwbOnce(checker, settings) } }
    }

    @Test
    fun uwb_ranging_is_asked_and_counts_as_asked_only_once_answered() {
        val registry = FakeRegistry()
        rule.setContent(onUwbPhone(registry))
        rule.waitUntil(5_000) { registry.asked.isNotEmpty() }
        val askedBeforeTheAnswer = askedInSettings()

        registry.answer(granted = false)
        rule.waitUntil(5_000) { askedInSettings() }

        assertEquals(listOf<Any?>(Manifest.permission.UWB_RANGING), registry.asked)
        assertFalse(askedBeforeTheAnswer)
    }

    @Test
    fun never_asks_once_the_answer_is_stored() {
        runBlocking { settings.setUwbPermissionAsked(true) }
        val registry = FakeRegistry()
        val ask = onUwbPhone(registry)
        var stored: Boolean? = null
        rule.setContent {
            ask()
            val asked = settings.uwbPermissionAsked.collectAsStateWithLifecycle(initialValue = null).value
            SideEffect { stored = asked }
        }

        rule.waitUntil(5_000) { stored == true }
        rule.waitForIdle()

        assertEquals(emptyList<Any?>(), registry.asked)
    }

    @Test
    fun a_request_still_open_is_not_asked_again_when_the_screen_is_rebuilt() {
        val registry = FakeRegistry()
        val restoration = StateRestorationTester(rule)
        restoration.setContent(onUwbPhone(registry))
        rule.waitUntil(5_000) { registry.asked.isNotEmpty() }

        restoration.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        registry.answer(granted = true)
        rule.waitUntil(5_000) { askedInSettings() }

        assertEquals(1, registry.asked.size)
    }
}
