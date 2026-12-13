package fairylight.sunken.dev

import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.aead.PredefinedAeadParameters
import fairylight.sunken.dev.crypto.EventKeys

/** Robolectric has no Android Keystore; tests store events with an in-memory key instead. */
class TestFairylightApp : FairylightApp() {
    override fun storageAead(): Aead? = KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM, EventKeys.config)
        .getPrimitive(EventKeys.config, Aead::class.java)
}
