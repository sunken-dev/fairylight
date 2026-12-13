package fairylight.sunken.dev.ui.codes

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class QrCodeImageTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun exposes_content_description() {
        rule.setContent { QrCodeImage("FLT1:abc", contentDescription = "Team code") }
        rule.onNodeWithContentDescription("Team code").assertExists()
    }

    @Test
    fun bitmap_is_square_and_starts_white() {
        val bitmap = qrBitmap("FLT1:abc", sizePx = 500)
        assertEquals(bitmap.width, bitmap.height)
        assertEquals(android.graphics.Color.WHITE, bitmap.getPixel(0, 0))
    }
}
