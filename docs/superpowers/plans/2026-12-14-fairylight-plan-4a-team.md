# Fairylight PoC – Plan 4a: Team phones – alerts, ringing and sightings

> **For agentic workers:** REQUIRED SUB-SKILL: Use subagent-driven-development or executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A team phone lists guest alerts, confirms them automatically ("Received"), rings until someone taps "I'm coming", can close them ("Resolved"), and lets the team report suspicious people (who and where, with time and the history of earlier reports of the same person) to every team phone.

**Architecture:** `:core` gets an encrypted team channel (one new envelope body `TeamPayload` whose plaintext is a small `TeamMessage` codec; encryption is a function-typed `TeamCipher` so core stays crypto-free), the team alert inbox (state per alert, who should send "Received", whether to ring) and the sighting log (history per person). `:app` gets the Tink cipher, a `TeamSession` in `AppContainer` that feeds both from `realNode.delivered` and performs actions, the team member profile (short name, zone), the team home with bottom tabs, and an insistent alarm notification from the foreground service.

**Tech Stack:** Plans 1–3 stack; no new libraries.

**Spec:** `docs/superpowers/specs/2026-12-13-fairylight-poc-design.md` (Team, Guest states, Crypto). Plan 4b (broadcast, status, missing persons, public alert, anchors, team practice, old-code banner) follows separately.

## Global Constraints

- All Plan 1–3 constraints hold. Texts follow the user's rule: short, plain language; info texts flow, calls to action may break lines (EN + DE).
- Team payloads: AEAD with the team key (ChaCha20-Poly1305, Tink), associated data `"FLT1" | eventId (4 bytes) | team code version (4 bytes)`. Guests and other events cannot read them. Only travel over GATT sync (never fast path).
- Envelope body type `TYPE_TEAM = 4`: u16 length + ciphertext; whole envelope still ≤ `EnvelopeCodec.MAX_BYTES` (1024).
- "Received" (spec): sent automatically and signed by the first team phone that gets the alert. Rule here: a team phone that receives an alert with no verified RECEIVED reply waits a random 0–1500 ms, then signs and sends RECEIVED unless one arrived meanwhile.
- "I'm coming" signs a COMING reply (existing `AlertReply`); "Resolved" is a team message, so only the team sees it.
- Ringing: while at least one alert of tonight's event is open and nobody is coming. Sound with alarm audio usage, vibration, repeats until stopped; also in silent mode where Android allows (to be checked on device). Stops when someone is coming, the alert is resolved, or the phone leaves team mode.
- Sightings (user decision): **who** = guest identity of the event (wrist number or name, per `EventInfo.identity`) or "unknown"; **where** = one of the event's zones, preselected to the reporter's zone; time = reception time minus carried age. History per person: earlier times and zones, repeats highlighted. Matching: wrist numbers exactly; names case-insensitive after `GuestIdentity.NAME.limit`.
- Team member profile: short name (1–20 characters) and zone, asked once per event in team mode.

## Review Focus

1. An alert from another event (or without an event id) must never ring a team phone; one without event id is listed with the "no event code" label (spec) but does not ring.
2. Two team phones hearing the same alert at once must not both stay silent: if no RECEIVED arrives, the jitter timer of each must fire.
3. A team payload that fails to decrypt (other event, older team code version, tampering) is ignored, never crashes, never shows garbage.
4. A sighting relayed for a long time must show its original time (age), not the arrival time.
5. Ringing must stop when the phone leaves team mode or the event ends, even with alerts still open.

---

### Task 1: Team channel in core

**Files:** Modify `core/.../Message.kt`, `core/.../wire/EnvelopeCodec.kt`. Create `core/.../team/TeamMessage.kt`, `core/.../team/TeamCodec.kt`, `core/.../team/TeamCipher.kt`. Test `core/src/test/.../team/TeamCodecTest.kt`, extend `wire/EnvelopeCodecTest.kt`.

**Interfaces – Produces:**
- `class TeamPayload(val ciphertext: ByteArray) : Body` (not urgent; content equality).
- `sealed interface TeamMessage`: `data class Sighting(val who: String?, val zone: ZoneId, val reporter: String) `, `data class AlertResolved(val alertId: MessageId, val by: String)`.
- `object TeamCodec { fun encode(m: TeamMessage): ByteArray; fun decode(bytes: ByteArray): TeamMessage? }` – kind byte, strings u8-length UTF-8; `who` max 40 chars (null = unknown), reporter 1–20 chars.
- `interface TeamCipher { fun seal(plain: ByteArray): ByteArray; fun open(sealed: ByteArray): ByteArray? }`.

- [ ] Tests first: round trip of both kinds; unknown kind, truncation, overlong strings → `decode` returns null (never throws); `EnvelopeCodec` round-trips `TeamPayload` and rejects one that makes the envelope exceed 1024 bytes. Run `./gradlew :core:test` → FAIL. Implement. Run → PASS. Commit "Add an encrypted team message channel to the core".

### Task 2: Team alert inbox

**Files:** Create `core/.../team/TeamAlertInbox.kt`. Test `core/src/test/.../team/TeamAlertInboxTest.kt`.

**Interfaces – Consumes:** Task 1 types, `ReplyVerifier`, `MonotonicClock`. **Produces:**
- `enum class TeamAlertPhase { NEW, RECEIVED, COMING, RESOLVED }`
- `data class TeamAlert(val id: MessageId, val zone: ZoneId?, val heardAtMillis: Long, val phase: TeamAlertPhase, val comingIsMe: Boolean, val guest: String?, val hasEventCode: Boolean, val resolvedBy: String?)` – `heardAtMillis` = clock now − envelope age.
- `class TeamAlertInbox(eventId: EventId, verifier: ReplyVerifier, clock: MonotonicClock)` with `val alerts: StateFlow<List<TeamAlert>>` (open first, newest first), `val ringing: StateFlow<Boolean>`, `fun onDelivered(env: Envelope)`, `fun onGuestText(alertId: MessageId, text: String)`, `fun onTeamMessage(m: TeamMessage)`, `fun markComing(alertId)`, `fun needsReceived(alertId): Boolean`.

- [ ] Tests first: alert of this event → NEW, ringing; alert of another event ignored; alert without event id listed with `hasEventCode = false`, not ringing; verified RECEIVED → RECEIVED, still ringing; unverified reply ignored; verified COMING → COMING, ringing false; `markComing` sets `comingIsMe`; `AlertResolved` → RESOLVED with name, not ringing; `needsReceived` true for NEW, false after RECEIVED; carried age sets `heardAtMillis`; duplicate alert keeps one entry. Implement; PASS; commit "Track guest alerts on team phones".

### Task 3: Sighting log with history

**Files:** Create `core/.../team/SightingLog.kt`. Test `core/src/test/.../team/SightingLogTest.kt`.

**Interfaces – Produces:** `data class SightingEntry(val id: MessageId, val who: String?, val zone: ZoneId, val reporter: String, val atMillis: Long)`; `class SightingLog(identity: GuestIdentity)` with `val entries: StateFlow<List<SightingEntry>>` (newest first), `fun add(entry)` (dedupe by id), `fun history(entry): List<SightingEntry>` (earlier sightings of the same person, newest first; empty for unknown).

- [ ] Tests first: names match case-insensitively and with collapsed spaces (via `GuestIdentity.limit`); wrist numbers match exactly; unknown never matches; history excludes the entry itself and later ones; dedupe by id. Implement; PASS; commit "Keep sightings with the history of each person".

### Task 4: Team session in the app

**Files:** Create `app/.../crypto/TinkTeamCipher.kt`, `app/.../team/TeamSession.kt`. Modify `AppContainer.kt`. Tests `app/src/test/.../crypto/TinkTeamCipherTest.kt`, `app/src/test/.../team/TeamSessionTest.kt`.

**Interfaces – Consumes:** Tasks 1–3, `TeamCode`, `TinkReplySigner`, `TinkReplyVerifier`, `HpkeWristOpener`, `MeshNode`. **Produces:**
- `class TinkTeamCipher(team: TeamCode) : TeamCipher` (AAD per Global Constraints).
- `class TeamSession(team: TeamCode, node: MeshNode, scope: CoroutineScope, clock: MonotonicClock, profile: () -> TeamProfile?, random: kotlin.random.Random = Random.Default) : AutoCloseable` with `inbox: TeamAlertInbox`, `sightings: SightingLog`, `suspend fun imComing(alertId)`, `suspend fun resolve(alertId)`, `suspend fun reportSighting(who: String?, zone: ZoneId)`.
- `AppContainer.team: StateFlow<TeamSession?>` – created when mode becomes Team, closed when it changes.

- [ ] Tests first: cipher round trip; open fails (null) for another event, another version, tampered bytes. Session (two in-memory nodes on `InMemoryAir`, real Tink keys from `EventKeys.newEvent`): an alert from a guest node is listed and, without a RECEIVED, the team node sends a verified RECEIVED after the jitter; a second team node that already saw RECEIVED does not send one; `imComing` produces a COMING the guest tracker verifies; a sighting from team node A appears on team node B with A's name; a resolved alert is RESOLVED on both; a wrist number sealed by the guest shows as `guest` text. Implement; PASS; commit "Run the team side of the mesh on team phones".

### Task 5: Team member profile

**Files:** Modify `settings/SettingsRepository.kt`. Create `app/.../team/TeamProfile.kt`, `app/.../ui/team/TeamProfileDialog.kt`. Test `SettingsRepositoryTest` (extend), `ui/team/TeamProfileDialogTest.kt`.

**Interfaces – Produces:** `data class TeamProfile(val name: String, val zone: ZoneId)`; `SettingsRepository.teamProfile(eventId): Flow<TeamProfile?>`, `suspend fun setTeamProfile(eventId, profile)` (stored per event id, cleared with the event); dialog with name field (1–20 chars) and zone chips, confirm disabled until valid.

- [ ] Tests first (profile survives restart, is per event, invalid names rejected; dialog enables confirm only when valid). Implement; PASS; commit "Ask team members for a short name and their zone".

### Task 6: Team home with tabs, alerts and sightings

**Files:** Replace `ui/team/TeamHomeScreen.kt` content; create `ui/team/AlertsTab.kt`, `ui/team/SightingsTab.kt`, `ui/team/MoreTab.kt`, `ui/team/TeamViewModel.kt`. Modify `nav/FairylightNavHost.kt`, strings EN/DE. Tests `ui/team/TeamHomeScreenTest.kt`, `ui/team/TeamViewModelTest.kt`.

**Interfaces – Consumes:** `TeamSession`, `TeamProfile`. **Produces:** `TeamHomeScreen(state: TeamUi, actions: TeamActions)` with a Material 3 `NavigationBar`: **Alerts**, **Sightings**, **More** (codes, share code, zone/name change, screen-lock warning, "coming in the next version" note for Team tab features).

- Alerts tab: card per alert – zone (or "Zone unknown"), "x min ago", guest identity text marked "not checked", phase text; buttons **I'm coming** (until COMING) and **Resolved**; "No event code" label when `hasEventCode = false`. Empty state: "No alerts. Your phone rings when someone calls."
- Sightings tab: **Report someone** button → sheet with who (number keypad or name field per event identity, plus "Unknown" chip) and where (zone chips, preselected to own zone) → Send. List: who, zone, time, reporter; when earlier sightings exist: highlighted "Seen N times before" with each earlier time and zone.

- [ ] Compose tests first: alert card shows zone, age and both buttons, `I'm coming` calls the action and then hides; empty states; sighting form sends who/zone and preselects own zone; "Unknown" sends null; repeated person shows "Seen 1 time before" with the earlier zone; TalkBack: tabs and buttons have labels, alert card is one merged node with its state. Implement; PASS; commit "Show alerts and sightings on team phones".

### Task 7: Ringing

**Files:** Create `app/.../team/AlertRinger.kt`. Modify `service/MeshService.kt`, manifest (only what docs require), strings. Test `app/src/test/.../team/AlertRingerTest.kt` (Robolectric shadow notifications).

**Interfaces – Consumes:** `TeamSession.inbox.ringing`. **Produces:** `class AlertRinger(context)` with `fun update(ringing: Boolean, newest: TeamAlert?)`.

- [ ] Before coding: check developer.android.com for (a) notification channels with alarm audio attributes and `FLAG_INSISTENT`, (b) `USE_FULL_SCREEN_INTENT` rules on Android 14+, (c) Android 17 background audio restrictions; record findings in the ledger. Tests first: ringing true → one high-importance notification on channel "alerts" with alarm sound usage, insistent flag, vibration pattern, content intent opening the team home, text "Someone needs help · <zone>"; ringing false → cancelled; leaving team mode cancels. Implement (service collects `container.team` → `ringing`). PASS; commit "Ring team phones until someone is coming".

### Task 8: Device checklist and spec notes

**Files:** `docs/manual-test.md` (Team section: two phones, guest calls, team phone rings in silent mode with screen off, Received/Coming arrive on the guest, sighting appears on the second team phone with history), spec notes for the decisions above.

- [ ] Write; `./gradlew check`; commit "Describe the team checks for device testing".
