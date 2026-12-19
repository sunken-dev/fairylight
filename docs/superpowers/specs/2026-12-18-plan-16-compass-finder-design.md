# Plan 16: compass finder — design

Date: 2026-12-18. Decided by the user in chat (2026-12-18): "a more accurate compass style finder if possible by using the same technology used for bluetooth beacons like the pixel beacon or the apple airtag; the warm cold can still be a fallback". Approach approved as proposed: compass sweep for every phone, UWB where both phones have it. Plan 17 (Wi-Fi Aware as a second transport) follows.

## Intent

A team member who opens **Find** for a guest's call should walk towards the guest, not wander by warmer/colder. Today the Find screen (`FindScreen`, `FindViewModel`, core `Meter`) shows only the trend of the calling phone's Bluetooth signal (RSSI): warmer, colder, steady or lost, plus the zone. Success: in a crowded room the finder gets a direction within a few seconds and an idea of how far, and the screen never pretends to know more than it does.

## What research found (2026-12-18, sources in the chat)

- A true arrow like AirTag's needs **UWB in both phones** (Pixel 6–11 Pro models, Samsung Plus/Ultra and folds; not base or A models). `androidx.core.uwb` 1.0.0 is stable; Android 16 adds `android.ranging`. Hardware angle of arrival (direction) exists only on some phones (`RangingCapabilities.isAzimuthalAngleSupported`); others give distance only. Ranging parameters must be exchanged out of band (we have the Bluetooth GATT link). The app starting a session must be in the foreground or a foreground service (both are true: the Find screen is open on the team phone; the guest phone runs the mesh foreground service).
- **Bluetooth Channel Sounding** (Pixel 9/10, Galaxy S26+/Ultra; Android 16 `android.ranging` `BLE_CS`) gives distance only, likely needs a bonded link; **not used** in this plan.
- Most guests' phones have neither, so **Bluetooth signal + the phone's compass** serves most finds: the finder turns slowly once, their body shadows the signal from behind, the heading with the strongest signal is the estimate. Expected accuracy is coarse (ASSUMPTION, unverified: about ±45°, worse in crowds).
- iPhone UWB with Android needs Apple's accessory protocol and is fragile: out of scope (there is no iOS app).

## Goals

1. **Compass sweep (every phone):** a "Find the direction" step: the finder holds the phone in front of them and turns slowly once; the app records signal against compass heading and then shows an arrow towards the strongest direction, turning with the phone (the arrow keeps pointing that way as the finder turns). It says how sure it is (clear / rough / no clear direction) and offers to sweep again; it suggests a new sweep after walking a while.
2. **Distance in words:** near / medium / far from the smoothed signal, never metres (a deliberate change from the PoC rule "a trend, never a distance": words, not numbers, keep it honest).
3. **Warm/cold stays** as before (ring, trend words, haptic ticks, zone fallback); it is what shows while no direction is known and when the signal is lost.
4. **UWB when both phones have it:** the team phone asks the calling guest's phone over the existing GATT link to start a UWB session for this call; the guest phone answers with its UWB parameters; then distance in metres (UWB is accurate) and, if the **team phone itself** measures angle of arrival, a live arrow from UWB that replaces the sweep. An angle measured only by the guest's phone is not used: it is in that phone's own frame (likely in a pocket), so it cannot point the finder anywhere. Without the team phone's own angle: the UWB distance plus the sweep arrow. The camera-based "software angle" (`core-uwb` 1.1.0-alpha sensor fusion with ARCore) is out: pre-release, needs the camera and ARCore.
5. **One UWB finder per guest:** a guest phone ranges with one team phone at a time (UWB allows one controller per controlee). The first finder keeps UWB; others get the compass sweep and see "Another team member is finding precisely". When the first leaves Find (or its session ends), the next finder takes over UWB automatically. Decided by the user 2026-12-18.
6. **The guest knows, quietly:** while a team phone ranges with a guest's phone by UWB, the guest's call screen shows a quiet, dark line "Someone from the team is finding you" (EN/DE) — no sound, no vibration, nothing bright. Decided by the user 2026-12-18.
7. **Accessible:** the arrow is also said in words ("ahead", "a little to the left", "behind you"), announced on change without flooding; a haptic tick when the phone points the right way; reduced motion keeps the arrow but drops animation.

## Non-goals

- iPhones (no iOS app), Channel Sounding, Wi-Fi RTT.
- Finding teammates (team calls) or anchors: only guests' calls, as today.
- Maps, floor plans, absolute positions.

## Anti-goals

- An arrow that looks precise when it is a guess: sweep results always show their confidence, and a weak sweep shows no arrow.
- Draining the guest's battery: UWB runs only while a team phone has Find open for that guest's open call, and stops when the call ends or the finder leaves.
- Letting anyone make a guest's phone range: only the team of the event may start a session, only for that guest's own open call.

## Constraints

- minSdk 26: UWB code paths are version- and feature-checked (`PackageManager.FEATURE_UWB`, Android 12+ for `androidx.core.uwb`); everything else works on every supported phone.
- Permissions: `UWB_RANGING` (Nearby devices group) is requested where UWB exists, as part of the existing setup; a phone without it simply skips UWB. Sensors (rotation vector, or accelerometer + magnetometer) need no permission.
- Compass: magnetic heading is enough (relative directions); when the compass reports low accuracy the screen asks to wave the phone in a figure eight, as Maps does.
- Battery: the fast scan that already runs while Find is open stays; sensors run only while the Find screen is visible.
- Privacy: no direction or distance is stored or sent; the UWB session request is a team message to the guest phone authenticated like the existing replies to guests (signed with the event key), naming the call.

## Approaches considered

1. **Sweep for everyone + UWB upgrade (chosen):** works on every phone, honest about accuracy, uses UWB's real arrow where both phones have it.
2. UWB only, warm/cold otherwise: precise where it works, but most guests' phones lack UWB, so most finds would not improve.
3. Continuous direction from RSSI while walking (no explicit sweep): needs no user action, but RSSI is too noisy to infer direction from free walking; it would wobble and mislead.

## Decided parts of the how

- **Core (pure Kotlin, tested):** a `DirectionSweep` that takes (heading, RSSI, time) samples and gives a bearing with a confidence (sectors of the circle, the strongest by a margin over the weakest; too few samples or too small a margin = no direction); a distance-words mapping from smoothed RSSI with hysteresis; the existing `Meter` unchanged.
- **App:** a heading source from the rotation-vector sensor (with accuracy); the Find view model combines heading, RSSI samples (`BleRadio.samples`) and, when present, UWB results into one Find state; the Find screen shows ring, trend, distance words, arrow and the sweep step.
- **UWB:** `androidx.core.uwb`; the team phone is the controller, the guest phone the controlee; parameters go over GATT (new sync request types) with the signed request; one session per Find screen.

## Left to the builder

- Sector size, margins, sample counts, re-sweep timing, distance-word thresholds (tune with tests and on the phones; start from: 12 sectors, a clear direction needs at least 6 dB between strongest and weakest sector and samples in at least 9 sectors).
- Exact wording and layout of the sweep step and arrow, in the app's existing style (EN/DE, "du").
- How the GATT request is framed, within the existing sync protocol's conventions.
