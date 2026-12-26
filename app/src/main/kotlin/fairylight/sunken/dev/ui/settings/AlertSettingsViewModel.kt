package fairylight.sunken.dev.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fairylight.core.event.EventInfo
import fairylight.sunken.dev.settings.SettingsRepository
import fairylight.sunken.dev.team.AlertPrefs
import fairylight.sunken.dev.team.AlertSound
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Settings › Alerts: this phone's choice, the picked sound's name and tonight's rules ([event]); null without an event. */
data class AlertSettingsUi(
    val prefs: AlertPrefs = AlertPrefs(),
    val customSoundName: String? = null,
    val event: EventInfo? = null,
)

/**
 * How alerts ring on this phone. The picked sound's name is looked up on [io] (the media
 * provider can be slow); choices are saved in [writes], the app's scope, so closing the screen
 * right after a choice never loses it.
 */
class AlertSettingsViewModel(
    private val settings: SettingsRepository,
    /** The stored choice, already read, so the first frame shows it. */
    prefs: StateFlow<AlertPrefs>,
    event: StateFlow<EventInfo?>,
    private val soundName: (uri: String) -> String?,
    private val writes: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val customSoundName = prefs
        .map { it.soundUri?.takeUnless { uri -> uri == AlertPrefs.PHONE_ALARM } }
        .distinctUntilChanged()
        .map { uri -> uri?.let { withContext(io) { runCatching { soundName(it) }.getOrNull() } } }

    val ui: StateFlow<AlertSettingsUi> = combine(prefs, customSoundName, event) { current, name, info ->
        AlertSettingsUi(current, name, info)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AlertSettingsUi(prefs.value, event = event.value))

    fun setRingWhenSilent(ring: Boolean) = save { setRingWhenSilent(ring) }

    fun setAlwaysVibrate(on: Boolean) = save { setAlwaysVibrate(on) }

    fun setAlertSound(sound: AlertSound) = save { setAlertSound(sound) }

    fun useAppSound() = save { setAlertSoundUri(null) }

    fun usePhoneSound() = save { setAlertSoundUri(AlertPrefs.PHONE_ALARM) }

    /** [uri] null: the picker chose the app's own sound. */
    fun pickedSound(uri: String?) = save { setAlertSoundUri(uri) }

    private fun save(write: suspend SettingsRepository.() -> Unit) {
        writes.launch { settings.write() }
    }
}
