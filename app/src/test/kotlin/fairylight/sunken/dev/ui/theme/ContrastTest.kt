package fairylight.sunken.dev.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContrastTest {
    @Test
    fun contrast_of_black_on_white_is_21() {
        assertEquals(21.0, contrastRatio(Color.Black, Color.White), 0.01)
    }

    @Test
    fun contrast_is_symmetric() {
        assertEquals(contrastRatio(Color.Red, Color.Blue), contrastRatio(Color.Blue, Color.Red), 0.0001)
    }

    @Test
    fun all_theme_text_pairs_reach_aa() {
        val s = FairylightColorScheme
        val pairs = mapOf(
            "primary" to (s.onPrimary to s.primary),
            "primaryContainer" to (s.onPrimaryContainer to s.primaryContainer),
            "secondary" to (s.onSecondary to s.secondary),
            "secondaryContainer" to (s.onSecondaryContainer to s.secondaryContainer),
            "tertiary" to (s.onTertiary to s.tertiary),
            "tertiaryContainer" to (s.onTertiaryContainer to s.tertiaryContainer),
            "background" to (s.onBackground to s.background),
            "surface" to (s.onSurface to s.surface),
            "surfaceVariant" to (s.onSurfaceVariant to s.surfaceVariant),
            "secondaryTextOnSurface" to (s.onSurfaceVariant to s.surface),
            "surfaceContainer" to (s.onSurface to s.surfaceContainer),
            "surfaceContainerHigh" to (s.onSurface to s.surfaceContainerHigh),
            "surfaceContainerHighest" to (s.onSurface to s.surfaceContainerHighest),
            "error" to (s.onError to s.error),
            "errorContainer" to (s.onErrorContainer to s.errorContainer),
            "alarm" to (s.onErrorContainer to AlarmContainer),
            "alarmButton" to (s.onErrorContainer to AlarmButton),
            "practiceBanner" to (PracticeBannerContent to PracticeBannerContainer),
            "readyBanner" to (ReadyContent to ReadyContainer),
        )
        val failing = pairs.filterValues { (fg, bg) -> contrastRatio(fg, bg) < 4.5 }.keys
        assertTrue("Pairs below 4.5:1: $failing", failing.isEmpty())
    }

    @Test
    fun okay_green_reaches_aa_on_every_card_the_okay_button_sits_on() {
        val s = FairylightColorScheme
        val cards = mapOf(
            "progress" to s.primaryContainer,
            "good" to s.tertiaryContainer,
            "warning" to s.errorContainer,
            "info" to s.surfaceContainerHigh,
        )

        val failing = cards.filterValues { contrastRatio(OkayGreen, it) < 4.5 }.keys

        assertTrue("OkayGreen below 4.5:1 on $failing", failing.isEmpty())
    }

    @Test
    fun the_lavender_okay_button_reaches_aa_on_the_purple_card() {
        val s = FairylightColorScheme

        assertTrue(contrastRatio(s.primary, s.primaryContainer) >= 4.5)
    }

    @Test
    fun inactive_indicators_reach_3_to_1_on_every_backdrop_they_sit_on() {
        val s = FairylightColorScheme
        val backdrops = mapOf("background" to s.background, "surface" to s.surface)

        val failing = backdrops.filterValues { contrastRatio(s.inactiveIndicator, it) < 3.0 }.keys

        assertTrue("Inactive indicators below 3:1 on $failing", failing.isEmpty())
    }

    @Test
    fun outline_is_visible_against_background() {
        val s = FairylightColorScheme
        assertTrue(contrastRatio(s.outline, s.background) >= 3.0)
    }
}
