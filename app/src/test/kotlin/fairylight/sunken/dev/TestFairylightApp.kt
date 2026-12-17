package fairylight.sunken.dev

import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.aead.PredefinedAeadParameters
import fairylight.sunken.dev.crypto.EventKeys

/**
 * Robolectric has no Android Keystore; tests store events with an in-memory key instead. Widgets
 * are left to the tests, which drive them with a container on virtual time.
 */
class TestFairylightApp : FairylightApp() {
    override fun keepCallWidgetsUpdated() = Unit

    override fun storageAead(): Aead? = KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM, EventKeys.config)
        .getPrimitive(EventKeys.config, Aead::class.java)
}
