package fairylight.sunken.dev.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import fairylight.sunken.dev.R

/** Profile › This phone: how the phone behaves, whatever the event; the first two rows only on team phones. */
@Composable
fun ThisPhoneScreen(
    ui: SettingsUi,
    onBack: () -> Unit,
    onAlertSettings: () -> Unit,
    onShareBattery: (Boolean) -> Unit,
    onWifiRangeExtender: (Boolean) -> Unit,
    onSetupGuide: () -> Unit,
) {
    val context = LocalContext.current
    SettingsPage(stringResource(R.string.settings_this_phone), onBack) {
        SettingsCard {
            if (ui.event == EventSettingsState.TEAM) {
                SettingsRow(Icons.Filled.Notifications, stringResource(R.string.settings_alert_settings), stringResource(R.string.settings_alert_settings_summary), onAlertSettings)
            }
            if (ui.shareBattery != null) {
                SettingsSwitchRow(
                    ImageVector.vectorResource(R.drawable.ic_battery),
                    stringResource(R.string.settings_share_battery),
                    stringResource(R.string.settings_share_battery_summary),
                    ui.shareBattery,
                    onShareBattery,
                )
            }
            if (ui.wifiRangeExtender != null) {
                SettingsSwitchRow(
                    ImageVector.vectorResource(R.drawable.ic_wifi),
                    stringResource(R.string.settings_wifi_range_extender),
                    stringResource(R.string.settings_wifi_range_extender_summary),
                    ui.wifiRangeExtender,
                    onWifiRangeExtender,
                )
            }
            SettingsRow(Icons.Filled.Build, stringResource(R.string.settings_setup), stringResource(R.string.settings_setup_summary), onSetupGuide)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                SettingsRow(
                    ImageVector.vectorResource(R.drawable.ic_language),
                    stringResource(R.string.settings_language),
                    stringResource(R.string.settings_language_summary),
                    onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_APP_LOCALE_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                        )
                    },
                )
            }
        }
    }
}
