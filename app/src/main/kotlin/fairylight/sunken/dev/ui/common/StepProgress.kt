package fairylight.sunken.dev.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fairylight.sunken.dev.R

/**
 * Where a guide of several pages stands: a dot per step and [count] ("Step 1 of 3") below. Screen
 * readers turn the pages of [pager] from here, as swiping does, and hear the [title] of the step they land on.
 */
@Composable
fun StepProgress(pager: PagerState, dots: Int, done: (Int) -> Boolean, count: String, title: String, onTurn: (Int) -> Unit, modifier: Modifier = Modifier) {
    val previousLabel = stringResource(R.string.setup_previous_step)
    val nextLabel = stringResource(R.string.setup_next_step)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        StepDots(dots, inView = pager.currentPage, done)
        Text(
            count,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.semantics {
                contentDescription = "$count, $title"
                liveRegion = LiveRegionMode.Polite
                customActions = buildList {
                    if (pager.currentPage > 0) add(CustomAccessibilityAction(previousLabel) { onTurn(pager.currentPage - 1); true })
                    if (pager.currentPage < pager.pageCount - 1) add(CustomAccessibilityAction(nextLabel) { onTurn(pager.currentPage + 1); true })
                }
            },
        )
    }
}

/**
 * One dot per step, filled once it is done; the page in view is drawn wide and follows the finger.
 * Shows at a glance that the pages can be swiped. Hidden from screen readers: the step count and
 * each page say the same in words.
 */
@Composable
private fun StepDots(count: Int, inView: Int, done: (Int) -> Boolean) {
    val doneColor = MaterialTheme.colorScheme.primary
    val toDoColor = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(count) { page ->
            Box(
                Modifier
                    .size(width = if (page == inView) 24.dp else 8.dp, height = 8.dp)
                    .then(if (done(page)) Modifier.background(doneColor, CircleShape) else Modifier.border(1.5.dp, toDoColor, CircleShape)),
            )
        }
    }
}
