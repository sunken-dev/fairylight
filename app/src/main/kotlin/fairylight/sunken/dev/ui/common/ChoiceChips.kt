package fairylight.sunken.dev.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * One choice out of a few short options as pills that wrap onto the next line when the text is
 * large, so no label is ever cut. Screen readers hear them as radio buttons.
 */
@Composable
fun <T> ChoiceChips(options: List<T>, selected: T, label: @Composable (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(
        modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { option ->
            val chosen = option == selected
            val colors = MaterialTheme.colorScheme
            Surface(
                selected = chosen,
                onClick = { onSelect(option) },
                shape = CircleShape,
                color = if (chosen) colors.secondaryContainer else Color.Transparent,
                contentColor = if (chosen) colors.onSecondaryContainer else colors.onSurface,
                border = if (chosen) null else BorderStroke(1.dp, colors.outline),
                modifier = Modifier.heightIn(min = 48.dp).semantics { role = Role.RadioButton },
            ) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (chosen) Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(18.dp))
                    Text(label(option), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
