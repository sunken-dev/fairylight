# Fairylight: first Android version

## App description

**Look for the lights, or press the light.**

Fairylight helps you reach the awareness team, even in a cellar with no reception. See someone wearing a light chain? Talk to them. Can't see one? Hold the light in the app for two seconds, and your alert is passed from phone to phone until it reaches the team. The app tells you when they have it and when someone is coming.

Scan the code at the entrance before you go down. If no answer comes, go to the help point the organizer picked (the bar unless they chose another zone).

## Scope

- One app in the store with two modes: **guest** (default) and **team** (unlocked by scanning the team code).
- Guests raise alerts and pass messages on. The team receives, answers and records sightings.
- Everything works offline and is wiped after the party, except a technical log.
- Most guests carry no phone, so team phones and old phones at fixed spots (anchors) are the backbone.
- Later: iPhone version (much stricter about background Bluetooth, to be checked), help buttons, relay boards.

## Features

**Guests**
- One help button, shaped as a glowing bulb, held for two seconds. No login, no settings. Works even without tonight's code, but then only shows "sending".
- Three states: "sending, not received yet", "team received it", "someone is coming". The last two only after a signed reply.
- No phone with the app nearby: say so at once. No "received" within two minutes, or nobody coming five minutes later: go to the help point.
- After sending, guests can add their wrist number (optional, never delays the alert). The team sees it as unverified, since anyone can type any number.
- Dark, silent screen; replies arrive as vibration, so nobody nearby notices.
- Shows public alerts from the team.

**Team**
- Each phone sets a short name once, shown on what it sends.
- Alerts with zone, age, "I'm coming" and "resolved". Phones ring and vibrate until someone is coming, even in silent mode (test this).
- Sighting reports by wrist number and category, repeats highlighted
- Broadcast to the team in one tap
- Status: free or busy, with how long ago it was last heard. No shifts or handover: anyone with the team code counts as on duty.
- Missing person: wrist number and short note, open until marked found. Guests ask a team member; no extra guest screen.
- Public alert to all guest phones, confirmed before sending, signed so guests can't fake it. It only reaches phones with the app and Bluetooth on, so it never replaces the evacuation procedure.

## Setup guide in the app (battery and permissions)

It opens by itself on first start, for guests and team, one screen at a time, each with one sentence of explanation and one button:

1. Allow "Nearby devices" and notifications (Android 8 to 11: also location, switched on).
2. Turn Bluetooth on (Android's own dialog).
3. Let the app run without battery restrictions (opens the Android dialog directly).
4. Extra step on Samsung, Xiaomi and similar phones: pictures of their own battery setting (see dontkillmyapp.com).
5. A green "You're ready" screen.

**Keeping it on:** check again at every start and regularly while running. Android reports everything except step 4; if the app finds a gap in its own log (it was stopped), it shows step 4 again. Anything wrong: a notification and a red banner with a "Fix" button. Android withdraws permissions from apps unused for months, so this matters between parties.

Google Play allows the direct battery dialog only for some kinds of app (to be checked). Fallback: open the app's own settings page, with a picture of what to tap.

Background activity stops when the event expires. Guests leaving early can switch it off in the notification.

## Build order

Each step ends with a test. Don't move on until it passes. Open the Play account now: its testing rule takes weeks.

| Step | Build | Done when |
|---|---|---|
| 1. Radio test and meter | Two phones pass a message, screen off, inside the advertisement and over a connection. Meter, battery guide, debug screen | Works after 10 hours in a pocket; battery use and discovery time noted; the meter leads you to the other phone |
| 2. Venue walk | Both phones through the venue, empty and during a party (bodies absorb Bluetooth) | A sketch of where phones hear each other; anchor spots |
| 3. Event setup and keys | Team and entrance codes, encryption, signing, expiry (before the mesh: they set message sizes) | One scan sets up a phone offline; a guest phone passes team data on but can't read or fake it |
| 4. Mesh | Store and forward, three or more phones (add an old one) | A message reaches a phone never in range of the sender |
| 5. Alerts and zones | Hold-to-alert, team ringing, signed replies, anchors | The guest sees each state only when it really happened; the alert shows the correct zone |
| 6. Team features | Sightings, broadcast, status, missing person, public alert | A sighting takes three taps plus the number |
| 7. Field test | Team only at one party, then guests. Brief the team with a one-page card; usual rounds continue | Real range, delay and battery use known; fallback times set |

## Event setup and security

Fresh codes for every party, made on a "New event" screen. Trust comes from where codes are shown, not from the app.

- **Team code**, shown on a screen at the meeting point, never printed: event ID and date, team key, signing key, version, expiry, zones (short names). A photo gives team access for that party only. Anchors use it but keep only the event and their zone.
- **Entrance code**, a poster where there is still reception: download link (for the phone camera), event ID, expiry, two **public** keys (one to check replies, one to encrypt wrist numbers). Guests scan it in the app to switch on for the night. Guest phones take the public key only from this code, never over Bluetooth, or anyone could slip in a fake. Team phones can show it too.

Team messages are encrypted; guest phones pass them on unread. Replies and public alerts are signed, and replies name the alert they answer, so they can't be faked or reused. Guest alerts stay unencrypted, so they are small and fast. A wrist number follows as a separate message that only the team can read, over the reliable path (needs tonight's code). Each message carries its own ID and the event ID, so copies and replays are ignored. Against spam, phones pass on only a few new alerts per minute from any one phone. Use an established crypto library (Tink or libsodium; check Android 8 support).

**One shared team key:** any team phone can read everything and pose as another member. Fine for 15 people. Team mode needs a phone with a screen lock.

**Lost team phone:** the lead shows a new team code (higher version, same signing key) at the meeting point; members rescan as they pass. Phones with it ignore the old key and show "someone is still on the old code". Keys only change by scanning. The signing key stays (guests can't rescan), so a lost unlocked phone could fake replies until the party ends.

**Clocks** can be wrong, and nothing corrects them offline. Set the expiry a few hours after the party, and warn on scanning if the phone's clock disagrees with the code. An open alert or missing person delays the wipe, by a day at most. Show "x min ago" from an age each phone adds to while holding a message, never by comparing clocks; the newest status wins by a per-phone counter.

## Debug screen

Hidden behind several taps on the version number, and only after the team code has been scanned (always on in development builds).

- Phones and anchors in range, with signal strength
- Last messages: type, time, which phone created it, how many hops
- Messages waiting to be passed on, and time of last sync
- Device model, Android and app version, battery, permissions, whether it can advertise
- Log export: technical data only, so it can outlive the wipe

## Finding the person

- **Warmer/colder meter (first version):** average the signal strength over a few seconds and show the trend, not a distance. During an alert the guest phone advertises faster. It only works when the two phones hear each other directly; otherwise the alert shows the zone.
- **Turn-around bearing (experiment, later):** nothing else depends on it.

## Technical choices

- **Language:** Kotlin. Keep sync and alert logic in a module with no Android code, so an iPhone version can reuse it.
- **Background:** a foreground service with a permanent notification, type "connected device" (Android 14+ requires a type; avoid "data sync", which Android 15 limits to about 6 hours a day; to be checked). Start it while the app is open; Android 12+ mostly blocks starting it from the background.
- **Scanning:** filter on the app's own ID so it continues with the screen off, though less often. Android ignores apps that start more than about 5 scans in 30 seconds and may slow scans running over 30 minutes: restart about every 25 minutes (to be checked).
- **Advertising:** 31 bytes, about 10 left after the app's 128-bit ID (to be checked). Leave out the phone's name; don't rely on Bluetooth 5 long advertisements. Phones change their Bluetooth address, so each advertises a random ID, new each party, for the meter to follow. Some phones can't advertise: they pass messages on but can't be found.
- **Transport, two paths.** Fast: a guest alert (ID, zone, hops) fits in the advertisement, and every phone that hears it repeats it for a while. Reliable: phones advertise a summary of what they hold; if it differs they connect briefly and swap what is missing, urgent first. Signed and encrypted messages only go this way (a signature alone is 64 bytes). Connections often fail and a phone holds only a few at once, so keep them short and retry.
- **Data:** a list of messages, each with a unique ID, so copies are harmless.
- **Android versions:** 8.0 and newer. Version 12 changed the Bluetooth permissions, so test on an older and a newer phone. Zones from anchors may count as location use, needing location permission on 12+ too (to be checked).
- **QR scanner:** fully offline; Google's scanner may need a download first (to be checked).

## Anchors and zones without buying hardware

Zones only work if something stays put, and behind thick walls anchors also carry messages where few phones are. Use **old Android phones** (Android 8+, able to advertise) on power at fixed spots, each set to a zone: meeting point and big room first, then corridor bends from the venue walk. Mount them out of reach; check old batteries for swelling. Not enough phones: nRF52840 boards next.

A guest phone adds the zone of the strongest anchor it hears to its alert; otherwise the first anchor or team phone to receive it does. Team members tap their zone; guests never choose one.

## Getting it onto phones

- A downloaded app file is free, but guests must allow the install, and some won't. Google's developer verification for such apps is expected to widen during 2027 (check rules and fees).
- Google Play is easier, with a one-time fee of about $25. New personal accounts first need a 14-day closed test with about 12 testers (the team); organisation accounts need a D-U-N-S number. Play also wants declarations for the foreground service and battery exemption, and a data safety form (all to be checked).

## Limits to tell the team

- Delivery is not guaranteed; the fallback to the help point stays.
- Most guests carry no phone, and only Android phones with the app can alert. The app adds to the rounds, never replaces them.
- Anyone can send an alert, including a fake one.
- Report a lost team phone at once. Charge phones; carry a power bank.

## Open decisions

- Keep a short incident summary after the wipe?
- Play account as a person or the organisation? Which app languages?
- After the venue walk: enough old phones, or relay boards early?

*Platform rules and prices are from memory and should be checked.*
