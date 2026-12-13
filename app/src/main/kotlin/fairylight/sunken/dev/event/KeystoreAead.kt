package fairylight.sunken.dev.event

import android.content.Context
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplate
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.aead.PredefinedAeadParameters
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import fairylight.sunken.dev.crypto.EventKeys

/**
 * Encryption for data at rest. Its key is wrapped by a key in the Android Keystore, so a
 * copy of the app's files is useless on another device. Null when the Keystore cannot be
 * used: Tink would then keep the key unprotected, so nothing is stored at all.
 */
fun keystoreAead(context: Context): Aead? {
    // AndroidKeysetManager creates its keyset through Tink's registry.
    AeadConfig.register()
    val manager = AndroidKeysetManager.Builder()
        .withSharedPref(context, "fairylight_storage_keyset", "fairylight_keys")
        .withKeyTemplate(KeyTemplate.createFrom(PredefinedAeadParameters.AES256_GCM))
        .withMasterKeyUri("android-keystore://fairylight_event_master")
        .build()
    if (!manager.isUsingKeystore) return null
    return manager.keysetHandle.getPrimitive(EventKeys.config, Aead::class.java)
}
