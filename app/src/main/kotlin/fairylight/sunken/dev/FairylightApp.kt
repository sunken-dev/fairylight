package fairylight.sunken.dev

import android.app.Application
import androidx.annotation.VisibleForTesting
import com.google.crypto.tink.Aead
import fairylight.sunken.dev.event.keystoreAead
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

open class FairylightApp : Application() {
    /** Created at the start; tests put in one on virtual time. */
    lateinit var container: AppContainer
        @VisibleForTesting internal set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this, ::storageAead)
        container.appScope.launch {
            while (isActive) {
                container.wipeIfExpired()
                delay(WIPE_CHECK_MILLIS)
            }
        }
    }

    /** Key for data at rest, backed by the Android Keystore; null when that is unavailable. */
    protected open fun storageAead(): Aead? = keystoreAead(this)

    private companion object {
        const val WIPE_CHECK_MILLIS = 5 * 60 * 1_000L
    }
}
