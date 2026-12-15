package fairylight.sunken.dev.ui.team

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

/** Every feed card is outlined so it stands apart from the night background; urgent ones in the alarm colour. */
@Composable
internal fun feedCardBorder(urgent: Boolean) = BorderStroke(
    1.dp,
    if (urgent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant,
)

/** The main button on an urgent (red) card: in the card's own alarm colours rather than the app's lavender. */
@Composable
internal fun urgentButtonColors(): ButtonColors = ButtonDefaults.buttonColors(
    containerColor = MaterialTheme.colorScheme.error,
    contentColor = MaterialTheme.colorScheme.onError,
)

/** Secondary buttons on an urgent card: outlined in the card's text colour. */
@Composable
internal fun urgentOutlinedColors(): ButtonColors = ButtonDefaults.outlinedButtonColors(
    contentColor = MaterialTheme.colorScheme.onErrorContainer,
)

@Composable
internal fun urgentOutlinedBorder() = BorderStroke(1.dp, MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.6f))
