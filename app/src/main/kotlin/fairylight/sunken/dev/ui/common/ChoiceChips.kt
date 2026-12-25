package fairylight.sunken.dev.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * One choice out of a few short options as pills with a radio dot (never a check mark: exactly
 * one is picked) that wrap onto the next line when the text is large, so no label is ever cut.
 * With [grid] they fill equal columns, [uprightColumns] upright and three held sideways, row by row, their labels at the start in small regular text.
 */
@Composable
fun <T> ChoiceChips(options: List<T>, selected: T, label: @Composable (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier, grid: Boolean = false, uprightColumns: Int = 2) {
    val typography = MaterialTheme.typography
    if (grid) {
        val window = LocalWindowInfo.current.containerDpSize
        val columns = if (window.width > window.height) 3 else uprightColumns
        Column(modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { option -> Chip(option, selected, label, typography.bodyMedium.copy(fontSize = 13.sp), onSelect, Modifier.weight(1f).fillMaxHeight()) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        return
    }
    FlowRow(
        modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { option -> Chip(option, selected, label, typography.labelLarge, onSelect) }
    }
}

@Composable
private fun <T> Chip(option: T, selected: T, label: @Composable (T) -> String, labelStyle: TextStyle, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val chosen = option == selected
    val colors = MaterialTheme.colorScheme
    Surface(
        selected = chosen,
        onClick = { onSelect(option) },
        shape = CircleShape,
        color = if (chosen) colors.secondaryContainer else Color.Transparent,
        contentColor = if (chosen) colors.onSecondaryContainer else colors.onSurface,
        border = if (chosen) null else BorderStroke(1.dp, colors.outline),
        modifier = modifier.heightIn(min = 48.dp).semantics { role = Role.RadioButton },
    ) {
        Row(
            Modifier.padding(start = 12.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = chosen, onClick = null, modifier = Modifier.size(20.dp))
            Text(label(option), style = labelStyle, modifier = Modifier.padding(start = 8.dp))
        }
    }
}
