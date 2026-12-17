package fairylight.sunken.dev.ui.common

import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.unit.dp

/**
 * A clear ring while [interactionSource] has focus and the phone is used with a keyboard or
 * D-pad (WCAG 2.4.7), for elements without a focus look of their own. Focus moved by the app
 * for screen readers stays invisible to touch users.
 */
@Composable
fun Modifier.focusRing(interactionSource: MutableInteractionSource, shape: Shape, color: Color = MaterialTheme.colorScheme.primary): Modifier {
    val focused by interactionSource.collectIsFocusedAsState()
    val keyboard = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    return if (focused && keyboard) border(3.dp, color, shape) else this
}
