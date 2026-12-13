# Fairylight PoC – Plan 2: Event codes, keys and modes

> **For agentic workers:** REQUIRED SUB-SKILL: Use subagent-driven-development (recommended) or executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Organizers create an event on a phone, show the entrance code and the team code as QR codes, and any phone scans them offline. The entrance code makes guest replies verifiable and wrist numbers sealed for the team; the team code unlocks team mode (screen lock required). Everything event-scoped is wiped after expiry.

**Architecture:** `:core` gains the event model, the binary code format (keys are opaque bytes there), the canonical reply-signing bytes, clock/expiry rules, and a tracker whose verifier can be swapped when a code is scanned. `:app` implements crypto with Tink (Ed25519 signatures, HPKE wrist-number sealing, ChaCha20-Poly1305 team key), keeps codes encrypted at rest with an Android-Keystore-backed AEAD, and adds scanner (CameraX + ML Kit bundled), QR rendering (ZXing core), organizer screens and a team-mode placeholder home (team features are Plan 4).

**Tech Stack:** Plan 1 stack plus Tink `tink-android` 1.24.0, CameraX 1.7.0 (`camera-camera2`, `camera-lifecycle`, `camera-view`, `camera-mlkit-vision`), ML Kit `barcode-scanning` 17.3.0 (bundled model, offline), ZXing `core` 3.5.4 (QR generation only).

**Spec:** `docs/superpowers/specs/2026-12-13-fairylight-poc-design.md` (sections Organizer, Event setup and security in the build plan, Data lifetime, Decisions made during builder check).

## Global Constraints

- All Plan 1 constraints hold (package, SDK levels, `./gradlew check` green per commit, dark theme, a11y rules, en + de strings, no AI attribution, small focused commits).
- Verified 2026-12-13: Tink Android is fully supported from API 24 (developers.google.com/tink/setup/java); CameraX 1.7.0 minSdk 24; ML Kit barcode-scanning 17.3.0 minSdk 21. App minSdk 26 is above all.
- Tink parameters: signing `PredefinedSignatureParameters.ED25519WithRawOutput` (64-byte signatures); wrist sealing `PredefinedHybridParameters.HPKE_X25519_HKDF_SHA256_AES_128_GCM`; team key `PredefinedAeadParameters.CHACHA20_POLY1305`; keysets serialised with `TinkProtoKeysetFormat`. At-rest encryption: `AndroidKeysetManager` master key `android-keystore://fairylight_event_master`.
- Guest phones take public keys **only** from the entrance code, never from the mesh (spec).
- Signing key stays the same across team-code versions; team AEAD key changes per version (spec).
- Reply signatures cover `"FLR1" | eventId(4) | alertId(8) | kind(1)`; the verifier uses the phone's own event id, never the envelope's claim.
- Entrance QR content: `https://fairylight.example/e#<base64url payload>` (host is a placeholder constant `ENTRANCE_HOST`; spec decision). Team QR content: `FLT1:<base64url payload>` (never a web link; shown on screen only).
- Expiry: default event end + 4 h. Wipe when `now >= expiresAt`, delayed while an alert or missing person is open, by at most 24 h.
- Clock check on scan: warn when the phone's wall clock is before `createdAt - 1 h` or after `expiresAt`.
- Team mode requires `KeyguardManager.isDeviceSecure`.

## Review Focus

1. **Forged or replayed replies after an entrance code is scanned:** a signature from another event, for another alert or another kind must not verify. Test in Task 3.
2. **A malformed, truncated or hostile QR payload:** must be rejected with a message, never crash or partially apply. Test in Task 1 (fuzz-style cases) and Task 7.
3. **Scanning an older team-code version, or the same version with different keys:** older is refused; equal version with different keys keeps a deterministic winner and warns. Test in Task 4.
4. **Process death / app restart with an event active:** the event and its keys come back from encrypted storage; after expiry they are gone. Test in Task 4.
5. **Team mode on a phone without screen lock:** refused with an explanation and a way to set a lock. Test in Task 7.

---

### Task 1: Core – event model, code format, rules

**Files:**
- Create: `core/src/main/kotlin/fairylight/core/event/EventInfo.kt`, `EventCodes.kt`, `CodeFormat.kt`, `EventRules.kt`
- Test: `core/src/test/kotlin/fairylight/core/event/CodeFormatTest.kt`, `EventRulesTest.kt`

**Interfaces:**
- Produces:
  - `data class EventInfo(val eventId: EventId, val name: String, val createdAtMillis: Long, val expiresAtMillis: Long, val version: Int, val zones: List<String>)` (wall-clock epoch millis; zones ≤ 32, names ≤ 24 chars).
  - `class EntranceCode(val event: EventInfo, val verifyKey: ByteArray, val wristKey: ByteArray)` (public keysets) and `class TeamCode(val event: EventInfo, val teamKey: ByteArray, val signingKey: ByteArray, val wristPrivateKey: ByteArray)`; both with content-based equals.
  - `object CodeFormat { fun encodeEntrance(c: EntranceCode): String; fun encodeTeam(c: TeamCode): String; fun decode(text: String): DecodedCode }` with `sealed interface DecodedCode { data class Entrance(val code: EntranceCode); data class Team(val code: TeamCode); data class Invalid(val reason: InvalidReason) }` and `enum class InvalidReason { NOT_FAIRYLIGHT, UNSUPPORTED_VERSION, MALFORMED }`. Binary: format version byte, then length-prefixed fields (u16 lengths, UTF-8 strings), base64url without padding. Entrance text = `https://$ENTRANCE_HOST/e#…`, team text = `FLT1:…`.
  - `EventRules`: `fun defaultExpiry(endMillis: Long): Long` (+4 h); `fun clockLooksWrong(nowWall: Long, event: EventInfo): Boolean`; `fun shouldWipe(nowWall: Long, event: EventInfo, somethingOpen: Boolean): Boolean` (open delays by ≤ 24 h); `fun compareTeamCodes(current: TeamCode, scanned: TeamCode): TeamCodeDecision` with `enum class TeamCodeDecision { ACCEPT_NEWER, SAME, REJECT_OLDER, CONFLICT_KEEP_CURRENT, CONFLICT_TAKE_SCANNED, OTHER_EVENT }` (same version + different keys → winner by SHA-256 of teamKey, higher wins).
- [ ] **Step 1: Failing tests:** round-trip entrance and team codes (all fields, unicode name, 32 zones); `decode` of: random text → NOT_FAIRYLIGHT; wrong format byte → UNSUPPORTED_VERSION; truncated payload at every length → MALFORMED (loop); length field larger than rest → MALFORMED; invalid base64 → MALFORMED; zone count 33 → MALFORMED. Rules: expiry +4 h; clock check boundaries; wipe at expiry, delayed by open item, never beyond +24 h; team-code decisions for older / newer / same / conflict (both directions deterministic) / other event.
- [ ] **Step 2:** `./gradlew :core:test` → FAIL; implement; → PASS.
- [ ] **Step 3: Commit** "Add event model, code format and event rules".

### Task 2: Core – signing bytes and swappable verifier

**Files:**
- Modify: `core/src/main/kotlin/fairylight/core/ReplyVerifier.kt` (add `fun replySigningBytes(eventId: EventId, alertId: MessageId, kind: ReplyKind): ByteArray`), `GuestAlertTracker.kt`
- Test: `core/src/test/kotlin/fairylight/core/ReplySigningBytesTest.kt`, `GuestAlertTrackerTest.kt`

**Interfaces:**
- Produces: `replySigningBytes` (layout in Global Constraints); `GuestAlertTracker.useVerifier(verifier: ReplyVerifier?)` updates `hasEventCode` and keeps the open alert; replies seen before the switch are not replayed.
- [ ] **Step 1: Failing tests:** signing bytes differ for each of eventId / alertId / kind and are exactly 17 bytes with prefix; `scanning_code_while_alert_open_lets_later_replies_advance`; `removing_verifier_reports_no_event_code`.
- [ ] **Step 2:** FAIL → implement → PASS.
- [ ] **Step 3: Commit** "Let the guest tracker adopt a verifier when a code is scanned".

### Task 3: App – Tink crypto

**Files:**
- Create: `app/src/main/kotlin/fairylight/sunken/dev/crypto/EventKeys.kt`, `TinkReplyVerifier.kt`, `TinkReplySigner.kt`, `WristNumberCrypto.kt`
- Modify: `gradle/libs.versions.toml`, `app/build.gradle.kts`; move `WristNumberSealer` to `crypto/` (delete `Utf8Sealer`; practice uses `PracticeWristSealer` = UTF-8, kept in practice package)
- Test: `app/src/test/kotlin/fairylight/sunken/dev/crypto/EventKeysTest.kt`, `ReplySignatureTest.kt`, `WristNumberCryptoTest.kt` (plain JUnit; Tink runs on the JVM)

**Interfaces:**
- Consumes: `EntranceCode`, `TeamCode`, `EventInfo` (Task 1), `replySigningBytes` (Task 2).
- Produces:
  - `object EventKeys { fun newEvent(info: EventInfo): TeamCode; fun nextTeamVersion(current: TeamCode): TeamCode; fun entranceFor(team: TeamCode): EntranceCode }` (Tink registration via `SignatureConfig.register()`, `HybridConfig.register()`, `AeadConfig.register()` once).
  - `class TinkReplyVerifier(entrance: EntranceCode) : ReplyVerifier` (uses `entrance.event.eventId`, ignores the eventId argument).
  - `class TinkReplySigner(team: TeamCode) { fun sign(alertId: MessageId, kind: ReplyKind): ByteArray }` (used by Plan 4).
  - `fun interface WristNumberSealer { fun seal(alertId: MessageId, number: String): ByteArray }`; `class HpkeWristSealer(entrance: EntranceCode)`; `class HpkeWristOpener(team: TeamCode) { fun open(alertId: MessageId, sealed: ByteArray): String? }` (context info = `"FLW1" | eventId | alertId`).
- [ ] **Step 1: Failing tests:** new event yields 64-byte raw signatures that verify; signature for other alert / other kind / other event (different keys) fails; tampered byte fails; `nextTeamVersion` keeps signing + wrist keys, changes team key, version+1; entrance derived from team verifies team signatures; wrist round-trip; wrist sealed for alert A does not open as alert B; opener of another event returns null.
- [ ] **Step 2:** FAIL → implement → PASS (`./gradlew :app:testDebugUnitTest --tests '*crypto*'`).
- [ ] **Step 3: Commit** "Add Tink keys, reply signatures and sealed wrist numbers".

### Task 4: App – event storage, mode and wipe

**Files:**
- Create: `app/src/main/kotlin/fairylight/sunken/dev/event/EventStore.kt`, `EventRepository.kt`, `KeystoreAead.kt`
- Test: `app/src/test/kotlin/fairylight/sunken/dev/event/EventRepositoryTest.kt`

**Interfaces:**
- Produces:
  - `sealed interface EventMode { data object None; data class Guest(val entrance: EntranceCode); data class Team(val team: TeamCode) { val entrance: EntranceCode } }`.
  - `class EventStore(file: File, aead: com.google.crypto.tink.Aead)` – reads/writes the active code text encrypted (associated data `"fairylight-event"`).
  - `class EventRepository(store: EventStore, wallClock: () -> Long, scope: CoroutineScope)` with `val mode: StateFlow<EventMode>`, `fun applyScanned(text: String, deviceSecure: Boolean): ScanOutcome`, `fun createEvent(info: EventInfo): TeamCode`, `fun newTeamVersion(): TeamCode?`, `fun leave()`, `fun wipeIfExpired(somethingOpen: Boolean): Boolean`.
  - `sealed interface ScanOutcome { data class Joined(val mode: EventMode, val clockWarning: Boolean); data class Refused(val reason: RefusalReason) }`, `enum class RefusalReason { INVALID_CODE, UNSUPPORTED_VERSION, OLDER_TEAM_CODE, OTHER_EVENT_ACTIVE, NO_SCREEN_LOCK, EXPIRED }`. A team phone scanning an entrance code stays team; a guest scanning a team code becomes team; a conflict returns `Joined` with the deterministic winner.
  - `fun keystoreAead(context: Context): Aead` via `AndroidKeysetManager` (not used in tests).
- [ ] **Step 1: Failing tests** (JVM, Tink cleartext AEAD in tests): persists and reloads after a new repository instance (Review Focus 4); expired event wiped on load; open item delays wipe ≤ 24 h; team code without screen lock → NO_SCREEN_LOCK and mode unchanged; older team version refused; conflict picks deterministic winner; other event while one active → OTHER_EVENT_ACTIVE; garbage text → INVALID_CODE; `leave` clears storage; corrupted file → mode None (not a crash).
- [ ] **Step 2:** FAIL → implement → PASS.
- [ ] **Step 3: Commit** "Store the active event encrypted and wipe it after expiry".

### Task 5: App – wire the event into the guest flow

**Files:**
- Modify: `AppContainer.kt` (create `EventRepository`; on mode change call `realTracker.useVerifier(...)`; expose `currentEventId`, `wristSealer`), `GuestHomeViewModel.kt` (send alerts with the event id; seal wrist numbers via `WristNumberSealer.seal(alertId, number)`), `FairylightApp.kt` (wipe check on start and hourly while the process lives)
- Test: `GuestHomeViewModelTest.kt`, `app/src/test/.../AppContainerTest.kt`

**Interfaces:**
- Consumes: Tasks 2–4.
- Produces: `GuestHomeViewModel(node, tracker, sealer: () -> WristNumberSealer, eventId: () -> EventId?, saved, haptics, closeables)`.
- [ ] **Step 1: Failing tests:** alert carries the event id when a code is active, null otherwise; wrist number is sealed (team opener recovers it, plaintext not contained in ciphertext); container: after `applyScanned(entrance)` the real tracker reports `hasEventCode`.
- [ ] **Step 2:** FAIL → implement → PASS; `./gradlew check`.
- [ ] **Step 3: Commit** "Use the scanned event for alerts, replies and wrist numbers".

### Task 6: App – QR rendering and sharing

**Files:**
- Create: `app/src/main/kotlin/fairylight/sunken/dev/ui/codes/QrCode.kt` (`fun qrMatrix(text: String): BitMatrix`, `@Composable fun QrCodeImage(text: String, contentDescription: String)`), `QrShare.kt` (render 1024 px PNG to `cacheDir/codes/` and share via `FileProvider` + `Intent.ACTION_SEND`)
- Modify: manifest (FileProvider, `res/xml/file_paths.xml`)
- Test: `app/src/test/.../ui/codes/QrCodeTest.kt`
- [ ] **Step 1: Failing tests:** matrix decodes back to the same text (ZXing `QRCodeReader` on the rendered bitmap); error correction level M; quiet zone ≥ 4 modules; composable exposes the content description.
- [ ] **Step 2:** FAIL → implement → PASS.
- [ ] **Step 3: Commit** "Render and share QR codes".

### Task 7: App – scanner and scan handling

**Files:**
- Create: `app/src/main/kotlin/fairylight/sunken/dev/ui/scan/ScanScreen.kt` (CameraX `LifecycleCameraController` + `MlKitAnalyzer` with `BarcodeScannerOptions` QR only), `ScanViewModel.kt`, `ScanResultScreen.kt`
- Modify: manifest (`CAMERA` permission, `<uses-feature android:name="android.hardware.camera" android:required="false"/>`), `Routes.kt` (`Scan`), nav
- Test: `app/src/test/.../ui/scan/ScanViewModelTest.kt`, `ScanResultScreenTest.kt`

**Interfaces:**
- Consumes: `EventRepository.applyScanned` (Task 4), `isDeviceSecure` from `KeyguardManager` (injected as `() -> Boolean`).
- Produces: `ScanViewModel(repository, deviceSecure: () -> Boolean)` with `fun onScanned(text: String)` (first result wins, further frames ignored until `retry()`), `val outcome: StateFlow<ScanOutcome?>`.
- Behaviour: camera permission asked in context with one sentence; denied → explanation + app settings. Result screen: joined as guest / team (with clock warning card if needed) or refusal reason in plain words; NO_SCREEN_LOCK offers `Settings.ACTION_SECURITY_SETTINGS`. Scanning reports success by vibration and a polite live region.
- [ ] **Step 1: Failing tests:** VM: duplicate frames apply once; NO_SCREEN_LOCK when device not secure (Review Focus 5); retry allows a new scan; hostile payload → Refused(INVALID_CODE) (Review Focus 2). Screen: each refusal reason has text and one action; clock warning shown.
- [ ] **Step 2:** FAIL → implement → PASS.
- [ ] **Step 3: Commit** "Scan event codes with the camera".

### Task 8: App – organizer screens

**Files:**
- Create: `app/src/main/kotlin/fairylight/sunken/dev/ui/organizer/NewEventScreen.kt`, `NewEventViewModel.kt`, `CodesScreen.kt`
- Modify: `Routes.kt` (`NewEvent`, `Codes`), nav, settings rows
- Test: `app/src/test/.../ui/organizer/NewEventViewModelTest.kt`, `CodesScreenTest.kt`

**Interfaces:**
- Consumes: `EventRepository.createEvent/newTeamVersion` (Task 4), `QrCodeImage`, `shareQr` (Task 6).
- Produces: New event form: name (required), end date + time (Material 3 date and time pickers, default tonight 04:00), expiry shown as end + 4 h, zones (text field + add, chips with remove; default "Meeting point", "Bar", "Main room"). Create requires screen lock (same refusal UI). Codes screen: segmented button Entrance / Team; entrance with Share; team with warning "Show on screen only. Never print or share this code." and "New team code version" (confirm dialog). Screen kept on (`FLAG_KEEP_SCREEN_ON`) and brightness raised while a code is shown.
- [ ] **Step 1: Failing tests:** VM validation (empty name, end in the past, duplicate/blank zone, > 32 zones); create → repository in Team mode with given zones; codes screen shows warning only on team tab; new version bumps version text.
- [ ] **Step 2:** FAIL → implement → PASS.
- [ ] **Step 3: Commit** "Add organizer screens to create an event and show its codes".

### Task 9: App – home and settings integration

**Files:**
- Create: `app/src/main/kotlin/fairylight/sunken/dev/ui/team/TeamHomeScreen.kt` (placeholder: event name, version, expiry, zone list, "Show codes", text "Team features arrive in the next version")
- Modify: `GuestHomeScreen.kt` (scan card when `EventMode.None`: "Scan tonight's code at the entrance" + "Scan code"), nav start logic (Team mode → TeamHome), `SettingsScreen.kt` (rows: Scan a code, Organize an event, Show codes [team], Leave event [confirm])
- Test: `GuestHomeScreenTest.kt`, `app/src/test/.../ui/team/TeamHomeScreenTest.kt`, settings test
- [ ] **Step 1: Failing tests:** scan card visible without event and hidden with one; team home lists zones; leave event asks for confirmation.
- [ ] **Step 2:** FAIL → implement → PASS.
- [ ] **Step 3: Commit** "Show event state on home and settings".

### Task 10: German strings, accessibility checks, manual tests

- Extend `AccessibilityChecksTest` with scan result, new event, codes, team home; all new strings in `values-de`; add scanner/organizer/expiry/clock checks to `docs/manual-test.md` (incl. scanning a printed entrance poster in a dark room and reading a QR from another phone's screen).
- [ ] `./gradlew check` green. Commit "Add accessibility checks for event screens" and "Add event checks to the device checklist".
