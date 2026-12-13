package fairylight.sunken.dev.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import fairylight.sunken.dev.BuildConfig
import fairylight.sunken.dev.R

/** What the settings screen needs to know about tonight's event. */
enum class EventSettingsState { NONE, GUEST, TEAM }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    event: EventSettingsState,
    onBack: () -> Unit,
    onPractice: () -> Unit,
    onSetupGuide: () -> Unit,
    onScan: () -> Unit,
    onOrganize: () -> Unit,
    onShowCodes: () -> Unit,
    onLeaveEvent: () -> Unit,
    onAboutTapped: () -> Unit = {},
) {
    val context = LocalContext.current
    var confirmLeave by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.navigate_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            SettingsRow(
                title = stringResource(R.string.settings_scan),
                summary = stringResource(R.string.settings_scan_summary),
                onClick = onScan,
            )
            if (event == EventSettingsState.NONE) {
                SettingsRow(
                    title = stringResource(R.string.settings_organize),
                    summary = stringResource(R.string.settings_organize_summary),
                    onClick = onOrganize,
                )
            }
            if (event == EventSettingsState.TEAM) {
                SettingsRow(
                    title = stringResource(R.string.team_show_codes),
                    summary = stringResource(R.string.settings_codes_summary),
                    onClick = onShowCodes,
                )
            }
            if (event != EventSettingsState.NONE) {
                SettingsRow(
                    title = stringResource(R.string.settings_leave),
                    summary = stringResource(R.string.settings_leave_summary),
                    onClick = { confirmLeave = true },
                )
            }
            HorizontalDivider()
            SettingsRow(
                title = stringResource(R.string.settings_practice),
                summary = stringResource(R.string.settings_practice_summary),
                onClick = onPractice,
            )
            SettingsRow(
                title = stringResource(R.string.settings_setup),
                summary = stringResource(R.string.settings_setup_summary),
                onClick = onSetupGuide,
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                SettingsRow(
                    title = stringResource(R.string.settings_language),
                    summary = stringResource(R.string.settings_language_summary),
                    onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_APP_LOCALE_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                        )
                    },
                )
            }
            HorizontalDivider()
            ListItem(
                supportingContent = { Text(stringResource(R.string.settings_version, BuildConfig.VERSION_NAME)) },
                modifier = Modifier.clickable(onClick = onAboutTapped),
            ) {
                Text(stringResource(R.string.settings_about))
            }
        }
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text(stringResource(R.string.settings_leave_title)) },
            text = { Text(stringResource(R.string.settings_leave_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmLeave = false
                    onLeaveEvent()
                }) { Text(stringResource(R.string.settings_leave_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text(stringResource(R.string.bulb_confirm_cancel)) } },
        )
    }
}

@Composable
private fun SettingsRow(title: String, summary: String, onClick: () -> Unit) {
    ListItem(
        supportingContent = { Text(summary) },
        modifier = Modifier.clickable(role = Role.Button, onClick = onClick),
    ) { Text(title) }
}
