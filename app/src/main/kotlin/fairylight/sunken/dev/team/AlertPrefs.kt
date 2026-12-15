package fairylight.sunken.dev.team

import fairylight.core.event.EventInfo

/** How loud a team phone rings for alerts. */
enum class AlertSound {
    /** The alarm sound at the phone's alarm volume. */
    ALARM_VOLUME,

    /** The alarm sound at full alarm volume while ringing; the volume is restored afterwards. */
    FULL_VOLUME,

    /** No sound, vibration only. */
    VIBRATE_ONLY,
}

/** The team member's choice how alerts ring (Settings › Alerts). */
data class AlertPrefs(
    val ringWhenSilent: Boolean = true,
    val sound: AlertSound = AlertSound.ALARM_VOLUME,
    /** The chosen ringing sound (a content URI); null: the phone's default alarm sound. */
    val soundUri: String? = null,
) {
    /** This phone's choice under the organizer's rules for [event]: silent alarms only vibrate; the default-sound rule uses the app's sound. */
    fun within(event: EventInfo?): AlertPrefs = when {
        event == null -> this
        event.silentAlarms -> copy(sound = AlertSound.VIBRATE_ONLY)
        event.defaultAlarmSound -> copy(soundUri = null)
        else -> this
    }

    /** Whether to play a sound now; a phone switched to silent or vibrate only vibrates unless [ringWhenSilent]. */
    fun withSound(phoneSilenced: Boolean): Boolean = sound != AlertSound.VIBRATE_ONLY && (ringWhenSilent || !phoneSilenced)
}
