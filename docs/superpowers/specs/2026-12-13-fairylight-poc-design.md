# Fairylight PoC – Android app design

Date: 2026-12-13 · Source: `Fairylight Android build plan.md` (the "plan") · Package: `fairylight.sunken.dev`

## Intent

A working Android app that guests, the awareness team and the organizer can hold in their hands during a pitch, and that already does the real thing: a guest holds the light, the alert travels phone to phone over Bluetooth, the team sees it and answers, the guest feels the answer. "Fully functional, without polish and extras": every feature in the plan's *Features*, *Setup guide*, *Event setup and security*, *Debug screen* and *Finding the person* sections works end to end; visuals are clean and consistent but not final, and items the plan marks *later* are out.

The plan's build order (radio test → venue walk → …) is a field-validation order. This PoC builds steps 1, 3, 4, 5, 6 in code at once; steps 2 and 7 (venue walk, field test) stay manual and happen with this app.

## Audiences and what success looks like

- **Guests:** understand in seconds what the bulb does and trust that it is discreet (dark, silent, vibration only).
- **Awareness team:** see that alerts, "I'm coming", sightings, broadcast, missing person and status work between real phones, offline.
- **Organizer:** can create an event, show the two codes, and see that setup is one scan and data is wiped afterwards.
- **Pitch robustness:** the demo works with one phone (practice mode) and with two or more (real Bluetooth).

## Goals, non-goals, anti-goals

Goals
- All plan features for guest, team and organizer, offline, over real BLE.
- Practice mode that doubles as the interactive tutorial (user decision).
- Accessibility and usability on par with current Android and Material 3 guidance.
- Clean architecture with the mesh/protocol logic in a pure-Kotlin module (plan: reusable for iPhone).

Non-goals (this PoC)
- iPhone app, relay boards / nRF52840, turn-around bearing, help buttons.
- Play Store publishing, data-safety form, Play declarations (but the manifest is written so they are possible).
- Final visual polish, marketing screens, more than two languages.
- Guaranteed delivery (the plan's limits stand: fallback to bar / meeting point).

Anti-goals (failure even if it "works")
- A practice/tutorial message ever leaves the phone or is shown as real on another phone.
- A guest sees "received" or "someone is coming" without a valid signed reply.
- Anything that makes a guest's screen bright or noisy, or makes the alert hard to trigger for someone with limited motor control or using TalkBack.
- Personal data surviving the event wipe.

## Approaches considered

- **A. Real BLE (advertisement fast path + GATT reliable path) with a practice mode — chosen.** Only option that answers "does it actually work in the cellar". Cost: biggest build; background BLE varies by vendor and can only be verified on real phones.
- B. All screens on a simulated network only. Faster, but proves nothing about the radio.
- C. Google Nearby Connections. Less radio code, but depends on Play services, gives less control over screen-off and battery behaviour, and fits the later iPhone plan worse.

## User-decided

- Approach A.
- Practice mode **is** the tutorial.
- Gradle wrapper; JDK auto-provisioned by Gradle; Nix allowed for temporary use only, nothing installed permanently.
- Git repository in this folder.
- Logo may be reworked; PNG and SVG stay in sync and get better quality.

## Product design

### Modes and navigation
- First start: **Welcome → Setup guide → start screen**, which offers the guest tour once ("Take a quick tour?"). Joining a team the first time offers the team tour once. Both are offered again when an update raises their tour version (`Tours`), and both can be started any time from Settings › Help (user decision 2026-12-15: call it "tour", not "practice"; the start screen only offers scanning, organizing lives in Settings).
- **Guest** is the default. **Team** unlocks by scanning a team code (requires a screen lock, checked via `KeyguardManager.isDeviceSecure`). A code that arrives from outside the app (NFC, an opened link, shared text or picture) is never joined right away: the app first names the event and whether the phone joins as a guest or as a team phone, with **Join** and **Cancel**; a scan with the app's own camera joins directly (user decision 2026-12-17). **Beacon** is a mode of its own for old phones on power at a fixed spot, without any team key (see "Beacons and network map").
- **Beacons and network map (user decisions 2026-12-14):**
  - **A beacon holds no team key** (user decision 2026-12-26): it relays and says where it is, and can never read what the team writes. It keeps the event's id, name, end and heartbeat interval, the event's public keys, the name of its own zone, and its own keys: an Ed25519 pair for signing and an X25519 pair for receiving, both as raw 32-byte keys (HPKE X25519, HKDF-SHA256, AES-128-GCM), so an ESP32 can do the same.
  - Each beacon gets a **pass** at setup: its two public keys, signed with the event's signing key. Its id is the first 8 bytes of the SHA-256 of those keys. A beacon's reports (network heartbeat, zone of an alert that came without one) are signed with its own key, carry the pass and are sealed to the event's public key that also seals wristband numbers: only team phones read them, and nobody with only the guest code can fake one. A report says nothing but these two things; anything else in it is dropped.
  - Becoming a beacon needs the team code or a team member, in one of three ways. **From the team phone's code:** Beacons and network › Set up a beacon › zone › the phone shows a secret setup code (`FLBS:`) with the beacon's fresh keys, its pass and the event; the new phone scans it under "Make this phone a beacon" (tile beside "Organize an event" while in no event). **With the team code:** the same scanner takes it, asks for the zone, makes keys and pass on the phone and stores nothing of the team code. **From the beacon's code:** the team phone scans the beacon's public code (`FLB2:`, just its two public keys: on a waiting phone's screen or printed on a device without screen or camera), picks the zone, and the setup travels through the mesh, sealed to that beacon. A team phone can also turn itself into a beacon; it leaves the event like any leaving member, and says so first.
  - A new zone is a new setup sealed to the beacon and signed by the event's key; the beacon takes it only from its own event and only when newer than the last. **Stop being a beacon** deletes everything and leaves the event.
  - Not covered: a beacon without an event takes the first valid setup it gets, so whoever sees its code can claim it for an event of their own (see hardware beacons below), and a single beacon cannot be taken out of an event from afar.
  - Network heartbeat: every 5 min (+0–30 s jitter) each team phone and beacon sends a `Neighbors` report (who it hears among team phones and beacons, with RSSI; guests only as a count, never identified) in a separate short-lived envelope (`TeamHeartbeat`, body type 7; a beacon's `BeaconReport`). Stores drop heartbeats after 15 min and evict them first, so reports never crowd out alerts or sightings. More › Network lists every device with its neighbours (strong ≥ −65 dBm, okay ≥ −80, weak below), flags devices that hear no other team device and devices silent for over 12 min. Below the list a graph shows devices on a circle (beacons and team phones in different colours), one line per linked pair coloured by the better signal, and silent devices ringed in red.
  - Hardware beacons (cheap ESP32 on battery) are a separate later project. Planned protection against a guest claiming them for an own event: an organisation **owner key** created once on the organizer phone; a beacon is claimed once with a claim secret that is not on the outside sticker (inside the housing or on the packaging card) and then stores the owner's public key permanently; for each event the owner key certifies the event key with an expiry, and the beacon accepts zone assignments only from events certified by its owner; reset only physically (long button press, ideally with the housing open). Not implemented yet.
- **Organizer** tools ("New event", "New team code version", show entrance/team code) live in Settings, reachable by anyone (trust comes from where codes are shown, per plan) and from team mode.

### Guest
- Home: dark screen, one large glowing bulb (the logo's body), label "Hold for 2 seconds to call the awareness team". Progress ring fills while holding; release before 2 s cancels with no side effect.
- Accessible trigger: TalkBack users get a custom accessibility action "Call the awareness team" plus a confirm dialog; Switch Access / keyboard get the same action. Holding stays the primary gesture.
- States (user decision): **Sent** (waiting for received) → **Received** (waiting for acknowledge) → **Someone is coming**. *Received* is sent automatically, signed, by the first team phone that gets the alert (it starts ringing at the same moment). *Someone is coming* needs a team member to tap "I'm coming". Both later states only after a verified signed reply naming this alert. Anchors do not count as "received"; they cannot sign. Plus *Can't reach the team from here* (immediately when no Fairylight device, phone or beacon, was heard in the last N seconds; a waiting call goes out once one is in range) and the fallback hints at 2 min (no received) and +5 min (nobody coming): "Go to the bar or the meeting point".
- **Resolved** (user decision 2026-12-26): when a team member marks a guest's alert as resolved, a third signed reply (kind 3) tells the guest "Resolved by the team. Still need help? Alert again.", without naming who. It stays until the guest taps OK or alerts again, in case it was resolved by accident; it is felt as a vibration of its own and shown as a silent notification.
- Without an event nothing can be sent (user decision 2026-12-26): only a phone in an event alerts, and only that event's team can help. An alert of another event is passed on under its own event tag and shows only in the event history and the debug log, never on Alerts; it never rings.
- After sending: optional wrist number **or name**, as the event asks (never delays the alert); sent encrypted to the team public key over the reliable path. Names are at most 40 characters, wrist numbers at most 6 digits.
- Replies arrive as distinct vibration patterns, no sound, no screen wake.
- Public alerts from the team are shown as a swipeable carousel of cards, newest first (verified signature only). The carousel has one fixed height that follows the font size, so new messages never move the screen; long texts open in full on tap. The cards carry no evacuation note; that reminder is only in the team's send confirmation (user decision 2026-12-14).
- Warmer/colder meter visible to team on a selected alert, see below.
- Notification action "Switch off until the event ends" for guests leaving early.
- **I'm okay now** (user decision 2026-12-16): while a call is open its status card offers "I'm okay now" (never required, with a confirmation; "Keep call" keeps it). A call's id is the first 8 bytes of SHA-256 of a 16-byte secret only the guest's phone holds; the cancel (envelope body type 8) reveals the secret, so only that phone can take its calls back. Every call since the last "I'm okay now" is taken back, the secrets survive a restart, and sent cancels are offered again after one. Team phones show "Cancelled by the guest" and stop ringing.
- **Lock-screen call** (user decisions 2026-12-16): a Quick Settings tile "Call the team". A tap only opens a call screen over the lock screen with nothing but the firefly; a hold has to start within 3 s (otherwise the screen closes; letting go early gives 3 new seconds) and last 2 s, as on the guest home. TalkBack users get the usual confirmation and no time limit. Tiles themselves have no hold (long-press opens App Info), and hardware keys are not used: apps get no power-button events, volume keys only reach a foreground app or an accessibility service (Play restricts those to accessibility), and repeated power presses are Android's Emergency SOS. The tile is unavailable without a guest code and on team phones; it shows how an open call is going. A "Call the team" widget for the home and the lock screen (lock-screen widgets from the Android release after 16 QPR1) works the same way, since widgets see no holds: a tap opens the call screen; it shows the tile's texts and is redrawn by the app when the event or the call changes. Without an event the widget looks clearly different: "Join an event" with a scan icon, and a tap opens the code scanner (user decision 2026-12-18).

### Team
- Name and pronouns live in Settings ("Your name": any name or nickname, explicitly not necessarily the real one; pronouns she/her, he/him, they/them, any, none or own text) and are entered once; team reports show "Name (pronouns)", and the guest name field after calling is pre-filled with it (user decision 2026-12-14). Team members have no default zone: the zone is always their last known one (last report or call, or "Your zone · Change" at the top of the Alerts tab). Zones are picked from a two-column grid of large targets; a new event has at most 20 zones of at most 20 characters, so all fit on one screen (codes still read up to 32 zones of 24 characters from earlier events).
- Which actions ask first (user decision 2026-12-17): an action that cannot be taken back and changes something for other phones or for the user's own role asks in a dialog when it is rare and deliberate (send or remove a message to all guests, "I'm okay now", leave the event, switch between guest and team mode, new team code version, share the team code). The quick actions on a card that close it on every team phone, **Resolved** and **Found**, go out after a 5 s undo window instead ("Marked as resolved · Undo"), so they stay one tap. Actions that only help or can be corrected by the next one (I'm coming, Report, Call the team, own zone, free/busy) are sent at once.
- Tabs (bottom navigation bar): **Alerts**, **Team** (status, teammates, broadcast, missing persons), **More** (public alert, codes, debug). **Alerts** is one list: open guest alerts and teammate calls first, then sightings and closed calls by time, with "Your zone · Change" on top and one **Report** button at the bottom that offers **Call teammates to me** (rings every other team phone with the caller's zone, same zone rules as sightings) and **Report someone** (sighting). Cards keep their size when their state changes and slide to new places instead of jumping (user decision 2026-12-14).
- Team tab: own status first, then **Teammates**: every team member heard tonight with initial, name, pronouns, free/busy and "updated … ago". Status messages carry name and pronouns as separate fields (pronouns ≤ 16 characters) and go out again when the profile changes (user decision 2026-12-14).
- Team messages are not compatible across builds: Status (with pronouns), TeamCall and Coming changed the encrypted formats, and phones on an older build drop them. Every phone at an event runs the same build (PoC constraint).
- Alerts: zone, age ("x min ago" from carried age), wrist number marked *unverified*, actions *I'm coming* and *Resolved*. Phones ring and vibrate until someone is coming, also in silent mode (alarm audio usage + notification channel; full-screen intent where allowed — to be checked on device).
- **Always vibrate** (user decision 2026-12-26): a switch of its own beside Silent, Personal and Loud. The organizer can turn it on for every team phone (always on for Silent; team codes only, format 9), otherwise each member chooses it under Alert sound. The app then vibrates itself as an alarm, which Android lets through in silent mode and in Do Not Disturb as long as alarms are allowed (checked on the Android 17 emulator); total silence, or a Do Not Disturb without alarms, blocks sound and vibration, and the Alert sound page says so. "Mute 1 min" also stops the vibration.
- Sightings (user decision, first draft): **who** (wrist number, optional "unknown") and **where** (zone, preselected to the reporter's zone). No category / "what" yet. Every sighting records its time. When a wrist number is reported, the sighting shows how often and when that number was already reported (list of earlier times and zones); repeats are highlighted. A sighting may carry a short free-text note (≤ 80 characters, user decision 2026-12-14). Reporting and calling teammates happen on their own full-screen pages with one large action button at the bottom; single choices (zone, free/busy) use radio dots, never check marks; the required text field of a report, missing person, public alert, profile or the guest's name/number gets the cursor and keyboard when it appears; screens keep their layout when the keyboard opens, only the guest's input floats above it, and the large action button of the report and call pages rises with it (user decisions 2026-12-14).
- Broadcast: one-tap text to all team phones.
- Status: free/busy, "last heard x min ago", newest wins by per-phone counter.
- Missing person: free-text description (name, number or what they look like, ≤ 40 characters) + optional short note, open until marked found.
- Team phones (plan 4a, decisions 2026-12-14): team messages are AEAD-encrypted with the team key, bound to event and team code version; a sighting carries its own random id inside the encryption so copies are recognised. Every team message carries its creation time inside the encryption (user decision 2026-12-14: timestamps must not be manipulable), so relaying phones cannot change it; receivers drop times outside the event window ±1 h or more than 10 min ahead of their own clock. The carried envelope age is only used for unauthenticated guest alerts. The first team phone confirms "Received" after a random pause of up to 1.5 s. Ringing is an insistent high-importance notification with alarm sound; no full-screen intent (Android 14+ reserves it for calling and alarm apps) and no Do Not Disturb bypass. Because the signing key survives a new team code version (by design), a lost team phone could still sign "I'm coming" for alerts it hears. Every message sent, received or passed on is kept across restarts (user decision 2026-12-27; encrypted, deleted with the event), so alerts, reports, missing persons, messages to guests and the event history come back also with no phone nearby. An alert from before the restart that nobody is coming to rings again, but only after 15 seconds, so phones nearby can first tell that it was dealt with; new alerts ring at once.
- Public alert: compose → confirm dialog → signed broadcast to all guest phones; footnote that it never replaces the evacuation procedure. The compose step warns not to write anything that could scare people. The organizer switches public alerts on or off when creating the event (off by default; event code flag bit 1); when off, team phones offer none and guest phones ignore any (user decision 2026-12-14).
- Public alerts on guest phones are listed on every team phone (More) with **Remove**: a withdrawal signed with the event signing key ("FLW1" | eventId | alertId, envelope body type 6) takes the alert off every phone, also when it arrives before the alert (user decision 2026-12-14).
- "Someone is still on the old code" banner after a team-code version bump.
- **Guest mode** (user decision 2026-12-16): Settings › "Switch to guest mode" turns a team phone into a guest phone for a while; the team code stays (stored behind a "guest-mode:" mark) and "Back to team mode" needs no scan. Teammates stop listing the member (status byte 3; older builds drop it) and get a note. Nothing of the event is wiped; leaving the event still wipes everything, including the kept team code.
- **Escalation** (user decision 2026-12-16): a call nobody comes to within 2 minutes rings every team phone again at full volume, also in silent mode, unless the organizer chose silent alarms. Busy members are rung only for escalations. A call that arrives already old (its age is not signed) rings normally for 30 s first. The latest thing that happened rings (a new call or an escalation), so a new call never hides behind an older one; the card says "Nobody coming for N min."
- **Battery** (user decision 2026-12-16): team phones and beacons add their battery (percent, charging) to the network heartbeat; Settings › "Share battery level" (on by default) turns it off. People rows, the network list and the graph show it; under 20 % and not charging it is red and read as "Battery low". Guests never report theirs.

### Organizer
- New event: name (default: today's date), date, expiry (default end + a few hours, per plan), zone short names, and how guests identify: **name** (default, shown first), **wristband number**, or both in one field (user decisions 2026-12-14; the same choice applies to "who" in sightings). The form keeps its content while the app runs, the zone input sits above the list and Create stays fixed at the bottom. Organizer switch "Reporters choose the zone" (default on); off means a report always uses the reporter's last known zone. Both are carried in the event codes (format version 3: identity byte and a flags byte; version 1 codes mean wristband number, versions 1–2 mean reporters choose). All phones at an event need the same app version: older builds cannot read newer codes and drop team messages with names longer than 20 characters. Generates team key (AEAD), signing key pair, wrist-number encryption key pair, event ID, version.
- Shows team code (on screen, screenshots blocked) and entrance code (printable/shareable as image). The team code can be shared or printed as an image only after a full warning of the consequences (anyone with it acts as the team; it cannot be taken back) and sliding a handle all the way to the end; letting go earlier springs it back (screen readers activate it directly; user decision 2026-12-15). Holding the handle still for 2 s moves it to the end as well, for everyone who cannot drag (WCAG 2.5.7); a tap does nothing; the shared message never contains the code text (user decision 2026-12-14). The team home has no share button; sharing lives on the codes screen. Entrance code contains download link, event ID, name, expiry, zones, the event's choices guests need, public verify key and public encryption key; neither the creation time nor the team code version (format 8, user decision 2026-12-26).
- New team code version: new AEAD key, same signing key; the guest code stays exactly the same. Creating one needs a warning that team phones not scanning it lose all team messages (they still see guest calls) and that it cannot be undone, then a full slide (user decision 2026-12-15).
- Clock check on scan: a team code warns when the phone's clock is outside the code's validity window; a guest code has no start of it, so only an expired one is refused.
- **Network report interval** (user decision 2026-12-16): a slider from 1 to 10 minutes (default 5) with the hint that shorter uses more battery. Team codes with another interval are format 4 (one byte after the flags); default codes stay format 3, so older builds keep reading them; guest codes never carry it. A device counts as silent after three missed intervals.

### Setup guide and health checks
Exactly the plan's five screens, one sentence + one button each; Android-version-aware (location on 8–11; BLUETOOTH_SCAN/ADVERTISE/CONNECT on 12+; POST_NOTIFICATIONS on 13+). Battery: direct `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` dialog, fallback to app settings page (Play policy to be checked before release, not blocking the PoC). Vendor step for Samsung/Xiaomi/… with illustrated instructions (drawn simply, linking dontkillmyapp.com) and re-shown when the app detects a gap in its own heartbeat log. Re-check on every start and periodically while running; any gap → notification + red banner with "Fix".

### Practice mode = tutorial
- Runs entirely in-process: a `SimulatedTransport` with fake peers replaces the BLE transport. Nothing is transmitted; the BLE service keeps running for real traffic but practice messages never enter the real store (separate in-memory store).
- The title reads "Tour" with "Nothing is sent" under it, always in view; TalkBack prefixes status changes with "Tour:".
- Guided steps with coach marks: guest — hold the bulb, watch the three states arrive from a simulated team phone, add wrist number; team — receive a simulated alert, tap "I'm coming", log a sighting, see the meter move. Each step can be skipped; both tours can be started from Settings ("Guest tour", "Team tour"). The step guide sits at the top under the title, always as tall as its longest step so nothing moves between steps.
- Doubles as the pitch fallback on a single phone.

### Debug screen
Per plan: seven taps on version number, on every phone (user decision 2026-12-16; earlier only after the team code was scanned). Peers + RSSI, last messages (type, time, origin, hops), queue + last sync, device/Android/app version, battery, permissions, advertise capability, log export (technical log only, survives wipe).

### Beacons and zones (plan 5, decisions 2026-12-14; "anchor" in the code)
A beacon has a dim status screen that stays on only while charging; beacons neither ring nor confirm "Received" nor send status. The zone travels in the presence advert (unauthenticated hint). Guest alerts carry the zone of the strongest anchor heard in the last 30 s; otherwise the first anchor (its zone) or team phone (its last zone) that heard the alert directly adds an authenticated AlertZone after a random pause of up to 1 s; the earliest added zone wins on every phone, and an alert's own zone is never replaced.

### Finding the person
Warmer/colder meter: RSSI of the alert's sender (followed by its per-event random ID), averaged over a few seconds, shown as trend (warmer/colder/steady) with text, haptic tick and icon — never color alone. Guest phone advertises at a faster interval while its alert is open. Falls back to zone when not heard directly.

### Data lifetime
Everything event-scoped is wiped at expiry; an open alert or missing person delays this by at most one hour, during which the background mesh keeps running. Then the phone leaves the event automatically and tells the user (user decision 2026-12-14). Technical log kept (rotating file). Background activity stops when the event is left.

## Technical design

### Modules
- `:core` – pure Kotlin/JVM, no Android: message model, compact binary codec (sizes driven by 31-byte advertisement), dedup by message ID + event ID, store-and-forward policy (urgent first), per-origin rate limit, hop/age accounting, per-phone counters, alert state machine (guest + team), sync summary (digest) and diff, fallback timers, meter smoothing. Crypto is passed in as small function-typed interfaces so `:core` stays platform-free; one fake implementation for tests. Fully unit-tested, including a multi-node in-memory mesh test ("message reaches a node never in range of the sender").
- `:app` – Android: Compose UI, ViewModels, BLE transport, foreground service, Tink crypto, Room, DataStore, CameraX + ML Kit, notifications.
- Builder may split `:app` further if it helps build times; not required.

### Stack (latest stable versions at build time, verified against official docs)
- Kotlin 2.5.x, AGP 9.5.x, Gradle wrapper latest stable, version catalog (`libs.versions.toml`). Research on 2026-12-13 indicated these; builder confirms before pinning.
- compileSdk/targetSdk: latest stable API (≥ 36, Play requirement); minSdk 26 (plan: Android 8.0).
- Jetpack Compose (BOM), Material 3, Navigation (current recommended Compose navigation library), Lifecycle/ViewModel, Room, DataStore, CameraX, ML Kit `barcode-scanning` (bundled model, fully offline), Tink (`tink-android`), ZXing core or equivalent only for *generating* QR codes.
- Manual dependency injection via one `AppContainer` (no Hilt — no second use case yet; trade-off named).
- Coroutines/Flow throughout; no RxJava.

### Bluetooth
- App service UUID (128-bit). Advertising payload: fast-path alert (type, alert ID, zone, hops) or sync summary, plus per-event random ID; no device name. Scanning with a service-UUID filter (keeps working screen-off), scan restart about every 25 min, ≤ 5 starts / 30 s.
- Reliable path: GATT server + client, short connections, retry with backoff, urgent first; signed and encrypted messages only travel here.
- Foreground service type `connectedDevice`, started while the app is in foreground; persistent notification with stop action.
- Phones that cannot advertise still scan and relay.

### Crypto (Tink)
- Signing: Ed25519 (replies, public alerts). Team payloads: AEAD (team key). Wrist numbers: HPKE to the team public key. Keys only change by scanning; guest phones take the public keys only from the entrance code.
- Codes: compact binary, base64url in the QR, versioned.
- Exact Tink key-template choices and min API compatibility: builder verifies.

### Accessibility and usability (must)
- All interactive elements ≥ 48 dp, content descriptions, semantic headings, merged semantics for list items, live regions for state changes, custom accessibility actions for hold-to-alert and list item actions.
- Font scaling up to 200 % without clipping; no text in images.
- Contrast ≥ WCAG AA on the dark theme; status never by color alone (icon + text).
- Respects "remove animations"; haptics have text equivalents.
- Edge-to-edge with correct insets; predictive back; rotation and process-death survive (SavedStateHandle).
- Every screen turns with the phone; nothing is locked to portrait (user decision 2026-12-17, WCAG 1.3.4 Orientation). Held sideways with little height, the team tabs move from the bottom bar to a rail at the side, and the lock-screen call shows the call's progress beside the firefly.
- Plain language, one action per screen in the setup guide.
- Languages: English (default) and German. *Builder/assistant call — plan lists languages as open; easy to change.*

### Visual design
- Dark-only Material 3 theme with brand colors from the logo (firefly yellow primary, deep night background, cream on-surface, rainbow only as accent in the logo/brand moments). No dynamic color (brand + guaranteed contrast).
- Logo reworked as a clean, hand-built vector (SVG master in `branding/`), exported PNG and Android VectorDrawable from the same source. Adaptive icon (foreground in safe zone, night-blue background, cream strokes so the outline survives on dark), monochrome layer for themed icons. Bulb on guest home derived from the logo body.

### Toolchain
- Gradle wrapper committed; JDK 21 via Gradle toolchains + foojay resolver (auto-download).
- Android SDK: Gradle cannot fetch the base SDK. A small `scripts/bootstrap-sdk.sh` downloads Google's command-line tools into gitignored `.android-sdk/`, accepts licenses, and `local.properties` points there; AGP then auto-downloads platforms/build-tools. Nothing outside the project directory. (Nix only if the download path fails.)
- `./gradlew check` is the project check: unit tests (`:core` JVM, `:app` local tests with Robolectric for ViewModels/UI where practical), Android Lint, and a basic Compose UI test pass that runs on JVM. Instrumented BLE tests are manual on two real phones with a written checklist (`docs/manual-test.md`).

### Commits
Small and focused per CLAUDE.md; each commit builds and passes `check`.

## Decisions made during builder check (assistant calls, open to correction)
- **Service lifetime:** the foreground service runs only while the phone belongs to an event: it starts once setup is done and an event is joined, and stops at once when the phone leaves the event or the event expires (an open alert keeps it up to an hour past expiry). Without an event nothing runs in the background (user decision 2026-12-14: the notification must disappear after leaving). Without a code the home screen asks the guest to join an event (scan the entrance code) instead of showing the light; practice stays available. Alerts without an event ID relayed from other phones are still shown to the team with a "no event code" label and deduplicated by alert ID alone.
- **Practice scope:** guided tutorial first, then a free sandbox. It covers guest, team and organizer flows with a fake event, needs no team code or screen lock, and never touches real keys or the real store.
- **Re-issuing the team code:** any team phone can create a new team-code version, because the team code already carries the signing key and the event's key material. Highest version wins; a tie is broken deterministically by key hash, and the UI warns "two different codes with the same version". Creating a new event puts that phone into team mode.
- **Entrance QR format:** a single URL `https://<configurable-host>/e#<base64url payload>`. The phone camera opens the download page; the in-app scanner reads the fragment. Placeholder host for the PoC, no App Links.

## Left to the builder
- Exact binary layouts, UUIDs, timing constants (advertise intervals, peer-timeout for "no phone nearby"), retry policy.
- Room schema, navigation library choice within current Google recommendation, package structure.
- Illustration content for vendor battery steps.
- Exact coach-mark mechanics in the tutorial.

## Schedule and testing
No near deadline; thorough testing on many devices is planned before the pitch (user). So the build follows the design's full scope; `docs/manual-test.md` lists the on-device checks per device.

## Known risks / to be checked on device
- Ringing in silent mode and full-screen intent permission on Android 14+.
- Background BLE on aggressive vendors (Samsung, Xiaomi).
- Whether anchor-based zones require location permission on 12+ (`neverForLocation` flag vs. RSSI-based zone).
- Play policy for the direct battery-exemption dialog.
- Whether a Quick Settings tile's tap reaches the app while the phone is locked: the official docs do not say (they leave safe actions to run over the lock screen); to be checked on several phones.
- Whether coroutine timers run while the phone deep-sleeps with the mesh service running; escalation re-checks every 10 s at most, so the worst case is a 10 s delay.
- Mixed builds: Bluetooth sync needs phones of the same build generation (user decision 2026-12-17: nothing is live yet). The sync request is a Bloom filter (format byte 2) that v0.1.0 and v0.2.0 cannot read, and their plain id lists are refused in turn, so a guest on an old build gets no replies through new phones. Older builds also drop the new status byte, cancels and battery heartbeats, and cannot read team codes with a non-default interval.
