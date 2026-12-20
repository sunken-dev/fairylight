# Alarm silent on a Samsung phone

A Samsung test phone stayed silent for alerts, whatever the app's settings. This page lists what can
silence the alarm, how to check each cause on the phone, and the fix.

How the alarm rings (see `AlertRinger`): the app posts one notification on the channel
**Alerts for the team** (or **Alerts for the team (vibrate only)**). The channel has high importance,
category *alarm* and the sound attribute *alarm*, and the notification repeats its sound until it is
cancelled. Android itself plays the sound, on the **alarm volume**. The app plays no sound of its own and
uses no full-screen intent.

Connect the phone and run the checks with `adb`:

    adb devices -l                                     # the Samsung must be listed
    adb shell dumpsys notification --noredact > notif.txt
    adb shell dumpsys audio > audio.txt

Most checks look into these two files. The Settings paths are for One UI 6/7 and may be named a little
differently on other versions (not yet checked on the phone).

## 1. The phone never got the alert

The phone has to be in the team, Fairylight has to be running, and it must not be a beacon. A beacon
(*Use this phone as a beacon*) never rings. When Samsung puts the app to sleep, the service stops and
no alert arrives at all.

- Check: the Fairylight notification **Passing on alerts** is shown. In the app's Debug screen, the
  tech log shows `service started` and no `could not start in foreground`.
- `adb shell dumpsys deviceidle whitelist` must list `user,fairylight.sunken.dev,…`.
- `adb shell cmd appops get fairylight.sunken.dev RUN_ANY_IN_BACKGROUND` must not say `ignore`.
- Fix (user): Settings › Apps › Fairylight › Battery › **Unrestricted**. Settings › Battery ›
  Background usage limits: Fairylight must not be under **Sleeping apps** or **Deep sleeping apps**; add it
  to **Never sleeping apps**. The app's setup screen asks only for the first.

## 2. The alarm volume is 0

Android plays no notification sound on a stream whose volume is 0. Silent and vibrate mode do not touch
the alarm volume, but the alarm volume slider itself can be at 0 (AOSP stops at 1; whether One UI goes
to 0 is not yet checked on the phone).

- Check in `audio.txt`, section `- STREAM_ALARM:`: `Muted: false` and `streamVolume:` above 0. Under
  `Ringer mode:`, `ringer mode affected streams` must not list `STREAM_ALARM`.
- Fix (code, done): with sound on, an alarm volume of 0 is raised to the lowest step while the alert
  rings, and set back afterwards. **Full volume** (the default) raises it to the top.
- Fix (user): Settings › Sounds and vibration › Volume › **Alarms** up.

## 3. The channel was set to silent

Android keeps a channel's sound and importance once it exists; only the user can change them. A long
press on the notification and **Silent**, or switching the category off, mutes every later alert. The
app cannot undo this.

- Check in `notif.txt`: find `NotificationChannel{mId='alerts_app_sound'` (Fairylight sound),
  `'alerts'` (phone's alarm sound) or `'alerts_sound_…'` (other sound). It needs `mImportance=4`, an
  `mSound=` that is not `null`, `usage=USAGE_ALARM` and `mDeleted=false`. `mUserLockedFields` other
  than `0` means the user changed the channel.
- Also check the app as a whole: the line `AppSettings: fairylight.sunken.dev (…) importance=…` must not
  say `importance=NONE` (notifications off).
- Fix (user): Settings › Notifications › App notifications › Fairylight › Notification categories ›
  **Alerts for the team** › **Alert**, sound on. To start over, clear the app's storage or reinstall:
  a deleted channel that is created again comes back with its old settings.

## 4. Do Not Disturb blocks alarms

The alarm counts as an *alarm* for Do Not Disturb, so it rings when DND allows alarms. It does not ring
in total silence, nor when alarms are switched off in DND or in a mode (Sleep, Theatre…).

- Check in `notif.txt`: `mZenMode=ZEN_MODE_OFF` is fine; `ZEN_MODE_ALARMS` and
  `ZEN_MODE_IMPORTANT_INTERRUPTIONS` are fine if the active policy has `alarms=allow`;
  `ZEN_MODE_NO_INTERRUPTIONS` mutes. In `audio.txt`, `zen mode:` shows the same.
- Try it: `adb shell cmd notification set_dnd alarms` (alarms only, should ring), then
  `adb shell cmd notification set_dnd off`.
- Fix (user): Settings › Modes (or Notifications › Do not disturb) › each mode › **Alarms** on, or add
  Fairylight to the apps allowed in that mode. `setBypassDnd` is not needed for alarms and is not used.

## 5. Something else holds the sound

Android skips the sound while another app holds exclusive audio focus (a call, a voice recorder) and
mutes alerts that come less than a second after the app's last sound. A looping ringtone playing (an
incoming call) also mutes it.

- Check in `audio.txt`, `Audio Focus stack entries`: no entry with `AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE`.
- `adb logcat -s NotificationService` while an alert comes in: `Muting recently noisy` means the
  rate limit.

## 6. Sound turned into vibration by a phone setting

- Android 15+: **Notification cooldown** › *vibrate for notifications when unlocked* plays only the
  vibration while the phone is unlocked and in use. Alarms are exempt from the cooldown itself, but not
  from this option. Check: `adb shell settings get system notification_cooldown_vibrate_unlocked` is
  `1`. Fix (user): turn that option off.
- Samsung: Settings › Accessibility › Hearing enhancements › **Mute all sounds** mutes everything.
- The event can set **Silent alerts** (vibrate only, set by the organizer). The Alert sound page then
  says so. A phone in silent or vibrate mode only vibrates when **Ring in silent mode** is off.

## 7. Ruled out by the code

- Full-screen intent (`canUseFullScreenIntent`, Android 14+): the alarm does not use one, so its
  permission cannot silence it.
- App sound file: the Fairylight sound is addressed by resource number
  (`android.resource://fairylight.sunken.dev/<number>`). The debug, staging and release builds all
  give it the same number (`0x7f0f0000`), so the channel's sound still points at it.
- MediaPlayer lifecycle: only the preview on the Alert sound page uses a player. Alerts are played by
  Android from the channel. The preview also plays on the alarm volume, so at 0 it is silent too.
- Missing notification permission: the setup screen asks for it; without it no alert is shown at all,
  not just a silent one.
