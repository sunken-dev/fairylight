package fairylight.sunken.dev.ui.codes

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.content.FileProvider
import java.io.File

/** Shares the entrance code as an image (for posters); never used for the team code. */
fun shareEntranceQr(context: Context, text: String, title: String) {
    val dir = File(context.cacheDir, "codes").apply { mkdirs() }
    val file = File(dir, "entrance-code.png")
    file.outputStream().use { qrBitmap(text).compress(Bitmap.CompressFormat.PNG, 100, it) }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.codes", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType("image/png")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, title))
}
