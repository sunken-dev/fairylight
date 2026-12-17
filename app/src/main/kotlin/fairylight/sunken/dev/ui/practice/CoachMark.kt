package fairylight.sunken.dev.ui.practice

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import fairylight.sunken.dev.ui.common.TallestOf
import fairylight.sunken.dev.ui.common.announces
import fairylight.sunken.dev.ui.common.readByLiveRegion
import androidx.compose.ui.unit.dp

/**
 * A guide's steps, each in the room of the longest one ([TallestOf]), so nothing around them moves.
 * The steps are [CoachMark]s read by one always-present live region that says the shown step
 * ([announcement]), so each new step is announced and TalkBack users follow along.
 */
@Composable
fun CoachSteps(count: Int, current: Int, announcement: String, step: @Composable (Int) -> Unit) {
    TallestOf(count, current, Modifier.announces(announcement), step)
}

/** One step of the practice guide; its title and text are read by the live region of [CoachSteps]. */
@Composable
fun CoachMark(
    title: String?,
    text: String,
    primaryLabel: String,
    onPrimary: () -> Unit,
    secondaryLabel: String? = null,
    onSecondary: () -> Unit = {},
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
    ) {
        Column(Modifier.padding(start = 16.dp, top = 14.dp, end = 12.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (title != null) {
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.readByLiveRegion())
            }
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(end = 4.dp).readByLiveRegion(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, androidx.compose.ui.Alignment.End), modifier = Modifier.fillMaxWidth()) {
                if (secondaryLabel != null) TextButton(onClick = onSecondary) { Text(secondaryLabel) }
                Button(onClick = onPrimary) { Text(primaryLabel) }
            }
        }
    }
}
