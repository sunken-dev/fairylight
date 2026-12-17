package fairylight.sunken.dev.ui.common

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * A pill with a round handle that must be dragged all the way to the end, like unlocking a
 * phone: for actions that must never happen by a stray tap. Letting go earlier springs back.
 * Holding it still also moves the handle to the end, in [HOLD_MILLIS], for everyone who cannot
 * drag (WCAG 2.5.7), even when the finger drifts a little; a tap does nothing. Screen readers and keyboards activate it directly; the
 * text around it says what it does.
 */
@Composable
fun SlideToConfirm(text: String, onConfirmed: () -> Unit, modifier: Modifier = Modifier) {
    val view = LocalView.current
    val confirm by rememberUpdatedState(onConfirmed)
    var offset by remember { mutableFloatStateOf(0f) }
    val focus = remember { MutableInteractionSource() }
    // The track's length, known once laid out; the hold moves the handle that far.
    var holdTravel by remember { mutableFloatStateOf(1f) }
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(TRACK_HEIGHT)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.errorContainer)
            .focusRing(focus, CircleShape, MaterialTheme.colorScheme.onErrorContainer)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = text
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
            .focusable(interactionSource = focus)
            .pointerInput(Unit) {
                coroutineScope {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val maxDrift = MAX_DRIFT.toPx()
                        var grabbed = false
                        val hold = launch {
                            delay(HOLD_START_MILLIS)
                            animate(offset, holdTravel, animationSpec = tween(HOLD_MILLIS.toInt(), easing = LinearEasing)) { value, _ -> offset = value }
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            confirm()
                            animate(offset, 0f, animationSpec = spring()) { value, _ -> offset = value }
                        }
                        var takenOver = false
                        while (true) {
                            // A finger that rests a moment is a hold, like on the firefly: from then on the
                            // slider keeps the touch from the handle's drag and from a scrolling parent, so a
                            // small drift keeps the hold. Drifting further lets go of it.
                            val early = awaitPointerEvent(PointerEventPass.Initial).changes.first()
                            if (early.pressed && early.uptimeMillis - down.uptimeMillis >= GRAB_AFTER_MILLIS) grabbed = true
                            val drift = (early.position - down.position).getDistance()
                            if (grabbed && drift <= maxDrift) early.consume()
                            // Final pass: before the grab, the handle or a parent has had its chance to take the move.
                            val change = awaitPointerEvent(PointerEventPass.Final).changes.first()
                            takenOver = !grabbed && change.isConsumed
                            if (!change.pressed || drift > maxDrift || takenOver) break
                        }
                        if (hold.isActive) {
                            hold.cancel()
                            // A drag that took over moves and springs back the handle itself.
                            if (!takenOver) launch { animate(offset, 0f, animationSpec = spring()) { value, _ -> offset = value } }
                        }
                    }
                }
            },
    ) {
        val travel = with(LocalDensity.current) { (maxWidth - HANDLE_SIZE - HANDLE_INSET * 2).toPx() }.coerceAtLeast(1f)
        SideEffect { holdTravel = travel }
        val progress = offset / travel
        val draggableState = rememberDraggableState { delta -> offset = (offset + delta).coerceIn(0f, travel) }
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .width(HANDLE_SIZE + HANDLE_INSET * 2 + with(LocalDensity.current) { offset.toDp() })
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.error.copy(alpha = 0.3f)),
        )
        Text(
            text,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onErrorContainer,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.Center)
                .padding(start = HANDLE_SIZE + HANDLE_INSET * 3, end = 16.dp)
                .alpha(1f - progress),
        )
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .padding(HANDLE_INSET)
                .offset { IntOffset(offset.roundToInt(), 0) }
                .size(HANDLE_SIZE)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.error)
                .draggable(
                    state = draggableState,
                    orientation = Orientation.Horizontal,
                    reverseDirection = LocalLayoutDirection.current == LayoutDirection.Rtl,
                    onDragStopped = {
                        if (offset >= travel * CONFIRM_AT) {
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            confirm()
                        }
                        animate(offset, 0f, animationSpec = spring()) { value, _ -> offset = value }
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = MaterialTheme.colorScheme.onError)
        }
    }
}

private val TRACK_HEIGHT = 64.dp
private val HANDLE_SIZE = 56.dp
private val HANDLE_INSET = 4.dp
private const val CONFIRM_AT = 0.95f

/** How long a finger has to rest before the slider keeps the touch from a drag or a scrolling parent. */
private const val GRAB_AFTER_MILLIS = 200L

/** How far a held finger may drift (a tremor, a nudge in the crowd) before the hold is let go. */
private val MAX_DRIFT = 48.dp

/** A touch that rests this long starts the hold; a tap ends sooner and moves nothing. */
private const val HOLD_START_MILLIS = 300L

/** How long a held handle takes to travel to the end. */
private const val HOLD_MILLIS = 2_000L
