package fairylight.sunken.dev.event

import android.content.Context
import androidx.core.content.edit
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplate
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.aead.PredefinedAeadParameters
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import fairylight.sunken.dev.crypto.EventKeys
import java.io.IOException
import java.security.GeneralSecurityException

/**
 * Encryption for data at rest. Its key is wrapped by a key in the Android Keystore, so a
 * copy of the app's files is useless on another device. Null when the Keystore cannot be
 * used: Tink would then keep the key unprotected, so nothing is stored at all.
 */
fun keystoreAead(context: Context): Aead? = try {
    // AndroidKeysetManager creates its keyset through Tink's registry.
    AeadConfig.register()
    val manager = AndroidKeysetManager.Builder()
        .withSharedPref(context, PREFS_KEY, PREFS_FILE)
        .withKeyTemplate(KeyTemplate.createFrom(PredefinedAeadParameters.AES256_GCM))
        .withMasterKeyUri("android-keystore://fairylight_event_master")
        .build()
    if (manager.isUsingKeystore) manager.keysetHandle.getPrimitive(EventKeys.config, Aead::class.java) else null
} catch (_: GeneralSecurityException) {
    // The stored key cannot be unwrapped any more (e.g. the Keystore entry was lost):
    // start over without stored events rather than failing at every start.
    context.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE).edit { clear() }
    null
} catch (_: IOException) {
    null
}

private const val PREFS_FILE = "fairylight_keys"
private const val PREFS_KEY = "fairylight_storage_keyset"
