package fairylight.sunken.dev.ui.common

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * A button that acts only after being held for [holdMillis], filling up meanwhile, like the
 * firefly: for actions that must never happen by a stray tap. Screen readers and keyboards
 * activate it directly, since holding is not possible for everyone; the text around it says
 * what it does.
 */
@Composable
fun HoldToConfirmButton(text: String, onConfirmed: () -> Unit, modifier: Modifier = Modifier, holdMillis: Long = 1_500) {
    val view = LocalView.current
    val confirm by rememberUpdatedState(onConfirmed)
    var progress by remember { mutableFloatStateOf(0f) }
    val container = MaterialTheme.colorScheme.errorContainer
    val fill = MaterialTheme.colorScheme.error
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(CircleShape)
            .background(container)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onClick(label = text) {
                    confirm()
                    true
                }
            }
            .onKeyEvent { event ->
                val activates = event.key == Key.Enter || event.key == Key.Spacebar || event.key == Key.DirectionCenter || event.key == Key.NumPadEnter
                if (activates && event.type == KeyEventType.KeyUp) {
                    confirm()
                    true
                } else {
                    false
                }
            }
            .focusable()
            .pointerInput(holdMillis) {
                coroutineScope {
                    awaitEachGesture {
                        awaitFirstDown()
                        val hold = launch {
                            val start = withFrameMillis { it }
                            while (true) {
                                val elapsed = withFrameMillis { it } - start
                                progress = (elapsed.toFloat() / holdMillis).coerceAtMost(1f)
                                if (elapsed >= holdMillis) break
                            }
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            confirm()
                        }
                        try {
                            while (true) {
                                val change = awaitPointerEvent(PointerEventPass.Final).changes.first()
                                if (!change.pressed || change.isConsumed) break
                            }
                        } finally {
                            hold.cancel()
                            progress = 0f
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().fillMaxWidth(progress).background(fill.copy(alpha = 0.35f)))
        Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onErrorContainer, textAlign = TextAlign.Center)
    }
}
