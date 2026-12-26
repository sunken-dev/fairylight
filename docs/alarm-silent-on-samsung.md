# Alert silent on a Samsung phone

A Samsung test phone stayed silent for alerts, whatever the app's settings. This page lists what can
still silence an alert, how to check each cause on the phone, and the fix.

How an alert rings (see `AlertRinger`): the app plays the alert sound itself, in a loop, until
someone is coming or the alert is muted or resolved. It plays as an *alarm* (`USAGE_ALARM`), on the
**alarm volume**, while Fairylight's service keeps running. At the same time the app shows one
notification on the channel **Alerts for the team**. That notification has no sound; it only vibrates,
again and again, and offers **Mute 1 min**. The app uses no full-screen intent.

When Android does not let the app play sound (it refuses the app *audio focus*, see §5), the app plays
nothing and shows the notification on the channel **Alerts for the team (backup sound)** instead. Android
then plays the chosen sound itself, as an alarm, until the notification goes away.

Connect the phone and run the checks with `adb`:

    adb devices -l                                     # the Samsung must be listed
    adb shell dumpsys notification --noredact > notif.txt
    adb shell dumpsys audio > audio.txt

Most checks look into these two files. While an alert rings, `audio.txt` lists the app's player with
`USAGE_ALARM` among the players. The Settings paths are for One UI 6/7 and may be named a little
differently on other versions (not yet checked on the phone).

## No longer a cause

While the app plays the alert sound itself, Android's notification system does not play it, so
nothing there can mute it (with the backup sound of §5 these causes apply again):

- the limit on how often one app may make a sound (this also covered Fairylight's own chat and report
  notes arriving just before an alert),
- **Notification cooldown** › *vibrate for notifications when unlocked* (Android 15+),
- watches, car systems and other apps that ask Android to keep notifications quiet,
- another app's notification that keeps repeating its sound,
- the channel set to **Silent** by a long press on the notification, or switched off. This still
  removes the pop-up and the vibration, but not the sound.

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

Nothing plays on a stream whose volume is 0. Silent and vibrate mode do not touch the alarm volume, but
the alarm volume slider itself can be at 0 (AOSP stops at 1; whether One UI goes to 0 is not yet
checked on the phone).

- Check in `audio.txt`, section `- STREAM_ALARM:`: `Muted: false` and `streamVolume:` above 0. Under
  `Ringer mode:`, `ringer mode affected streams` must not list `STREAM_ALARM`.
- Fix (code, done): with sound on, an alarm volume of 0 is raised to the lowest step while the alert
  rings, and set back afterwards. **Full volume** (the default) raises it to the top.
- Fix (user): Settings › Sounds and vibration › Volume › **Alarms** up.

## 3. Do Not Disturb blocks alarms

The alert sound counts as an *alarm* for Do Not Disturb, so it plays when DND allows alarms. It does not
play in total silence, nor when alarms are switched off in DND or in a mode (Sleep, Theatre…).

- Check in `notif.txt`: `mZenMode=ZEN_MODE_OFF` is fine; `ZEN_MODE_ALARMS` and
  `ZEN_MODE_IMPORTANT_INTERRUPTIONS` are fine if the active policy has `alarms=allow`;
  `ZEN_MODE_NO_INTERRUPTIONS` mutes. In `audio.txt`, `zen mode:` shows the same.
- Try it: `adb shell cmd notification set_dnd alarms` (alarms only, should ring), then
  `adb shell cmd notification set_dnd off`.
- Fix (user): Settings › Modes (or Notifications › Do not disturb) › each mode › **Alarms** on.
  `setBypassDnd` is not needed for alarms and is not used.

## 4. Sound switched off on the phone or for the event

- Samsung: Settings › Accessibility › Hearing enhancements › **Mute all sounds** mutes everything.
- The event can set **How the team is notified** to **Silent** (vibrate only, set by the organizer). The Alert sound page then
  says so. A phone in silent or vibrate mode only vibrates when **Ring in silent mode** is off.
- With **Always vibrate** (or vibrate only) the app vibrates itself as an alarm, on the channel **Alerts that always vibrate**,
  so the notification settings above do not stop it; Do Not Disturb without alarms does.

## 5. Android 17 and later: the service was started in the background

From Android 17, an app may play sound in the background only from a service that was started while
the app was on screen or after a tap (ASSUMPTION, unverified on a phone: Fairylight's service counts as
such when it starts from the app). When Android restarts the service on its own, it mutes the app's
own sound without an error, but it refuses the app audio focus first. The app asks for audio focus
before it plays, and when it is refused it rings with the backup sound: the notification on
**Alerts for the team (backup sound)**, played by Android.

- Check: `adb shell dumpsys audio | grep AudioHardening` shows an entry for `fairylight.sunken.dev`;
  in `notif.txt` the ringing notification is on a channel `alerts_app_sound`, `alerts` or
  `alerts_sound_…` with `mImportance=4` and an `mSound=` that is not `null`.
- The backup sound can be muted by everything listed under "No longer a cause", e.g. that channel set
  to **Silent**. Fix (user): open Fairylight once, so its service starts again from the app and plays
  the sound itself; or Settings › Notifications › App notifications › Fairylight › **Alerts for the
  team (backup sound)** › **Alert**, sound on.

## 6. Ruled out by the code

- Full-screen intent (`canUseFullScreenIntent`, Android 14+): the alert does not use one, so its
  permission cannot silence it.
- App sound file: the Fairylight sound is addressed by resource number
  (`android.resource://fairylight.sunken.dev/<number>`). A chosen sound that cannot be opened any more
  (deleted, no longer readable, no phone alarm sound set) is replaced by the Fairylight sound.
- Sound player: one player per ringing alert, stopped on every way ringing ends (someone is coming,
  muted, resolved, the service ends). It keeps the phone awake only while it plays. The preview on the
  Alert sound page stops when an alert starts ringing.
- Missing notification permission: the setup screen asks for it; without it no alert is shown and no
  sound plays.
