package fairylight.sunken.dev.ui.guest

import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp")
class GuestStatusCardTest {
    @get:Rule
    val rule = createComposeRule()

    private fun show(fontScale: Float, actionLabel: String = "I'm okay now") {
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                FairylightTheme {
                    GuestStatusCard(
                        text = "Sent. Waiting for the team.",
                        tone = StatusTone.PROGRESS,
                        action = { androidx.compose.material3.TextButton(onClick = {}) { Text(actionLabel) } },
                    )
                }
            }
        }
    }

    @Test
    fun the_action_sits_beside_the_text_at_normal_text_size() {
        show(fontScale = 1f)

        val text = rule.onNodeWithText("Sent. Waiting for the team.", useUnmergedTree = true).assertIsDisplayed().getBoundsInRoot()
        val action = rule.onNodeWithText("I'm okay now", useUnmergedTree = true).assertIsDisplayed().getBoundsInRoot()
        assertTrue("action $action beside text $text", action.left >= text.right)
    }

    @Test
    fun a_long_action_goes_below_the_text_even_at_normal_text_size() {
        show(fontScale = 1f, actionLabel = "Mir geht es wieder gut, danke")

        val text = rule.onNodeWithText("Sent. Waiting for the team.", useUnmergedTree = true).assertIsDisplayed().getBoundsInRoot()
        val action = rule.onNodeWithText("Mir geht es wieder gut, danke", useUnmergedTree = true).assertIsDisplayed().getBoundsInRoot()
        assertTrue("action $action below text $text", action.top >= text.bottom)
    }

    @Test
    fun the_action_goes_below_the_text_with_large_text() {
        show(fontScale = 2f)

        val text = rule.onNodeWithText("Sent. Waiting for the team.", useUnmergedTree = true).assertIsDisplayed().getBoundsInRoot()
        val action = rule.onNodeWithText("I'm okay now", useUnmergedTree = true).assertIsDisplayed().getBoundsInRoot()
        assertTrue("action $action below text $text", action.top >= text.bottom)
    }
}
