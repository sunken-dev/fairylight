package fairylight.sunken.dev.ui.codes

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.content.FileProvider
import java.io.File

/**
 * Shares the entrance code as a QR picture together with a message holding the link, so chat
 * apps show both and a friend can join from either.
 */
fun shareEntranceQr(context: Context, text: String, title: String, message: String) =
    shareQr(context, text, "entrance-code.png", title, message)

/**
 * Shares the team code as a QR picture only (for printing or a private chat), after the
 * organizer unlocked it on the codes screen. The message never contains the code itself.
 */
fun shareTeamQr(context: Context, text: String, title: String, message: String) =
    shareQr(context, text, "team-code.png", title, message)

private fun shareQr(context: Context, text: String, fileName: String, title: String, message: String) {
    val dir = File(context.cacheDir, "codes").apply { mkdirs() }
    val file = File(dir, fileName)
    file.outputStream().use { qrBitmap(text).compress(Bitmap.CompressFormat.PNG, 100, it) }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.codes", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType("image/png")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .putExtra(Intent.EXTRA_TEXT, message)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newUri(context.contentResolver, title, uri)
    context.startActivity(Intent.createChooser(send, title))
}
