package fairylight.sunken.dev.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SettingsRepositoryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun <T> withRepository(block: suspend (SettingsRepository) -> T): T {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val store = PreferenceDataStoreFactory.create(scope = scope) { tmp.root.resolve("settings.preferences_pb") }
        return try {
            runBlocking { block(SettingsRepository(store)) }
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun flags_default_false() = withRepository { repo ->
        assertFalse(repo.setupDone.first())
        assertFalse(repo.tutorialDone.first())
        assertFalse(repo.vendorStepConfirmed.first())
    }

    @Test
    fun flags_persist_across_instances() {
        withRepository { repo ->
            repo.setSetupDone(true)
            repo.setTutorialDone(true)
            repo.setVendorStepConfirmed(true)
        }
        withRepository { repo ->
            assertTrue(repo.setupDone.first())
            assertTrue(repo.tutorialDone.first())
            assertTrue(repo.vendorStepConfirmed.first())
        }
    }
}
