package fairylight.sunken.dev.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class SettingsRepository(private val dataStore: DataStore<Preferences>) {
    val setupDone: Flow<Boolean> = flag(SETUP_DONE)
    val tutorialDone: Flow<Boolean> = flag(TUTORIAL_DONE)
    val vendorStepConfirmed: Flow<Boolean> = flag(VENDOR_STEP_CONFIRMED)

    suspend fun setSetupDone(value: Boolean) = set(SETUP_DONE, value)
    suspend fun setTutorialDone(value: Boolean) = set(TUTORIAL_DONE, value)
    suspend fun setVendorStepConfirmed(value: Boolean) = set(VENDOR_STEP_CONFIRMED, value)

    private fun flag(key: Preferences.Key<Boolean>): Flow<Boolean> = dataStore.data.map { it[key] ?: false }

    private suspend fun set(key: Preferences.Key<Boolean>, value: Boolean) {
        dataStore.edit { it[key] = value }
    }

    private companion object {
        val SETUP_DONE = booleanPreferencesKey("setup_done")
        val TUTORIAL_DONE = booleanPreferencesKey("tutorial_done")
        val VENDOR_STEP_CONFIRMED = booleanPreferencesKey("vendor_step_confirmed")
    }
}
