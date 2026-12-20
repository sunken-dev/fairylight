package fairylight.sunken.dev.ui.codes

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

const val QUIET_ZONE_MODULES = 4

/** The smallest a code is drawn on screen, so a phone camera still reads every module at close range. */
val QR_MIN_SIZE = 160.dp

/** One module per cell; error correction M survives a scuffed poster or a phone screen's glare. */
fun qrMatrix(text: String): BitMatrix = QRCodeWriter().encode(
    text,
    BarcodeFormat.QR_CODE,
    0,
    0,
    mapOf(
        EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
        EncodeHintType.MARGIN to QUIET_ZONE_MODULES,
        EncodeHintType.CHARACTER_SET to "UTF-8",
    ),
)

/** Always dark on white, whatever the theme, so every scanner can read it. */
@Composable
fun QrCodeImage(text: String, contentDescription: String, modifier: Modifier = Modifier) {
    QrCodeImage(remember(text) { qrMatrix(text) }, contentDescription, modifier)
}

/** [QrCodeImage] of a [matrix] already made, for a screen that switches between codes. */
@Composable
fun QrCodeImage(matrix: BitMatrix, contentDescription: String, modifier: Modifier = Modifier) {
    Canvas(
        modifier
            .aspectRatio(1f)
            .background(Color.White)
            .padding(4.dp)
            .semantics {
                this.contentDescription = contentDescription
                role = Role.Image
            },
    ) {
        val cell = size.minDimension / matrix.width
        for (y in 0 until matrix.height) {
            for (x in 0 until matrix.width) {
                if (matrix[x, y]) drawRect(Color.Black, Offset(x * cell, y * cell), Size(cell, cell))
            }
        }
    }
}

fun qrBitmap(text: String, sizePx: Int = 1024): Bitmap {
    val matrix = qrMatrix(text)
    val scale = maxOf(1, sizePx / matrix.width)
    val size = matrix.width * scale
    val pixels = IntArray(size * size) { i ->
        if (matrix[(i % size) / scale, (i / size) / scale]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
    }
    return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
}
