package fairylight.sunken.dev.ui.settings

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.sunken.dev.team.AlertPrefs
import fairylight.sunken.dev.team.AlertSound
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AlertSettingsScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val calls = mutableListOf<String>()

    private fun show(prefs: AlertPrefs) {
        rule.setContent {
            FairylightTheme {
                AlertSettingsScreen(
                    prefs = prefs,
                    soundName = "Bright morning",
                    onRingWhenSilent = { calls += "silent:$it" },
                    onAlertSound = { calls += "sound:$it" },
                    onPickSound = { calls += "pick" },
                    onBack = {},
                )
            }
        }
    }

    @Test
    fun every_option_is_on_one_page() {
        show(AlertPrefs())
        rule.onNodeWithText("Ring in silent mode").performScrollTo().performClick()
        rule.onNodeWithText("Full volume").performScrollTo().performClick()
        rule.onNodeWithText("Bright morning").performScrollTo().performClick()
        assertEquals(listOf("silent:false", "sound:FULL_VOLUME", "pick"), calls)
    }

    @Test
    fun the_sound_cannot_be_picked_when_alerts_only_vibrate() {
        show(AlertPrefs(sound = AlertSound.VIBRATE_ONLY))
        rule.onNodeWithText("Bright morning").performScrollTo().assertIsNotEnabled()
    }
}
