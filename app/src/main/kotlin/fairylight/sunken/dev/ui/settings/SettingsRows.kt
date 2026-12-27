package fairylight.sunken.dev.ui.settings

import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fairylight.sunken.dev.R
import fairylight.sunken.dev.ui.common.AppTopBar
import fairylight.sunken.dev.ui.common.IconBadge
import fairylight.sunken.dev.ui.common.SectionHeader
import fairylight.sunken.dev.ui.theme.card

/** A page of settings that leads back to where it was opened: [content] scrolls as one column. */
@Composable
internal fun SettingsPage(title: String, onBack: () -> Unit, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    SettingsScaffold(title, onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}

/** The frame of a [SettingsPage], for content that scrolls by itself. */
@Composable
internal fun SettingsScaffold(title: String, onBack: () -> Unit, content: @Composable (androidx.compose.foundation.layout.PaddingValues) -> Unit) {
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            AppTopBar(
                title = title,
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.navigate_back))
                    }
                },
            )
        },
        content = content,
    )
}

@Composable
internal fun SettingsHeading(title: String) = SectionHeader(title, Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp))

@Composable
internal fun SettingsGroup(title: String, content: @Composable () -> Unit) {
    SettingsHeading(title)
    SettingsCard(content)
}

/** Settings rows on one card. */
@Composable
internal fun SettingsCard(content: @Composable () -> Unit) {
    Card(
        shape = MaterialTheme.shapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(vertical = 4.dp)) { content() }
    }
}

/** The badge leading every settings row, in one colour throughout. */
@Composable
internal fun SettingsBadge(icon: ImageVector) {
    IconBadge(icon, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
}

/**
 * A row with a switch, laid out like [SettingsRow]. While the stored choice is read the switch
 * keeps its place unseen and the row cannot be toggled, so nothing moves or flips once it is known.
 */
@Composable
internal fun SettingsSwitchRow(icon: ImageVector, title: String, summary: String, setting: SwitchSetting, onChange: (Boolean) -> Unit) {
    val on = setting.on
    ListItem(
        leadingContent = { SettingsBadge(icon) },
        supportingContent = { Text(summary) },
        trailingContent = {
            if (on == null) {
                Switch(checked = false, onCheckedChange = null, modifier = Modifier.alpha(0f))
            } else {
                Switch(checked = on, onCheckedChange = null)
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = if (on == null) {
            Modifier.semantics(mergeDescendants = true) {}
        } else {
            Modifier.toggleable(value = on, role = Role.Switch, onValueChange = onChange)
        },
    ) { Text(title) }
}

@Composable
internal fun SettingsRow(icon: ImageVector, title: String, summary: String, onClick: () -> Unit) {
    ListItem(
        leadingContent = { SettingsBadge(icon) },
        supportingContent = { Text(summary) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(role = Role.Button, onClick = onClick),
    ) { Text(title) }
}
