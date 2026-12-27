package fairylight.sunken.dev.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fairylight.sunken.dev.R

/** Profile › Help and app › Attribution: who makes the app and what it is built with; [software] is null until read. */
@Composable
fun AttributionScreen(software: ThirdPartySoftware?, onBack: () -> Unit, onLicense: (License) -> Unit) {
    SettingsScaffold(stringResource(R.string.attribution_title), onBack) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            item {
                SettingsCard {
                    Person("Dominik Moser", stringResource(R.string.attribution_developer))
                    Person("Vesna Fülle", stringResource(R.string.attribution_quality))
                }
            }
            if (software != null) {
                item {
                    SettingsGroup(stringResource(R.string.attribution_licenses)) {
                        software.licenses.forEach { license ->
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                modifier = Modifier.clickable(role = Role.Button) { onLicense(license) },
                            ) { Text(license.name) }
                        }
                    }
                }
                item { SettingsHeading(stringResource(R.string.attribution_software, software.components.size)) }
                items(software.components) { component ->
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).semantics(mergeDescendants = true) {}) {
                        Text(component.name, style = MaterialTheme.typography.bodyLarge)
                        val small = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                        component.detail?.let { Text(it, style = small) }
                        Text(software.namesOf(component), style = small)
                    }
                }
            }
        }
    }
}

@Composable
private fun Person(name: String, role: String) {
    ListItem(
        supportingContent = { Text(role) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.semantics(mergeDescendants = true) {},
    ) { Text(name) }
}

/** The text of one license, as its authors wrote it: in English in every language. */
@Composable
fun LicenseScreen(name: String, paragraphs: List<String>, onBack: () -> Unit) {
    SettingsScaffold(name, onBack) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(paragraphs) { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}
