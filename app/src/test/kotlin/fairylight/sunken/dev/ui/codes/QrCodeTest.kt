package fairylight.sunken.dev.ui.codes

import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.DecodeHintType
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.qrcode.QRCodeReader
import fairylight.core.EventId
import fairylight.core.event.CodeFormat
import fairylight.core.event.EventInfo
import fairylight.sunken.dev.crypto.EventKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QrCodeTest {
    private val team = EventKeys.newEvent(EventInfo(EventId(1), "Party", 0, 1_000, 1, (1..10).map { "Zone $it" }))
    private val texts = listOf(CodeFormat.encodeEntrance(EventKeys.entranceFor(team)), CodeFormat.encodeTeam(team))

    @Test
    fun matrix_decodes_back_to_the_same_text() {
        val many = texts + (1..100).flatMap {
            val t = EventKeys.newEvent(EventInfo(EventId(it), "Party $it", 0, 1_000, 1, (1..10).map { z -> "Zone $z" }))
            listOf(CodeFormat.encodeEntrance(EventKeys.entranceFor(t)), CodeFormat.encodeTeam(t))
        }
        many.forEach { text ->
            val matrix = qrMatrix(text)
            val scale = 4
            val size = matrix.width * scale
            val pixels = IntArray(size * size) { i ->
                if (matrix[(i % size) / scale, (i / size) / scale]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
            }
            // A rendered code is pixel-perfect, which ZXing's camera-oriented binarizer handles poorly.
            val bitmap = BinaryBitmap(GlobalHistogramBinarizer(RGBLuminanceSource(size, size, pixels)))
            assertEquals(text, QRCodeReader().decode(bitmap, mapOf(DecodeHintType.PURE_BARCODE to true)).text)
        }
    }

    @Test
    fun has_a_quiet_zone_of_four_modules() {
        val matrix = qrMatrix(texts[0])
        for (i in 0 until matrix.width) {
            for (q in 0 until QUIET_ZONE_MODULES) {
                assertFalse(matrix[i, q])
                assertFalse(matrix[q, i])
            }
        }
        assertTrue((0 until matrix.width).any { matrix[it, QUIET_ZONE_MODULES] })
    }
}
