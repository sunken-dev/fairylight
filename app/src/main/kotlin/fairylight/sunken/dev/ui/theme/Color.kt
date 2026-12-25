package fairylight.sunken.dev.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.math.max
import kotlin.math.min

val Night = Color(0xFF0E1020)
/** The firefly's light: warm white, used only for the light itself and glows around it. */
val FireflyLight = Color(0xFFFFF8EA)
val Lavender = Color(0xFFC9B9FF)
val Cream = Color(0xFFF6F0E2)
val Ink = Color(0xFF131210)

val PracticeBannerContainer = Color(0xFF3B2E5A)
val PracticeBannerContent = Color(0xFFEDE3FF)
/** "Colder" while finding someone: a cool blue on purpose, apart from the theme's accents. */
val ColderBlue = Color(0xFF9FCDF2)

/** The "I'm okay now" button's text on the green "coming" card: a calm green that reads on every status card (see ContrastTest). */
val OkayGreen = Color(0xFF9ED7A3)

/** An open alert's card and the quieter buttons on it; text on both is the scheme's onErrorContainer (see ContrastTest). */
val AlarmContainer = Color(0xFF5A1B19)
val AlarmButton = Color(0xFF713634)

val ReadyContainer = Color(0xFF1E4A2B)
val ReadyContent = Color(0xFFD7F5DD)

/** Dark-only brand scheme; every on/container pair reaches WCAG AA (see ContrastTest). */
val FairylightColorScheme: ColorScheme = darkColorScheme(
    primary = Lavender,
    onPrimary = Color(0xFF1C1535),
    primaryContainer = Color(0xFF392E66),
    onPrimaryContainer = Color(0xFFE9E1FF),
    // A deeper lavender next to the primary: selected tab labels and chips stay in the purple palette.
    secondary = Color(0xFFB4A0F5),
    onSecondary = Ink,
    secondaryContainer = PracticeBannerContainer,
    onSecondaryContainer = PracticeBannerContent,
    tertiary = Color(0xFF9ED7A3),
    onTertiary = Ink,
    tertiaryContainer = ReadyContainer,
    onTertiaryContainer = ReadyContent,
    background = Night,
    onBackground = Cream,
    surface = Night,
    onSurface = Cream,
    surfaceVariant = Color(0xFF262A40),
    onSurfaceVariant = Color(0xFFCFC9BB),
    surfaceContainerLowest = Color(0xFF090B16),
    surfaceContainerLow = Color(0xFF141729),
    surfaceContainer = Color(0xFF191C30),
    surfaceContainerHigh = Color(0xFF212538),
    surfaceContainerHighest = Color(0xFF2B2F44),
    outline = Color(0xFF8E8A9C),
    outlineVariant = Color(0xFF45485C),
    error = Color(0xFFFF8F87),
    onError = Ink,
    errorContainer = Color(0xFF6B1D1A),
    onErrorContainer = Color(0xFFFFDAD6),
)

/** WCAG 2.x contrast ratio between two opaque colors (1.0 to 21.0). */
fun contrastRatio(foreground: Color, background: Color): Double {
    val a = foreground.luminance().toDouble()
    val b = background.luminance().toDouble()
    return (max(a, b) + 0.05) / (min(a, b) + 0.05)
}

/**
 * Parts of a control that show "not this one" or "not yet" (inactive page dots, the empty track
 * of a meter): at least 3:1 on the backdrop (WCAG 1.4.11), unlike the fainter outlineVariant.
 */
val androidx.compose.material3.ColorScheme.inactiveIndicator: Color get() = outline
