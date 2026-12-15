package fairylight.sunken.dev.ui.settings

import androidx.core.net.toUri
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.activity.result.contract.ActivityResultContract

/** The picked sound as an [fairylight.sunken.dev.team.AlertPrefs.soundUri] value. */
data class PickedSound(val value: String?)

/** Opens the phone's own sound picker for alarm sounds, starting at [current] (a URI string). */
class PickAlertSound : ActivityResultContract<String?, PickedSound?>() {
    override fun createIntent(context: Context, input: String?): Intent =
        Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
            .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, input?.takeUnless { it == fairylight.sunken.dev.team.AlertPrefs.PHONE_ALARM }?.toUri() ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))

    override fun parseResult(resultCode: Int, intent: Intent?): PickedSound? {
        if (resultCode != Activity.RESULT_OK || intent == null) return null
        val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
        }
        // "Default" comes back as the default-alarm URI: store it as the phone's alarm, so it follows the phone's setting.
        val default = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        return PickedSound(if (uri == null || uri == default) fairylight.sunken.dev.team.AlertPrefs.PHONE_ALARM else uri.toString())
    }
}
