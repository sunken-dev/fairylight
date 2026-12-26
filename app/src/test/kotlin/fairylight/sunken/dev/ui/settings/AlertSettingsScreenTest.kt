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
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.assertIsOn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AlertSettingsScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val calls = mutableListOf<String>()

    private fun show(prefs: AlertPrefs, previewPlaying: Boolean = false, previewProgress: Float = 0.5f) {
        rule.setContent { FairylightTheme { Screen(prefs, previewPlaying, previewProgress) } }
    }

    @androidx.compose.runtime.Composable
    private fun Screen(prefs: AlertPrefs, previewPlaying: Boolean = false, previewProgress: Float = 0.5f, vibratesByEvent: Boolean = false, alarmsBlocked: Boolean = false) {
        AlertSettingsScreen(
            prefs = prefs,
            customSoundName = "Bright morning",
            onRingWhenSilent = { calls += "silent:$it" },
            onAlwaysVibrate = { calls += "vibrate:$it" },
            onAlertSound = { calls += "sound:$it" },
            onPickSound = { calls += "pick" },
            onUseAppSound = { calls += "app sound" },
            onUsePhoneSound = { calls += "phone sound" },
            previewPlaying = previewPlaying,
            previewProgress = { previewProgress },
            onPreviewAppSound = { calls += "preview" },
            onPreviewEnded = { calls += "preview ended" },
            onBack = {},
            vibratesByEvent = vibratesByEvent,
            alarmsBlocked = alarmsBlocked,
            onAllowAlarms = { calls += "allow alarms" },
        )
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
        rule.onNode(hasText("Fairylight sound") and isSelected()).assertExists()
        rule.onNodeWithContentDescription("Play the Fairylight sound").performScrollTo().performClick()
        assertEquals(listOf("preview"), calls)
    }

    @Test
    fun the_play_button_becomes_a_stop_button_while_the_sound_plays() {
        rule.mainClock.autoAdvance = false
        show(AlertPrefs(), previewPlaying = true)
        rule.onNodeWithContentDescription("Play the Fairylight sound").assertDoesNotExist()
        rule.onNodeWithContentDescription("Stop the Fairylight sound").performScrollTo().performClick()
        assertEquals(listOf("preview"), calls)
    }

    @Test
    fun the_play_button_is_a_48_dp_circle() {
        show(AlertPrefs())
        rule.onNodeWithContentDescription("Play the Fairylight sound").assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp)
    }

    @Test
    fun the_stop_button_has_the_same_size_as_the_play_button() {
        rule.mainClock.autoAdvance = false
        show(AlertPrefs(), previewPlaying = true)
        rule.onNodeWithContentDescription("Stop the Fairylight sound").assertWidthIsEqualTo(48.dp).assertHeightIsEqualTo(48.dp)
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

    @Test
    fun a_preview_that_has_played_to_its_end_is_ended() {
        show(AlertPrefs(), previewPlaying = true, previewProgress = 1f)
        rule.waitForIdle()
        assertEquals(listOf("preview ended"), calls)
    }

    @Test
    fun always_vibrating_is_a_switch() {
        show(AlertPrefs())
        rule.onNodeWithText("Always vibrate").performScrollTo().performClick()
        assertEquals(listOf("vibrate:true"), calls)
    }

    @Test
    fun always_vibrating_is_fixed_when_alerts_only_vibrate_or_the_organizer_chose_it() {
        var prefs by androidx.compose.runtime.mutableStateOf(AlertPrefs(sound = AlertSound.VIBRATE_ONLY))
        var byEvent by androidx.compose.runtime.mutableStateOf(false)
        rule.setContent { FairylightTheme { Screen(prefs, vibratesByEvent = byEvent) } }
        rule.onNodeWithText("Always vibrate").performScrollTo().assertIsNotEnabled().assertIsOn()
        prefs = AlertPrefs()
        byEvent = true
        rule.onNodeWithText("Always vibrate").performScrollTo().assertIsNotEnabled().assertIsOn()
    }

    @Test
    fun a_do_not_disturb_that_blocks_alarms_is_named_with_the_way_to_change_it() {
        rule.setContent { FairylightTheme { Screen(AlertPrefs(), alarmsBlocked = true) } }
        rule.onNodeWithText("Do Not Disturb is blocking alerts", substring = true).assertExists()
        rule.onNodeWithText("Open Do Not Disturb").performClick()
        assertEquals(listOf("allow alarms"), calls)
    }
}
