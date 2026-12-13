package fairylight.sunken.dev.event

import com.google.crypto.tink.Aead
import java.io.File
import java.security.GeneralSecurityException

/**
 * Keeps the active event's code on disk, encrypted with a key that never leaves the phone.
 * Without a [file] (no hardware-backed key available) nothing is kept across restarts.
 */
class EventStore(private val file: File?, private val aead: Aead?) {
    /** Null when nothing is stored or the file cannot be decrypted (then it is deleted). */
    fun read(): String? {
        if (file == null || aead == null || !file.exists()) return null
        return try {
            aead.decrypt(file.readBytes(), ASSOCIATED_DATA).decodeToString()
        } catch (_: GeneralSecurityException) {
            clear()
            null
        }
    }

    fun write(text: String) {
        if (file == null || aead == null) return
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeBytes(aead.encrypt(text.encodeToByteArray(), ASSOCIATED_DATA))
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }

    fun clear() {
        file?.delete()
    }

    private companion object {
        val ASSOCIATED_DATA = "fairylight-event".encodeToByteArray()
    }
}
