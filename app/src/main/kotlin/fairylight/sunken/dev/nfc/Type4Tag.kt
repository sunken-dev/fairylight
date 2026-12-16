package fairylight.sunken.dev.nfc

/** NDEF messages with one record holding an event code (NFC Forum NDEF 1.0). */
object Ndef {
    /** Team codes travel as this type: only Fairylight reads it, no browser ever opens the master key. */
    const val TEAM_CODE_MIME_TYPE = "application/vnd.dev.sunken.fairylight"

    private const val TNF_WELL_KNOWN = 0x01
    private const val TNF_MIME = 0x02
    private const val HTTPS_PREFIX_CODE: Byte = 0x04

    /** The entrance link as a URI record (opens Fairylight, or the /e page without it); anything else as [TEAM_CODE_MIME_TYPE]. */
    fun invite(code: String): ByteArray =
        if (code.startsWith("https://")) {
            record(TNF_WELL_KNOWN, "U".encodeToByteArray(), byteArrayOf(HTTPS_PREFIX_CODE) + code.removePrefix("https://").encodeToByteArray())
        } else {
            record(TNF_MIME, TEAM_CODE_MIME_TYPE.encodeToByteArray(), code.encodeToByteArray())
        }

    /** One record that begins and ends the message; short form while the payload fits one length byte. */
    private fun record(tnf: Int, type: ByteArray, payload: ByteArray): ByteArray {
        val short = payload.size <= 0xFF
        val header = 0x80 or 0x40 or (if (short) 0x10 else 0) or tnf
        val length = if (short) {
            byteArrayOf(payload.size.toByte())
        } else {
            byteArrayOf((payload.size ushr 24).toByte(), (payload.size ushr 16).toByte(), (payload.size ushr 8).toByte(), payload.size.toByte())
        }
        return byteArrayOf(header.toByte(), type.size.toByte()) + length + type + payload
    }
}

/**
 * An NFC Forum Type 4 tag (ISO-DEP) with one read-only NDEF file, as phones read it from host card
 * emulation. [message] is the NDEF message to offer, or null to offer nothing.
 */
class Type4Tag(private val message: () -> ByteArray?) {
    private enum class File { NONE, CAPABILITIES, NDEF }

    private var appSelected = false
    private var file = File.NONE
    private var ndefFile: ByteArray = ByteArray(0)

    fun reset() {
        appSelected = false
        file = File.NONE
    }

    fun respond(apdu: ByteArray): ByteArray = when {
        apdu.startsWith(SELECT_NDEF_APP) -> {
            val offered = message()
            if (offered == null) {
                reset()
                NOT_FOUND
            } else {
                ndefFile = byteArrayOf((offered.size ushr 8).toByte(), offered.size.toByte()) + offered
                appSelected = true
                file = File.NONE
                OK
            }
        }
        apdu.startsWith(SELECT_FILE) && apdu.size >= 7 -> {
            val id = ((apdu[5].toInt() and 0xFF) shl 8) or (apdu[6].toInt() and 0xFF)
            file = when {
                !appSelected -> File.NONE
                id == CC_FILE_ID -> File.CAPABILITIES
                id == NDEF_FILE_ID -> File.NDEF
                else -> File.NONE
            }
            if (file == File.NONE) NOT_FOUND else OK
        }
        apdu.size >= 5 && apdu[0] == 0.toByte() && apdu[1] == READ_BINARY -> {
            val content = when (file) {
                File.CAPABILITIES -> CAPABILITY_CONTAINER
                File.NDEF -> ndefFile
                File.NONE -> null
            }
            if (content == null) {
                NOT_FOUND
            } else {
                val offset = ((apdu[2].toInt() and 0xFF) shl 8) or (apdu[3].toInt() and 0xFF)
                val wanted = (apdu[4].toInt() and 0xFF).let { if (it == 0) 256 else it }
                if (offset > content.size) WRONG_OFFSET else content.copyOfRange(offset, minOf(content.size, offset + wanted)) + OK
            }
        }
        else -> NOT_SUPPORTED
    }

    private fun ByteArray.startsWith(prefix: ByteArray) = size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }

    private companion object {
        const val CC_FILE_ID = 0xE103
        const val NDEF_FILE_ID = 0xE104
        const val READ_BINARY = 0xB0.toByte()
        val SELECT_NDEF_APP = bytes(0x00, 0xA4, 0x04, 0x00, 0x07, 0xD2, 0x76, 0x00, 0x00, 0x85, 0x01, 0x01)
        val SELECT_FILE = bytes(0x00, 0xA4, 0x00, 0x0C, 0x02)
        val OK = bytes(0x90, 0x00)
        val NOT_FOUND = bytes(0x6A, 0x82)
        val WRONG_OFFSET = bytes(0x6B, 0x00)
        val NOT_SUPPORTED = bytes(0x6D, 0x00)

        /** Version 2.0; reads of up to 0x3B bytes; the NDEF file E104, up to 0x7FFF bytes, readable, never writable. */
        val CAPABILITY_CONTAINER = bytes(0x00, 0x0F, 0x20, 0x00, 0x3B, 0x00, 0x34, 0x04, 0x06, 0xE1, 0x04, 0x7F, 0xFF, 0x00, 0xFF)

        fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }
    }
}
