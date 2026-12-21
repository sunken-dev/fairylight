package fairylight.sunken.dev.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WarningBannerTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun the_action_sits_at_the_end_of_a_banner_wider_than_its_text() {
        rule.setContent { FairylightTheme { Box(Modifier.width(300.dp)) { WarningBanner("Bluetooth is off.", actionLabel = "Fix") } } }

        val fix = rule.onNodeWithText("Fix").getUnclippedBoundsInRoot()

        assertEquals(292f, fix.right.value, 0.5f)
    }
}
