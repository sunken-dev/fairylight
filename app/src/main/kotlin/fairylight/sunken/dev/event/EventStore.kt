package fairylight.sunken.dev.event

import com.google.crypto.tink.Aead
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException

/**
 * Keeps the active event's code on disk, encrypted with a key that never leaves the phone.
 * Without a [file] or a key (no hardware-backed key available) nothing is kept across restarts.
 * The key is fetched on first use, as that may wait for the Android Keystore: callers run on an IO thread.
 */
class EventStore(private val file: File?, aead: Lazy<Aead?>) {
    constructor(file: File?, aead: Aead?) : this(file, lazyOf(aead))

    private val aead by aead

    /** Null when nothing is stored or the file cannot be decrypted (then it is deleted). */
    fun read(): String? {
        val aead = aead
        if (file == null || aead == null || !file.exists()) return null
        return try {
            aead.decrypt(file.readBytes(), ASSOCIATED_DATA).decodeToString()
        } catch (_: GeneralSecurityException) {
            clear()
            null
        } catch (_: IOException) {
            null
        }
    }

    /** False when the code could not be stored (full disk, Keystore failure); nothing changed then. */
    fun write(text: String): Boolean {
        val aead = aead
        if (file == null || aead == null) return true
        val tmp = File(file.parentFile, file.name + ".tmp")
        return try {
            tmp.writeBytes(aead.encrypt(text.encodeToByteArray(), ASSOCIATED_DATA))
            tmp.renameTo(file) || (file.delete() && tmp.renameTo(file))
        } catch (_: GeneralSecurityException) {
            false
        } catch (_: IOException) {
            false
        }
    }

    fun clear() {
        file?.delete()
    }

    private companion object {
        val ASSOCIATED_DATA = "fairylight-event".encodeToByteArray()
    }
}
