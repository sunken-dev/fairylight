package fairylight.sunken.dev.team

import fairylight.core.event.EventInfo

/** How loud a team phone rings for alerts. */
enum class AlertSound {
    /** The alarm sound at full alarm volume while ringing; the volume is restored afterwards. The default. */
    FULL_VOLUME,

    /** The alarm sound at the phone's alarm volume, raised to the lowest step if it is 0. */
    ALARM_VOLUME,

    /** No sound, vibration only. */
    VIBRATE_ONLY,
}

/** The team member's choice how alerts ring (Settings › Alerts). */
data class AlertPrefs(
    val ringWhenSilent: Boolean = true,
    val sound: AlertSound = AlertSound.FULL_VOLUME,
    /** The ringing sound: null for the app's own alarm sound, [PHONE_ALARM] for the phone's, else a content URI. */
    val soundUri: String? = null,
    /** Vibrates for every alert, also in silent mode and Do Not Disturb. */
    val alwaysVibrate: Boolean = false,
) {
    companion object {
        /** [soundUri] value for the phone's own default alarm sound. */
        const val PHONE_ALARM = "phone-alarm"
    }

    /** Whether alerts vibrate whatever the phone is set to; "vibrate only" always does, or nothing would be left of an alert. */
    val vibratesAlways: Boolean get() = alwaysVibrate || sound == AlertSound.VIBRATE_ONLY

    /**
     * This phone's choice under the organizer's rules for [event]: silent alarms only vibrate (and win over loud ones);
     * loud alarms ring at full volume even in silent mode; the default-sound rule uses the app's sound; always vibrating adds to any of them.
     */
    fun within(event: EventInfo?): AlertPrefs {
        if (event == null) return this
        if (event.silentAlarms) return copy(sound = AlertSound.VIBRATE_ONLY)
        val vibrating = if (event.alwaysVibrate) copy(alwaysVibrate = true) else this
        val loud = if (event.loudAlarms) vibrating.copy(ringWhenSilent = true, sound = AlertSound.FULL_VOLUME, alwaysVibrate = vibrating.vibratesAlways) else vibrating
        return if (event.defaultAlarmSound) loud.copy(soundUri = null) else loud
    }

    /** How an escalated call rings: at full volume, even in silent mode, unless the organizer chose silent alarms. */
    fun escalatedWithin(event: EventInfo?): AlertPrefs =
        copy(ringWhenSilent = true, sound = AlertSound.FULL_VOLUME, alwaysVibrate = vibratesAlways).within(event)

    /** Whether to play a sound now; a phone switched to silent or vibrate only vibrates unless [ringWhenSilent]. */
    fun withSound(phoneSilenced: Boolean): Boolean = sound != AlertSound.VIBRATE_ONLY && (ringWhenSilent || !phoneSilenced)
}
