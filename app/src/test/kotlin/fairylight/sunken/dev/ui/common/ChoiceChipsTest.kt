package fairylight.sunken.dev.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChoiceChipsTest {
    @get:Rule
    val rule = createComposeRule()

    private fun show(fontScale: Float, width: Int, picked: (Boolean) -> Unit = {}) {
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                FairylightTheme {
                    Box(Modifier.width(width.dp)) {
                        ChoiceChips(listOf(false, true), selected = false, label = { if (it) "Busy" else "Free" }, onSelect = picked, modifier = Modifier.fillMaxWidth(), equalWidth = true)
                    }
                }
            }
        }
    }

    private fun assertHalves(scale: Float) {
        show(scale, 300)
        rule.waitForIdle()
        val free = rule.onNodeWithText("Free").getUnclippedBoundsInRoot()
        val busy = rule.onNodeWithText("Busy").getUnclippedBoundsInRoot()
        assertEquals((free.right - free.left).value, (busy.right - busy.left).value, 0.5f)
        assertEquals(146f, (free.right - free.left).value, 0.5f)
    }

    @Test
    fun each_option_takes_half_the_width() = assertHalves(1f)

    @Test
    fun each_option_still_takes_half_the_width_at_double_font_size() = assertHalves(2f)

    @Test
    fun the_picked_option_is_selected_and_tapping_the_other_picks_it() {
        var picked: Boolean? = null
        show(1f, 300) { picked = it }

        rule.onNodeWithText("Free").assertIsSelected()
        rule.onNodeWithText("Busy").performClick()

        assertEquals(true, picked)
    }
}
