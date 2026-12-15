package fairylight.sunken.dev.team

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
    /** Whether to play a sound now; a phone switched to silent or vibrate only vibrates unless [ringWhenSilent]. */
    fun withSound(phoneSilenced: Boolean): Boolean = sound != AlertSound.VIBRATE_ONLY && (ringWhenSilent || !phoneSilenced)
}
