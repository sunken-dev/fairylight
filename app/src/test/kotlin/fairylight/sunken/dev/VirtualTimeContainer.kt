package fairylight.sunken.dev

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.aead.PredefinedAeadParameters
import fairylight.core.MonotonicClock
import fairylight.core.aware.AwarePort
import fairylight.sunken.dev.crypto.EventKeys
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.TestDispatcher
import java.io.File

fun newTestAead(): Aead = KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM, EventKeys.config)
    .getPrimitive(EventKeys.config, Aead::class.java)

/**
 * An [AppContainer] on [dispatcher]'s virtual time, with its settings and stored files in [storageDir]
 * (never the app's files folder, which the app's own container reads); cancelling [job] ends all its work. [wallClock] defaults to [wallStart] plus the virtual time passed.
 */
fun virtualTimeContainer(
    context: Context,
    dispatcher: TestDispatcher,
    job: Job,
    storageDir: File,
    storageAead: () -> Aead? = { newTestAead() },
    onEventEnded: (String) -> Unit = {},
    wallStart: Long = 1_000_000_000_000L,
    wallClock: () -> Long = { wallStart + dispatcher.scheduler.currentTime },
    wifiPort: AwarePort<*>? = null,
) = AppContainer(
    context,
    storageAead,
    onEventEnded,
    scopeContext = dispatcher + job,
    io = dispatcher,
    clock = MonotonicClock { dispatcher.scheduler.currentTime },
    wallClock = wallClock,
    settingsStore = PreferenceDataStoreFactory.create(scope = CoroutineScope(dispatcher + job)) { storageDir.resolve("settings.preferences_pb") },
    filesDir = storageDir,
    wifiPort = wifiPort,
)
