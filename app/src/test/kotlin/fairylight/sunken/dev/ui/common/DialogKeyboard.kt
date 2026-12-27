package fairylight.sunken.dev.ui.common

import android.graphics.Insets
import android.view.WindowInsets
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.robolectric.shadows.ShadowDialog

/** Lets the window of the dialog on screen know of a keyboard [height] pixels high. */
fun ComposeTestRule.openKeyboard(height: Int) {
    val decor = ShadowDialog.getLatestDialog().window!!.decorView
    runOnUiThread {
        decor.dispatchApplyWindowInsets(
            WindowInsets.Builder().setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, height)).setVisible(WindowInsets.Type.ime(), true).build(),
        )
    }
    waitForIdle()
}

/** The whole text [label] is on screen between [top] and [bottom], in dp. */
fun ComposeTestRule.assertBetween(label: String, top: Float, bottom: Float) {
    val bounds = onNodeWithText(label).getBoundsInRoot()
    val whole = onNodeWithText(label).getUnclippedBoundsInRoot()
    assertEquals("$label is cut", whole, bounds)
    assertTrue("$label at $bounds between $top and $bottom", bounds.top.value >= top && bounds.bottom.value <= bottom)
}
