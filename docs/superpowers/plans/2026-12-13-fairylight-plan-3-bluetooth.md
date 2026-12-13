# Fairylight PoC – Plan 3: Bluetooth mesh, background service, meter and debug screen

> **For agentic workers:** REQUIRED SUB-SKILL: Use subagent-driven-development (recommended) or executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Phones running Fairylight find each other over Bluetooth LE with the screen off, pass guest alerts instantly in advertisements and every other message through short GATT syncs, keep doing so from a foreground service, and give the team a warmer/colder meter and a debug screen. The guest flow from Plans 1–2 then works between real phones.

**Architecture:** `:core` gets everything testable: the binary envelope codec, the two advertisement payloads, framing for GATT transfers, the sync protocol (pull-based: the connecting phone sends what it has, the other replies with what it lacks, urgent and newest first), the scheduling rules (whom to sync with, when to restart scans) and the RSSI trend. `:app` gets a thin `BleRadio` implementing `Radio` on top of `BluetoothLeAdvertiser` (advertising sets), `BluetoothLeScanner` and a GATT server/client, a foreground service of type `connectedDevice` that owns the radio, background haptics, persisted guest alerts, a technical log and the debug screen.

**Tech Stack:** Plans 1–2 stack; Android Bluetooth LE APIs (API 26+: `startAdvertisingSet`), no new libraries.

**Spec:** `docs/superpowers/specs/2026-12-13-fairylight-poc-design.md` (Bluetooth, Finding the person, Debug screen, Data lifetime, Setup guide health checks) and "Technical choices" in `Fairylight Android build plan.md`.

## Global Constraints

- All Plan 1–2 constraints hold.
- Verified 2026-12-13 (developer.android.com): foreground service type `connectedDevice` needs manifest permission `FOREGROUND_SERVICE_CONNECTED_DEVICE` and at runtime one of `BLUETOOTH_CONNECT`/`BLUETOOTH_ADVERTISE`/`BLUETOOTH_SCAN` granted (on API ≤ 30 the legacy `BLUETOOTH` declaration suffices – ASSUMPTION to verify on an Android 8–11 device). BLE scanning has no extra limitation while the process is alive. Android 16/17 add no BLE restriction relevant here; Android 17 restricts background audio (Plan 4 concern).
- UUIDs (fixed, random, never reused elsewhere): service `000af91a-92d2-4a14-ad5f-2d17890c6904`; sync request characteristic (write) `eae0d399-335c-4aa6-9ec9-abd5ebc74b50`; sync data characteristic (notify) `6c5cd186-a888-4a05-a5d0-fab87cb42b32`; client config descriptor `00002902-0000-1000-8000-00805f9b34fb`.
- Advertisements are legacy (31 bytes): advertisement = flags + 128-bit service UUID (filterable with the screen off); scan response = service data for the same UUID with a **13-byte** payload. No device name, no TX power.
- Two advertising sets when the controller supports them (`isMultipleAdvertisementSupported`): *presence* always, *alert* while this phone holds an unexpired guest alert in fast-path relay (5 min after first heard). Otherwise one set alternating every 2 s.
- Timing (assistant calls, constants in one place `fairylight.core.ble.MeshTiming`): presence interval MEDIUM normally, LOW_LATENCY while this phone's own alert is open; peer forgotten after 30 s unheard; scan restarted every 25 min and never more than 4 starts in 30 s; sync with a given peer at most every 20 s unless its digest changed; GATT connect timeout 8 s, whole sync timeout 15 s; one outgoing sync at a time; requested MTU 247.
- Per-event random peer id (4 bytes) in every advertisement; never the Bluetooth address.
- Signed/encrypted messages travel only through sync; guest alerts travel in both paths.
- Foreground service started only while the app is in the foreground (Android 12+ restriction); notification text "Fairylight is passing on calls nearby" with a "Switch off until the event ends" action for guests.
- Service lifetime (spec decision): with an event, until expiry; without one, while the app is used and for 12 h after the last open or alert.
- Technical log: rotating plain-text file (≤ 2 × 256 KB) in `noBackupFilesDir`, technical data only (no wrist numbers, no names), survives the event wipe.

## Review Focus

1. **Hostile Bluetooth input** (malformed advertisements, envelopes, frames, oversized syncs): never crash, never stall the radio; bounded memory. Tests in Tasks 1–3.
2. **A peer that connects and never finishes** (or disconnects mid-transfer): our side times out and keeps advertising/scanning. Test in Task 3 (protocol timeouts) and manual.
3. **Bluetooth switched off/on or permission revoked while running:** service survives, banner shows, radio restarts. Manual + Task 6 logic test.
4. **Process death with an open guest alert:** alert, phase and timers come back; the expiry wipe still waits for it. Test in Task 7.
5. **Replies arriving with the app in the background:** guest feels the vibration once per transition. Test in Task 8.

---

### Task 1: Core – envelope codec

**Files:** Create `core/src/main/kotlin/fairylight/core/wire/EnvelopeCodec.kt`; Test `core/src/test/kotlin/fairylight/core/wire/EnvelopeCodecTest.kt`

**Interfaces – Produces:** `object EnvelopeCodec { fun encode(env: Envelope): ByteArray; fun decode(bytes: ByteArray): Envelope? }`. Layout: version(1)=1 | id(8) | flags(1: bit0 hasEvent) | eventId(4, if flag) | origin(4) | hops(1) | ageSeconds(u32) | bodyType(1) | body. Bodies: GuestAlert = zone(1, 0xFF = none); AlertReply = alertId(8) | kind wire(1) | sigLen(1) | sig; WristNumber = alertId(8) | len(u16) | ciphertext. Max encoded size 1 024 bytes; age rounds down to seconds and saturates.
- [ ] Failing tests: round trip each body; null for unknown version / type / truncation at every length / trailing bytes / oversize lengths; seeded fuzz (20 000) never throws.
- [ ] Implement → PASS. Commit "Add binary envelope codec".

### Task 2: Core – advertisement payloads and framing

**Files:** Create `core/src/main/kotlin/fairylight/core/ble/Adverts.kt`, `Framing.kt`, `MeshTiming.kt`; Tests `AdvertsTest.kt`, `FramingTest.kt`

**Interfaces – Produces:**
- `data class PresenceAdvert(val peer: PeerId, val eventTag: Short, val digest: Int, val ownAlertOpen: Boolean)` and `data class AlertAdvert(val alertId: MessageId, val zone: ZoneId?, val hops: Int, val eventTag: Short)`; `object Adverts { fun encode(PresenceAdvert): ByteArray; fun encode(AlertAdvert): ByteArray; fun decode(ByteArray): Any? }` – exactly 13 bytes: kind(1) then fields (presence: peer 4, eventTag 2, digest 4, flags 1, reserved 1; alert: alertId 8, zone 1, hops 1, eventTag 2). `fun eventTag(eventId: EventId?): Short` (0 = no event).
- `fun digestOf(ids: Collection<MessageId>): Int` – first 4 bytes of SHA-256 over sorted ids.
- `object Framing { fun split(payload: ByteArray, chunk: Int): List<ByteArray>; class Reassembler(maxBytes: Int) { fun add(frame: ByteArray): ByteArray? } }` – frame = seq(u16) | last(1) | data; Reassembler rejects gaps, duplicates and totals over `maxBytes` (returns null and resets).
- `object MeshTiming` constants from Global Constraints.
- [ ] Failing tests: advert round trips; foreign 13-byte payloads → null; digest order-independent and changes with any id; framing round trip for sizes 0..5 000 and chunk sizes 20/244; gap, duplicate, oversize → rejected; fuzz.
- [ ] Implement → PASS. Commit "Add advertisement payloads and GATT framing".

### Task 3: Core – sync protocol and scheduling

**Files:** Create `core/src/main/kotlin/fairylight/core/ble/SyncProtocol.kt`, `SyncScheduler.kt`, `ScanThrottle.kt`, `PeerTable.kt`; Modify `MeshNode.kt` (expose `fun syncRequest(): ByteArray`, `fun answerSync(request: ByteArray, maxBytes: Int): ByteArray`, `suspend fun applySync(response: ByteArray, from: PeerId)`, `val digest: StateFlow<Int>`); Tests for each.

**Interfaces – Produces:**
- Request = count(u16) | ids (8 each), at most 512 most recent ids. Response = count(u16) | (len u16 | envelope)*, urgent first then newest, cut at `maxBytes` (default 16 KB). Malformed input → empty response / nothing applied.
- `class SyncScheduler(clock: MonotonicClock)` – `fun shouldSync(peer: PeerId, theirDigest: Int, ourDigest: Int): Boolean` (digests differ and (peer not synced within cooldown or digest changed since last sync)); `fun started(peer)`, `fun finished(peer, ok: Boolean)` (failures back off 5 s → 60 s).
- `class ScanThrottle(clock)` – `fun mayStart(): Boolean` (≤ 4 starts in 30 s), `fun dueForRestart(startedAt): Boolean` (25 min).
- `class PeerTable(clock)` – `fun heard(peer, rssi, advert)`, `val peers: StateFlow<Set<PeerId>>` (expire after 30 s; call `tick()`), `fun rssi(peer): Int?` (EMA, α = 0.3).
- [ ] Failing tests: two `MeshNode`s on `InMemoryAir` but unlinked sync via request/answer/apply and end with equal digests (message reaches a phone that never heard the advertisement); urgent-first and byte cut; hostile request/response bytes; scheduler cooldown/backoff; throttle; peer expiry; RSSI smoothing.
- [ ] Implement → PASS. Commit "Add pull sync protocol and radio scheduling".

### Task 4: Core – warmer/colder trend

**Files:** Create `core/src/main/kotlin/fairylight/core/ble/Meter.kt`; Test `MeterTest.kt`
**Produces:** `enum class Trend { WARMER, COLDER, STEADY, LOST }`; `class Meter(clock) { fun sample(rssi: Int); fun trend(): Trend }` – compares the mean of the last 3 s with the 3 s before; ±3 dB hysteresis; LOST after 5 s without samples.
- [ ] Failing tests for each trend, hysteresis and LOST → implement → PASS. Commit "Add warmer/colder meter".

### Task 5: App – BLE radio

**Files:** Create `app/src/main/kotlin/fairylight/sunken/dev/ble/BleRadio.kt` (implements `Radio`), `BleAdvertiser.kt`, `BleScanner.kt`, `GattSyncServer.kt`, `GattSyncClient.kt`, `BleIds.kt`; Modify `AppContainer.kt` (real node uses `BleRadio` when permissions are granted, keeps `InMemoryAir` radio otherwise); Test `app/src/test/.../ble/BleRadioLogicTest.kt` (pure parts: advert → `Received` mapping, alert relay window).

**Interfaces:**
- Consumes: Tasks 1–3, `MeshStore`/`MeshNode` sync API, `EventRepository.mode` (event tag, per-event random peer id regenerated on event change).
- Produces: `class BleRadio(context, node provider, clock, scope, log: TechLog) : Radio` with `fun start()`, `fun stop()`, `val capabilities: StateFlow<RadioCapabilities>` (canAdvertise, multipleSets, lastError), `val transmitFailures`, `val peerRssi: StateFlow<Map<PeerId, Int>>`. `broadcast(envelope)`: guest alerts enter the alert advertising set for 5 min (others only via sync).
- Behaviour: every SecurityException / failure callback is logged and counted, never thrown; Bluetooth off → radio idles and resumes on `ACTION_STATE_CHANGED`; phones that cannot advertise still scan and sync as clients.
- [ ] Failing logic tests → implement → `./gradlew check` → commit "Talk to nearby phones over Bluetooth LE".

### Task 6: App – foreground service and health

**Files:** Create `app/src/main/kotlin/fairylight/sunken/dev/service/MeshService.kt`, `ServiceLifetime.kt` (pure), `TechLog.kt`, `HeartbeatGap.kt` (pure); Modify manifest (`FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_CONNECTED_DEVICE`, service `android:foregroundServiceType="connectedDevice"` not exported), `MainActivity.kt` (start service when setup READY and lifetime allows), `SetupChecker.kt` (vendor step needed again when a heartbeat gap was detected), strings.
**Produces:** `fun shouldRun(nowWall, event: EventInfo?, lastUseWall: Long, switchedOffUntil: Long?): Boolean`; `fun gapDetected(heartbeats: List<Long>, maxGapMillis = 15 min, serviceExpected: Boolean): Boolean`; `class TechLog(dir) { fun log(tag, message); fun export(): File }`.
- [ ] Failing tests (lifetime rules incl. 12 h without event, expiry, switched off; gap detection; log rotation and size cap) → implement → manual start/stop on device → commit "Run the mesh in a foreground service".

### Task 7: App – persist the open guest alert

**Files:** Create `app/src/main/kotlin/fairylight/sunken/dev/guest/OpenAlertStore.kt` (DataStore: alertId, phase, sent/received elapsed-realtime + boot count); Modify `AppContainer.kt` (restore tracker before the first wipe check; save on every tracker change), `GuestHomeViewModel.kt` (no own restore any more)
- [ ] Failing tests: restore after new container; reboot (boot count changed) restores phase and shows fallback; wipe waits for the restored open alert (Review Focus 4) → implement → commit "Keep the open guest alert across restarts".

### Task 8: App – haptics and notifications from the background

**Files:** Create `app/src/main/kotlin/fairylight/sunken/dev/guest/ReplyFeedback.kt` (observes the real tracker at app scope: vibration once per transition, plus a silent notification "The team received your call" / "Someone is coming" with no sound); Modify `GuestHomeViewModel.kt` (vibrates only in practice), strings.
- [ ] Failing tests: one vibration per transition even with UI closed; no vibration on restore; practice keeps vibrating via VM → implement → commit "Give reply feedback when the app is in the background".

### Task 9: App – debug screen and meter

**Files:** Create `app/src/main/kotlin/fairylight/sunken/dev/ui/debug/DebugScreen.kt`, `DebugViewModel.kt`, `MeterCard.kt`; Modify `SettingsScreen.kt` (seven taps on "About" open Debug when in team mode or a debug build; a polite toast-free message "Debug screen opened"), nav.
**Shows:** peers with RSSI and age; last 50 messages (type, age, origin, hops); store size, digest, last sync per peer; device model, Android/app version, battery level, permissions, can advertise / multiple sets; transmit failures; selected peer → `MeterCard` (trend icon + text + haptic tick on change, text for TalkBack); "Export technical log" (share).
- [ ] Failing tests: tap counter (7 taps, reset after 3 s idle, team/debug only); VM maps node/radio state; meter card text per trend → implement → commit "Add debug screen with warmer/colder meter".

### Task 10: Accessibility checks, German strings, manual radio tests

- Extend `AccessibilityChecksTest` (debug screen, meter card, notification text present). All strings in `values-de`.
- Extend `docs/manual-test.md` with a "Radio" section mirroring the build plan's step 1: two phones pass an alert with screens off (advertisement path and sync path separately), 10 h pocket test with battery use noted, discovery time noted, three phones in a line (message reaches the far phone), Bluetooth off/on, permission revoked, airplane mode, meter leads to the other phone, Samsung/Xiaomi battery managers.
- [ ] `./gradlew check` green. Commits "Add accessibility checks for the debug screen" and "Add radio checks to the device checklist".
