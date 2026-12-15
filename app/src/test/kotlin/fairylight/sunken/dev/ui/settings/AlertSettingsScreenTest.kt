package fairylight.sunken.dev.ui.settings

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.sunken.dev.team.AlertPrefs
import fairylight.sunken.dev.team.AlertSound
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.getBoundsInRoot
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
                    customSoundName = "Bright morning",
                    onRingWhenSilent = { calls += "silent:$it" },
                    onAlertSound = { calls += "sound:$it" },
                    onPickSound = { calls += "pick" },
                    onUseAppSound = { calls += "app sound" },
                    onUsePhoneSound = { calls += "phone sound" },
                    onPreviewAppSound = { calls += "preview" },
                    onBack = {},
                )
            }
        }
    }

    @Test
    fun every_option_is_on_one_page() {
        show(AlertPrefs())
        rule.onNodeWithText("Ring in silent mode").performScrollTo().performClick()
        rule.onNodeWithText("Alarm volume").performScrollTo().performClick()
        rule.onNodeWithText("Phone's alarm sound").performScrollTo().performClick()
        rule.onNodeWithText("Other sound", substring = true).performScrollTo().performClick()
        assertEquals(listOf("silent:false", "sound:ALARM_VOLUME", "phone sound", "pick"), calls)
    }

    @Test
    fun full_volume_is_the_default_and_listed_first() {
        assertEquals(AlertSound.FULL_VOLUME, AlertPrefs().sound)
        show(AlertPrefs())
        val full = rule.onNodeWithText("Full volume").getBoundsInRoot()
        val alarm = rule.onNodeWithText("Alarm volume").getBoundsInRoot()
        assertTrue(full.top < alarm.top)
        rule.onNode(hasText("Full volume") and isSelected()).assertExists()
    }

    @Test
    fun the_apps_own_sound_is_the_default_and_can_be_heard() {
        show(AlertPrefs())
        rule.onNode(hasText("Fairylight alarm") and isSelected()).assertExists()
        rule.onNodeWithContentDescription("Play the Fairylight alarm").performScrollTo().performClick()
        assertEquals(listOf("preview"), calls)
    }

    @Test
    fun a_chosen_sound_shows_its_name() {
        show(AlertPrefs(soundUri = "content://media/internal/audio/media/11"))
        rule.onNode(hasText("Bright morning", substring = true) and isSelected()).assertExists()
    }

    @Test
    fun the_sound_cannot_be_picked_when_alerts_only_vibrate() {
        show(AlertPrefs(sound = AlertSound.VIBRATE_ONLY))
        rule.onNodeWithText("Phone's alarm sound").performScrollTo().assertIsNotEnabled()
    }
}
