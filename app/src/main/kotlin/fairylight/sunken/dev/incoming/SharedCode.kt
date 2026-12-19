package fairylight.sunken.dev.incoming

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.nfc.NdefMessage
import android.nfc.NfcAdapter
import androidx.core.content.IntentCompat
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import fairylight.core.event.CodeFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.coroutines.resume

/**
 * Event codes reaching the app from outside: a link that is opened, a chat message or picture
 * shared to Fairylight (e.g. from WhatsApp), or a code read by NFC. The result is joined like a
 * camera scan.
 */
object SharedCode {
    /** The manifest's entry for NFC reads, which only the NFC stack may start (DISPATCH_NFC_MESSAGE). */
    const val NFC_ENTRY = "fairylight.sunken.dev.ReadByNfc"

    fun isIncoming(intent: Intent): Boolean = when (intent.action) {
        Intent.ACTION_SEND, Intent.ACTION_VIEW -> true
        NfcAdapter.ACTION_NDEF_DISCOVERED -> fromNfcStack(intent)
        else -> false
    }

    /**
     * Only a read that came through [NFC_ENTRY] is one: any app may send NDEF_DISCOVERED to the
     * exported MainActivity itself, but only the NFC stack may start the entry, whose name the
     * delivered intent then carries.
     */
    private fun fromNfcStack(intent: Intent): Boolean = intent.component?.className == NFC_ENTRY

    /** A code in the opened link or the shared text, or null. */
    fun fromText(intent: Intent): String? = when (intent.action) {
        Intent.ACTION_VIEW -> intent.dataString?.let(CodeFormat::find)
        Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)?.let(CodeFormat::find)
        // Held against a phone showing its codes (Event codes screen): Fairylight's code record, or a link.
        NfcAdapter.ACTION_NDEF_DISCOVERED -> if (fromNfcStack(intent)) intent.dataString?.let(CodeFormat::find) ?: ndefTexts(intent).firstNotNullOfOrNull(CodeFormat::find) else null
        else -> null
    }

    private fun ndefTexts(intent: Intent): List<String> =
        IntentCompat.getParcelableArrayExtra(intent, NfcAdapter.EXTRA_NDEF_MESSAGES, NdefMessage::class.java).orEmpty()
            .filterIsInstance<NdefMessage>()
            .flatMap { it.records.toList() }
            .map { it.payload.decodeToString() }

    fun imageUri(intent: Intent): Uri? =
        if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("image/") == true) {
            IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            null
        }

    /** Reads text first, then the QR code in a shared picture (offline, ML Kit's bundled model). */
    suspend fun read(context: Context, intent: Intent): String? =
        fromText(intent) ?: imageUri(intent)?.let { decodeQr(context, it) }

    private suspend fun decodeQr(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        val image = try {
            InputImage.fromFilePath(context, uri)
        } catch (_: IOException) {
            return@withContext null
        } catch (_: SecurityException) {
            return@withContext null
        }
        val scanner = BarcodeScanning.getClient(BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build())
        try {
            suspendCancellableCoroutine { result ->
                scanner.process(image)
                    .addOnSuccessListener { codes -> result.resume(codes.firstNotNullOfOrNull { it.rawValue?.let(CodeFormat::find) }) }
                    .addOnFailureListener { result.resume(null) }
            }
        } finally {
            scanner.close()
        }
    }
}
